package org.optsolvx.backend.gurobi;

import com.gurobi.gurobi.GRB;
import com.gurobi.gurobi.GRBEnv;
import com.gurobi.gurobi.GRBException;
import com.gurobi.gurobi.GRBLinExpr;
import com.gurobi.gurobi.GRBModel;
import com.gurobi.gurobi.GRBVar;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.model.Variable;
import org.optsolvx.solver.LPSolution;
import org.optsolvx.solver.LPSolverAdapter;

import java.text.MessageFormat;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Solves a continuous LP in a Gurobi environment
 * owned by the current call.
 */
public final class GurobiSolver implements LPSolverAdapter {

    private static final Logger LOGGER =
            Logger.getLogger(GurobiSolver.class.getName());

    private static final double MIN_CONSTRAINT_COEFFICIENT = 1e-13d;

    @Override
    public LPSolution solve(AbstractLPModel model) {
        if (model == null) {
            throw new IllegalArgumentException(
                    "Model must not be null.");
        }

        if (!model.isBuilt()) {
            throw new IllegalStateException(
                    "Model must be built before solving.");
        }

        if (model.getDirection() == null) {
            throw new IllegalArgumentException(
                    "Model must have an optimization direction.");
        }

        LOGGER.fine(() -> MessageFormat.format(
                "Gurobi: solving LP with {0} variables and {1} constraints",
                model.getVariables().size(),
                model.getConstraints().size()
        ));

        try {
            GRBEnv env = openEnvironment();

            try {
                GRBModel lp = new GRBModel(env);

                try {
                    return optimize(model, lp);
                } finally {
                    lp.dispose();
                }

            } finally {
                env.dispose();
            }

        } catch (GRBException ex) {
            throw new IllegalStateException(
                    "Gurobi error " + ex.getErrorCode()
                            + ": " + ex.getMessage(), ex);

        } catch (LinkageError ex) {
            throw new IllegalStateException(
                    "Cannot load the Gurobi runtime. "
                            + "Check the Gurobi JAR and native libraries "
                            + "for this platform.", ex);
        }
    }

    // Serialize environment initialization.
    private static synchronized GRBEnv openEnvironment()
            throws GRBException {

        GRBEnv env = new GRBEnv(true);

        try {
            env.set(GRB.IntParam.OutputFlag, 0);
            env.start();

            return env;

        } catch (GRBException ex) {
            try {
                env.dispose();
            } catch (GRBException cleanupError) {
                ex.addSuppressed(cleanupError);
            }

            throw ex;
        }
    }

    private static LPSolution optimize(
            AbstractLPModel model, GRBModel lp)
            throws GRBException {

        final List<Variable> variables = model.getVariables();
        final GRBVar[] columns = new GRBVar[variables.size()];

        // Variables and bounds.
        for (int i = 0; i < columns.length; i++) {
            final Variable v = variables.get(i);

            final double lower = v.getLowerBound();
            final double upper = v.getUpperBound();

            if (!(lower <= upper)
                    || lower == Double.POSITIVE_INFINITY
                    || upper == Double.NEGATIVE_INFINITY) {

                throw new IllegalArgumentException(
                        "Invalid bounds for " + v.getName());
            }

            // Reject finite bounds interpreted as infinite by Gurobi.
            if ((Double.isFinite(lower) && lower <= -1e20d)
                    || (Double.isFinite(upper) && upper >= 1e20d)) {

                throw new IllegalArgumentException(
                        "Finite bound outside Gurobi's supported range for "
                                + v.getName());
            }

            columns[i] = lp.addVar(
                    lower == Double.NEGATIVE_INFINITY
                            ? -GRB.INFINITY : lower,
                    upper == Double.POSITIVE_INFINITY
                            ? GRB.INFINITY : upper,
                    0.0d,
                    GRB.CONTINUOUS,
                    v.getName()
            );
        }

        // Linear constraints.
        for (Constraint row : model.getConstraints()) {

            if (!Double.isFinite(row.getRhs())
                    || row.getRelation() == null) {

                throw new IllegalArgumentException(
                        "Invalid constraint: " + row.getName());
            }

            final double divisor = constraintDivisor(row);

            if (hasSmallCoefficient(row, divisor)) {

                if (!isSignDefiniteZeroEquality(model, row)) {
                    throw new IllegalArgumentException(
                            "Constraint contains coefficients below Gurobi's "
                                    + "supported threshold: " + row.getName());
                }

                // Replace a sign-definite homogeneous row
                // with equivalent zero constraints.
                for (Map.Entry<String, Double> term :
                        row.getCoefficients().entrySet()) {

                    if (term.getValue() == 0.0d) {
                        continue;
                    }

                    final int i =
                            model.getVariableIndex(term.getKey());

                    final Variable variable = variables.get(i);

                    if (variable.getLowerBound() > 0.0d
                            || variable.getUpperBound() < 0.0d) {

                        return GurobiResult.failed(model);
                    }

                    final GRBLinExpr zero = new GRBLinExpr();
                    zero.addTerm(1.0d, columns[i]);

                    lp.addConstr(
                            zero,
                            GRB.EQUAL,
                            0.0d,
                            row.getName() + "_zero_" + i
                    );
                }

                continue;
            }

            lp.addConstr(
                    expression(
                            model,
                            columns,
                            row.getCoefficients(),
                            divisor
                    ),
                    sense(row.getRelation()),
                    row.getRhs() / divisor,
                    row.getName()
            );
        }

        // Objective function.
        final Map<String, Double> objective =
                model.getObjectiveCoefficients();

        double largest = 0.0d;

        for (Double coefficient : objective.values()) {
            largest = Math.max(
                    largest,
                    Math.abs(finiteCoefficient(coefficient))
            );
        }

        // Scale uniformly small objective coefficients.
        final double divisor = normalizationDivisor(largest);

        lp.setObjective(
                expression(model, columns, objective, divisor),
                model.getDirection() == OptimizationDirection.MAXIMIZE
                        ? GRB.MAXIMIZE : GRB.MINIMIZE
        );

        // Solve the LP.
        lp.optimize();

        final int status = lp.get(GRB.IntAttr.Status);

        if (status != GRB.Status.OPTIMAL) {

            LOGGER.fine(() -> MessageFormat.format(
                    "Gurobi stopped with status {0}", status));

            return GurobiResult.failed(model);
        }

        // Extract and validate the original solution.
        final double[] point = columns.length == 0
                ? new double[0]
                : lp.get(GRB.DoubleAttr.X, columns);

        return GurobiResult.validate(
                model,
                point,
                lp.get(GRB.DoubleAttr.ObjVal) * divisor
        );
    }

