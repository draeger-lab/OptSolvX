package org.optsolvx.backend.glop;

import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.Variable;
import org.optsolvx.solver.LPSolution;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Checks the returned point in original LP units, independently of native scaling. */
final class GlopResult {
    private static final double TOLERANCE = 1e-6d;
    private static final BigDecimal LIMIT = new BigDecimal(TOLERANCE);

    private GlopResult() {
    }

    static LPSolution validate(AbstractLPModel model, double[] point, double reportedObjective) {
        List<Variable> variables = model.getVariables();
        if (point == null || point.length != variables.size() || !Double.isFinite(reportedObjective)) {
            return failed(model);
        }

        Map<String, Double> values = new LinkedHashMap<>();
        for (int i = 0; i < point.length; i++) {
            Variable variable = variables.get(i);
            if (!withinBounds(variable, point[i])) {
                return failed(model);
            }
            values.put(variable.getName(), point[i]);
        }

        for (Constraint row : model.getConstraints()) {
            if (!satisfies(row, values)) {
                return failed(model);
            }
            // GLOP replaces every sign-definite zero equality with individual zeros.
            if (GlopSolver.isSignDefiniteZeroEquality(model, row)) {
                for (Map.Entry<String, Double> term : row.getCoefficients().entrySet()) {
                    if (term.getValue() != 0.0d && Math.abs(values.get(term.getKey())) > TOLERANCE) {
                        return failed(model);
                    }
                }
            }
        }

        BigDecimal exact = dot(model.getObjectiveCoefficients(), values);
        double objective = exact == null ? Double.NaN : exact.doubleValue();
        if (!Double.isFinite(objective) || !consistentObjective(objective, reportedObjective)) {
            return failed(model);
        }
        return new LPSolution(values, objective, true);
    }

    // Restrict the extra rounding allowance to the native objective.
    private static boolean consistentObjective(double objective, double reported) {
        return Math.abs(objective - reported) <= TOLERANCE
                || reported == Math.nextDown(objective)
                || reported == Math.nextUp(objective);
    }

    private static boolean withinBounds(Variable variable, double x) {
        double lower = variable.getLowerBound();
        double upper = variable.getUpperBound();
        if (!Double.isFinite(x) || !(lower <= upper)
                || lower == Double.POSITIVE_INFINITY || upper == Double.NEGATIVE_INFINITY) {
            return false;
        }
        if (x < lower) {
            return new BigDecimal(lower).subtract(new BigDecimal(x)).compareTo(LIMIT) <= 0;
        }
        if (x > upper) {
            return new BigDecimal(x).subtract(new BigDecimal(upper)).compareTo(LIMIT) <= 0;
        }
        return true;
    }

    private static boolean satisfies(Constraint row, Map<String, Double> values) {
        BigDecimal lhs = dot(row.getCoefficients(), values);
        if (lhs == null || !Double.isFinite(row.getRhs()) || row.getRelation() == null) {
            return false;
        }
        BigDecimal residual = lhs.subtract(new BigDecimal(row.getRhs()));
        switch (row.getRelation()) {
            case EQ:
                return residual.abs().compareTo(LIMIT) <= 0;
            case LEQ:
                return residual.compareTo(LIMIT) <= 0;
            case GEQ:
                return residual.negate().compareTo(LIMIT) <= 0;
            default:
                return false;
        }
    }

    /** Preserve the stored binary operands before multiplication. Invalid terms return null. */
    private static BigDecimal dot(Map<String, Double> terms, Map<String, Double> values) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Map.Entry<String, Double> term : terms.entrySet()) {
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

    static LPSolution failed(AbstractLPModel model) {
        Map<String, Double> values = new LinkedHashMap<>();
        for (Variable variable : model.getVariables()) {
            values.put(variable.getName(), 0.0d);
        }
        return new LPSolution(values, Double.NaN, false);
    }
}
