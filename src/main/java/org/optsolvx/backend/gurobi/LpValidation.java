package org.optsolvx.backend.gurobi;

import org.optsolvx.model.Constraint;
import org.optsolvx.model.Variable;

import java.math.BigDecimal;
import java.util.Map;

/** Checks the original LP independently of any native model transformations. */
final class LpValidation {
    static final double TOLERANCE = 1e-6d;
    private static final BigDecimal LIMIT = new BigDecimal(TOLERANCE);

    private LpValidation() {
    }

    static boolean withinBounds(Variable variable, double x) {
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

    static boolean satisfies(Constraint row, Map<String, Double> values) {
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

    /** Preserve both binary operands before multiplication. Invalid terms return null. */
    static BigDecimal dot(Map<String, Double> terms, Map<String, Double> values) {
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
}