    private static GRBLinExpr expression(
            AbstractLPModel model,
            GRBVar[] columns,
            Map<String, Double> coefficients,
            double divisor) {

        final GRBLinExpr expression = new GRBLinExpr();

        for (Map.Entry<String, Double> term :
                coefficients.entrySet()) {

            final int i = model.getVariableIndex(term.getKey());
            final double coefficient =
                    finiteCoefficient(term.getValue());

            if (coefficient != 0.0d) {
                expression.addTerm(
                        coefficient / divisor,
                        columns[i]
                );
            }
        }

        return expression;
    }

    /**
     * Detects coefficients that Gurobi would discard
     * after normalization.
     */
    static boolean hasSmallCoefficient(
            Constraint row, double divisor) {

        for (Double value : row.getCoefficients().values()) {

            final double coefficient = finiteCoefficient(value);

            if (coefficient != 0.0d
                    && Math.abs(coefficient / divisor)
                    < MIN_CONSTRAINT_COEFFICIENT) {

                return true;
            }
        }

        return false;
    }

    /**
     * Checks whether all terms of a homogeneous equality
     * have the same sign throughout their variable domains.
     */
    static boolean isSignDefiniteZeroEquality(
            AbstractLPModel model, Constraint row) {

        if (row.getRelation() != Constraint.Relation.EQ
                || row.getRhs() != 0.0d) {

            return false;
        }

        boolean nonNegative = true;
        boolean nonPositive = true;

        for (Map.Entry<String, Double> term :
                row.getCoefficients().entrySet()) {

            final double coefficient =
                    finiteCoefficient(term.getValue());

            if (coefficient == 0.0d) {
                continue;
            }

            final Variable variable =
                    model.getVariable(term.getKey());

            nonNegative &= coefficient > 0.0d
                    ? variable.getLowerBound() >= 0.0d
                    : variable.getUpperBound() <= 0.0d;

            nonPositive &= coefficient > 0.0d
                    ? variable.getUpperBound() <= 0.0d
                    : variable.getLowerBound() >= 0.0d;
        }

        return nonNegative || nonPositive;
    }

    /**
     * Normalizes uniformly small constraint rows without
     * changing the mathematical feasible region.
     */
    static double constraintDivisor(Constraint row) {

        double largest = Math.abs(row.getRhs());

        for (Double coefficient :
                row.getCoefficients().values()) {

            largest = Math.max(
                    largest,
                    Math.abs(finiteCoefficient(coefficient))
            );
        }

        return normalizationDivisor(largest);
    }

    // A power of two preserves all bits when scaling small finite values up.
    private static double normalizationDivisor(double largest) {
        if (largest == 0.0d || largest >= 1.0d) {
            return 1.0d;
        }
        // Normalize subnormals first to recover the true binary exponent.
        int exponent = largest < Double.MIN_NORMAL
                ? Math.getExponent(Math.scalb(largest, 54)) - 54
                : Math.getExponent(largest);
        return Math.scalb(1.0d, exponent);
    }

    private static double finiteCoefficient(Double coefficient) {

        if (coefficient == null
                || !Double.isFinite(coefficient)) {

            throw new IllegalArgumentException(
                    "LP coefficients must be finite.");
        }

        return coefficient;
    }

    private static char sense(Constraint.Relation relation) {

        switch (relation) {
            case EQ:
                return GRB.EQUAL;
            case LEQ:
                return GRB.LESS_EQUAL;
            case GEQ:
                return GRB.GREATER_EQUAL;
            default:
                throw new IllegalArgumentException(
                        "Unknown constraint relation: " + relation);
        }
    }
}
