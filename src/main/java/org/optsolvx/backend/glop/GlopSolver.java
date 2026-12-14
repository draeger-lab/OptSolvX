package org.optsolvx.backend.glop;

import com.google.ortools.Loader;
import com.google.ortools.linearsolver.MPConstraint;
import com.google.ortools.linearsolver.MPObjective;
import com.google.ortools.linearsolver.MPSolver;
import com.google.ortools.linearsolver.MPVariable;

import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.model.Variable;
import org.optsolvx.solver.LPSolution;
import org.optsolvx.solver.LPSolverAdapter;

import java.text.MessageFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Solves continuous linear programs using Google GLOP.
 */
public final class GlopSolver implements LPSolverAdapter {

    private static final Logger LOGGER =
            Logger.getLogger(GlopSolver.class.getName());

    private final Supplier<MPSolver> solverFactory;

    public GlopSolver() {
        this(() -> MPSolver.createSolver("GLOP"));
    }

    GlopSolver(Supplier<MPSolver> solverFactory) {
        this.solverFactory = solverFactory;
    }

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
                "GLOP: solving LP with {0} variables and {1} constraints",
                model.getVariables().size(),
                model.getConstraints().size()
        ));

        try {
            Loader.loadNativeLibraries();

            AttemptResult first = solveAttempt(model, false);

            if (!first.abnormal) {
                return first.solution;
            }

            LOGGER.fine(
                    "GLOP: retrying without presolve after ABNORMAL");

            return solveAttempt(model, true).solution;

        } catch (LinkageError ex) {
            throw new IllegalStateException(
                    "Cannot load the GLOP runtime. "
                            + "Check the OR-Tools JAR and native libraries.",
                    ex);
        }
    }

    private AttemptResult solveAttempt(
            AbstractLPModel model, boolean disablePresolve) {

        MPSolver solver = solverFactory.get();

        if (solver == null) {
            throw new IllegalStateException(
                    "Could not initialize the GLOP backend.");
        }

        try {
            if (disablePresolve
                    && !solver.setSolverSpecificParametersAsString(
                            "use_preprocessing: false")) {

                throw new IllegalStateException(
                        "Could not disable GLOP presolve.");
            }

            return optimize(model, solver);

        } finally {
            solver.delete();
        }
    }

    private static final class AttemptResult {

        private final LPSolution solution;
        private final boolean abnormal;

        private AttemptResult(
                LPSolution solution, boolean abnormal) {

            this.solution = solution;
            this.abnormal = abnormal;
        }
    }

    private static AttemptResult optimize(
            AbstractLPModel model, MPSolver solver) {

        final List<Variable> variables = model.getVariables();
        final MPVariable[] columns =
                new MPVariable[variables.size()];

        // Variables and bounds.
        for (int i = 0; i < columns.length; i++) {

            Variable v = variables.get(i);

            double lower = v.getLowerBound();
            double upper = v.getUpperBound();

            if (!(lower <= upper)
                    || lower == Double.POSITIVE_INFINITY
                    || upper == Double.NEGATIVE_INFINITY) {

                throw new IllegalArgumentException(
                        "Invalid bounds for " + v.getName());
            }

            columns[i] = solver.makeNumVar(
                    lower, upper, v.getName());
        }

        // Linear constraints.
        for (Constraint row : model.getConstraints()) {

            if (!Double.isFinite(row.getRhs())
                    || row.getRelation() == null) {

                throw new IllegalArgumentException(
                        "Invalid constraint: " + row.getName());
            }

            final double divisor = constraintDivisor(row);

            // A sign-definite homogeneous equality forces
            // every nonzero term to zero.
            if (isSignDefiniteZeroEquality(model, row)) {

                for (Map.Entry<String, Double> term :
                        row.getCoefficients().entrySet()) {

                    if (term.getValue() == 0.0d) {
                        continue;
                    }

                    int i = model.getVariableIndex(term.getKey());

                    Variable variable = variables.get(i);

                    if (variable.getLowerBound() > 0.0d
                            || variable.getUpperBound() < 0.0d) {

                        return new AttemptResult(
                                GlopResult.failed(model), false);
                    }

                    MPConstraint zero = solver.makeConstraint(
                            0.0d,
                            0.0d,
                            row.getName() + "_zero_" + i
                    );

                    zero.setCoefficient(columns[i], 1.0d);
                }

                continue;
            }

            final double rhs = row.getRhs() / divisor;

            MPConstraint constraint;

            switch (row.getRelation()) {
                case EQ:
                    constraint = solver.makeConstraint(
                            rhs, rhs, row.getName());
                    break;

                case LEQ:
                    constraint = solver.makeConstraint(
                            Double.NEGATIVE_INFINITY,
                            rhs,
                            row.getName());
                    break;

                case GEQ:
                    constraint = solver.makeConstraint(
                            rhs,
                            Double.POSITIVE_INFINITY,
                            row.getName());
                    break;

                default:
                    throw new IllegalArgumentException(
                            "Unknown constraint relation.");
            }

            for (Map.Entry<String, Double> term :
                    row.getCoefficients().entrySet()) {

                int i = model.getVariableIndex(term.getKey());

                double coefficient =
                        finiteCoefficient(term.getValue());

                if (coefficient != 0.0d) {
                    constraint.setCoefficient(
                            columns[i], coefficient / divisor);
                }
            }
        }

        // Objective function.
        final Map<String, Double> coefficients =
                model.getObjectiveCoefficients();

        final double divisor = scaleDivisor(coefficients, 0.0d);

        final MPObjective objective = solver.objective();

        for (Map.Entry<String, Double> term :
                coefficients.entrySet()) {

            int i = model.getVariableIndex(term.getKey());

            double coefficient =
                    finiteCoefficient(term.getValue());

            if (coefficient != 0.0d) {
                objective.setCoefficient(
                        columns[i], coefficient / divisor);
            }
        }

        if (model.getDirection() == OptimizationDirection.MAXIMIZE) {
            objective.setMaximization();
        } else {
            objective.setMinimization();
        }

        // Solve the LP.
        MPSolver.ResultStatus status = solver.solve();

        LOGGER.fine(() -> MessageFormat.format("GLOP stopped with status {0}", status));

        if (status != MPSolver.ResultStatus.OPTIMAL) {

            return new AttemptResult(
                    GlopResult.failed(model),
                    status == MPSolver.ResultStatus.ABNORMAL
            );
        }

        // Extract the native solution.
        double[] point = new double[columns.length];

        for (int i = 0; i < columns.length; i++) {
            point[i] = columns[i].solutionValue();
        }

        return new AttemptResult(
                GlopResult.validate(
                        model,
                        point,
                        objective.value() * divisor
                ),
                false
        );
    }

    static double constraintDivisor(Constraint row) {
        return scaleDivisor(
                row.getCoefficients(),
                Math.abs(row.getRhs()));
    }

    /**
     * Normalizes uniformly small coefficients.
     */
    private static double scaleDivisor(
            Map<String, Double> coefficients,
            double largest) {

        for (Double value : coefficients.values()) {

            largest = Math.max(
                    largest,
                    Math.abs(finiteCoefficient(value)));
        }

        if (largest == 0.0d || largest >= 1.0d) {
            return 1.0d;
        }
        // A common power of two preserves all bits, including subnormal inputs.
        int exponent = largest < Double.MIN_NORMAL
                ? Math.getExponent(Math.scalb(largest, 54)) - 54
                : Math.getExponent(largest);
        return Math.scalb(1.0d, exponent);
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

            double coefficient =
                    finiteCoefficient(term.getValue());

            Variable variable =
                    model.getVariable(term.getKey());

            if (coefficient == 0.0d) {
                continue;
            }

            nonNegative &= coefficient > 0.0d
                    ? variable.getLowerBound() >= 0.0d
                    : variable.getUpperBound() <= 0.0d;

            nonPositive &= coefficient > 0.0d
                    ? variable.getUpperBound() <= 0.0d
                    : variable.getLowerBound() >= 0.0d;
        }

        return nonNegative || nonPositive;
    }

    private static double finiteCoefficient(Double coefficient) {

        if (coefficient == null
                || !Double.isFinite(coefficient)) {

            throw new IllegalArgumentException(
                    "LP coefficients must be finite.");
        }

        return coefficient;
    }
}
