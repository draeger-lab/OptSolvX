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

import java.math.BigDecimal;
import java.text.MessageFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Solve once with the default ojAlgo LP solver and check the original LP.
 */
public final class OjAlgoSolver implements LPSolverAdapter {

    private static final Logger LOGGER =
            Logger.getLogger(OjAlgoSolver.class.getName());

    // Preserve the inclusive threshold used by the double-based API.
    private static final BigDecimal VALIDATION_TOLERANCE = new BigDecimal(1e-6d);

    private final Function<ExpressionsBasedModel, Optimisation.Result> minimise;

    public OjAlgoSolver() {
        this(ExpressionsBasedModel::minimise);
    }

    OjAlgoSolver(Function<ExpressionsBasedModel, Optimisation.Result> minimise) {
        this.minimise = minimise;
    }

    @Override
    public LPSolution solve(AbstractLPModel model) {
        if (model == null) {
            throw new IllegalArgumentException("Model must not be null.");
        }

        if (!model.isBuilt()) {
            throw new IllegalStateException("Model must be built before solving.");
        }

        final ExpressionsBasedModel ebm = new ExpressionsBasedModel();
        try {
            final List<Variable> vars = model.getVariables();
            final int n = vars.size();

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

            final Optimisation.Result result = minimise.apply(ebm);
            if (result == null) {
                return failedSolution(model);
            }

            LOGGER.fine(MessageFormat.format(
                    "ojAlgo: state={0}", result.getState()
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
                LOGGER.fine("Rejected invalid ojAlgo solution.");
                return failedSolution(model);
            }

            // Round once, after evaluating the original (unweighted) objective.
            BigDecimal objective = dotProduct(model.getObjectiveCoefficients(), values);
            double objectiveValue = objective == null ? Double.NaN : objective.doubleValue();
            if (!Double.isFinite(objectiveValue)) {
                return failedSolution(model);
            }

            return new LPSolution(values, objectiveValue, true);

        } catch (RuntimeException ex) {
            LOGGER.log(
                    Level.FINE,
                    "ojAlgo solver failed.",
                    ex
            );

            return failedSolution(model);
        } finally {
            ebm.dispose();
        }
    }

    /**
     * Evaluate the stored binary operands exactly. Return null for missing or
     * non-finite terms. Rounding even a single product can hide a violation.
     */
    private static BigDecimal dotProduct(
            Map<String, Double> coefficients, Map<String, Double> values) {

        BigDecimal sum = BigDecimal.ZERO;
        for (Map.Entry<String, Double> term : coefficients.entrySet()) {
            Double a = term.getValue();
            Double x = values.get(term.getKey());
            if (a == null || x == null || !Double.isFinite(a) || !Double.isFinite(x)) {
                return null;
            }
            if (a != 0.0d && x != 0.0d) {
                sum = sum.add(new BigDecimal(a).multiply(new BigDecimal(x)));
            }
        }
        return sum;
    }

    private static boolean validateSolution(
            AbstractLPModel model, Map<String, Double> values) {

        for (Variable v : model.getVariables()) {
            Double x = values.get(v.getName());
            double lower = v.getLowerBound();
            double upper = v.getUpperBound();
            if (x == null || !Double.isFinite(x)
                    || Double.isNaN(lower) || Double.isNaN(upper) || lower > upper
                    || lower == Double.POSITIVE_INFINITY || upper == Double.NEGATIVE_INFINITY) {
                return false;
            }
            // Only pay for exact subtraction when outside a finite bound.
            if (x < lower && new BigDecimal(lower).subtract(new BigDecimal(x))
                    .compareTo(VALIDATION_TOLERANCE) > 0) {
                return false;
            }
            if (x > upper && new BigDecimal(x).subtract(new BigDecimal(upper))
                    .compareTo(VALIDATION_TOLERANCE) > 0) {
                return false;
            }
        }

        for (Constraint c : model.getConstraints()) {
            BigDecimal lhs = dotProduct(c.getCoefficients(), values);
            if (lhs == null || !Double.isFinite(c.getRhs())) {
                return false;
            }

            BigDecimal residual = lhs.subtract(new BigDecimal(c.getRhs()));
            final BigDecimal violation;
            switch (c.getRelation()) {
                case EQ:
                    violation = residual.abs();
                    break;
                case LEQ:
                    violation = residual;
                    break;
                case GEQ:
                    violation = residual.negate();
                    break;
                default:
                    throw new IllegalArgumentException("Unknown relation: " + c.getRelation());
            }

            if (violation.compareTo(VALIDATION_TOLERANCE) > 0) {
                LOGGER.fine(() -> MessageFormat.format(
                        "ojAlgo constraint {0} violated by {1}", c.getName(), violation.toString()));
                return false;
            }
        }
        return true;
    }

    private LPSolution failedSolution(AbstractLPModel model) {
        final Map<String, Double> values = new LinkedHashMap<>();

        for (Variable v : model.getVariables()) {
            values.put(v.getName(), 0.0d);
        }

        return new LPSolution(values, Double.NaN, false);
    }
}
