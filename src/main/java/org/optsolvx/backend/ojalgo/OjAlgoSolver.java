
package org.optsolvx.backend.ojalgo;

import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.model.Variable;
import org.optsolvx.solver.LPSolution;
import org.optsolvx.solver.LPSolverAdapter;

import java.text.MessageFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * ojAlgo backend with independent solution validation
 * and fallback between internal LP solvers.
 */
public final class OjAlgoSolver implements LPSolverAdapter {

    private static final Logger LOGGER =
            Logger.getLogger(OjAlgoSolver.class.getName());

    private static final double VALIDATION_TOLERANCE = 1e-6d;

    @Override
    public LPSolution solve(AbstractLPModel model) {
        if (model == null) {
            throw new IllegalArgumentException("Model must not be null.");
        }

        if (!model.isBuilt()) {
            throw new IllegalStateException("Model must be built before solving.");
        }

        // Try the newer LP solver first.
        LPSolution solution = solveAttempt(model, false);

        if (solution.isFeasible()) {
            return solution;
        }

        LOGGER.fine("Retrying with the legacy ojAlgo LP solver.");

        // Rebuild the model for the legacy solver.
        return solveAttempt(model, true);
    }

    private LPSolution solveAttempt(
            AbstractLPModel model, boolean legacy) {

        try {
            final List<Variable> vars = model.getVariables();
            final int n = vars.size();

            final ExpressionsBasedModel ebm =
                    new ExpressionsBasedModel();

            // In ojAlgo 55.0.0, experimental=true selects the legacy solver.
            ebm.options.experimental = legacy;

            final Map<String, org.ojalgo.optimisation.Variable> oj =
                    new LinkedHashMap<>(n);

            // Variables and bounds.
            for (Variable v : vars) {
                final org.ojalgo.optimisation.Variable ov =
                        ebm.addVariable(v.getName());

                final double lb = v.getLowerBound();
                final double ub = v.getUpperBound();

                if (Double.isFinite(lb)) {
                    ov.lower(lb);
                }

                if (Double.isFinite(ub)) {
                    ov.upper(ub);
                }

                oj.put(v.getName(), ov);
            }

            // Linear constraints.
            for (Constraint c : model.getConstraints()) {
                final Expression ex =
                        ebm.addExpression(c.getName());

                for (Map.Entry<String, Double> term :
                        c.getCoefficients().entrySet()) {

                    ex.set(oj.get(term.getKey()), term.getValue());
                }

                switch (c.getRelation()) {
                    case LEQ:
                        ex.upper(c.getRhs());
                        break;
                    case GEQ:
                        ex.lower(c.getRhs());
                        break;
                    case EQ:
                        ex.level(c.getRhs());
                        break;
                    default:
                        throw new IllegalArgumentException(
                                "Unknown relation: " + c.getRelation());
                }
            }

            // Preserve the existing objective formulation.
            final Expression obj = ebm.addExpression("objective");

            for (Map.Entry<String, Double> term :
                    model.getObjectiveCoefficients().entrySet()) {

                obj.set(oj.get(term.getKey()), term.getValue());
            }

            final boolean maximise =
                    model.getDirection() == OptimizationDirection.MAXIMIZE;

            obj.weight(maximise ? -1.0d : 1.0d);

            final Optimisation.Result result = ebm.minimise();

            LOGGER.fine(MessageFormat.format(
                    "ojAlgo: legacy={0}, state={1}",
                    legacy, result.getState()
            ));

            // A feasible result alone does not establish optimality.
            if (result.getState() == null
                    || !result.getState().isOptimal()
                    || result.count() != n) {

                return failedSolution(model);
            }

            // Read the complete solution vector directly.
            final Map<String, Double> values =
                    new LinkedHashMap<>(n);

            for (int i = 0; i < n; i++) {
                values.put(
                        vars.get(i).getName(),
                        result.doubleValue(i)
                );
            }

            if (!validateSolution(model, values)) {
                LOGGER.fine(MessageFormat.format(
                        "Rejected invalid ojAlgo solution (legacy={0}).",
                        legacy
                ));

                return failedSolution(model);
            }

            // Recompute the original objective.
            double objectiveValue = 0.0d;

            for (Map.Entry<String, Double> term :
                    model.getObjectiveCoefficients().entrySet()) {

                objectiveValue +=
                        term.getValue() * values.get(term.getKey());
            }

            if (!Double.isFinite(objectiveValue)) {
                return failedSolution(model);
            }

            return new LPSolution(values, objectiveValue, true);

        } catch (RuntimeException ex) {
            LOGGER.log(
                    Level.FINE,
                    "ojAlgo solver attempt failed.",
                    ex
            );

            return failedSolution(model);
        }
    }

    /**
     * Validate the solution against the original LP.
     */
    private boolean validateSolution(
            AbstractLPModel model,
            Map<String, Double> values) {

        double maxBoundViolation = 0.0d;
        double maxConstraintViolation = 0.0d;

        for (Variable v : model.getVariables()) {
            final Double x = values.get(v.getName());

            if (x == null || !Double.isFinite(x)
                    || Double.isNaN(v.getLowerBound())
                    || Double.isNaN(v.getUpperBound())) {

                return false;
            }

            maxBoundViolation = Math.max(
                    maxBoundViolation,
                    v.getLowerBound() - x
            );

            maxBoundViolation = Math.max(
                    maxBoundViolation,
                    x - v.getUpperBound()
            );
        }

        for (Constraint c : model.getConstraints()) {
            double lhs = 0.0d;

            for (Map.Entry<String, Double> term :
                    c.getCoefficients().entrySet()) {

                final Double x = values.get(term.getKey());

                if (x == null) {
                    return false;
                }

                lhs += term.getValue() * x;
            }

            if (!Double.isFinite(lhs)
                    || !Double.isFinite(c.getRhs())) {

                return false;
            }

            final double violation;

            switch (c.getRelation()) {
                case EQ:
                    violation = Math.abs(lhs - c.getRhs());
                    break;
                case LEQ:
                    violation = lhs - c.getRhs();
                    break;
                case GEQ:
                    violation = c.getRhs() - lhs;
                    break;
                default:
                    throw new IllegalArgumentException(
                            "Unknown relation: " + c.getRelation());
            }

            maxConstraintViolation = Math.max(
                    maxConstraintViolation,
                    violation
            );
        }

        LOGGER.fine(MessageFormat.format(
                "ojAlgo validation: boundViolation={0}, constraintViolation={1}",
                maxBoundViolation, maxConstraintViolation
        ));

        return maxBoundViolation <= VALIDATION_TOLERANCE
                && maxConstraintViolation <= VALIDATION_TOLERANCE;
    }

    private LPSolution failedSolution(AbstractLPModel model) {
        final Map<String, Double> values = new LinkedHashMap<>();

        for (Variable v : model.getVariables()) {
            values.put(v.getName(), 0.0d);
        }

        return new LPSolution(values, Double.NaN, false);
    }
}
