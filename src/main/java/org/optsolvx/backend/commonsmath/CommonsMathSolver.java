
package org.optsolvx.backend.commonsmath;

import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Variable;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.solver.LPSolution;
import org.optsolvx.solver.LPSolverAdapter;

import org.apache.commons.math3.optim.PointValuePair;
import org.apache.commons.math3.optim.MaxIter;
import org.apache.commons.math3.optim.linear.*;
import org.apache.commons.math3.optim.nonlinear.scalar.GoalType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CommonsMathSolver implements LPSolverAdapter {

    private static final java.util.logging.Logger SOLVER_LOGGER =
            java.util.logging.Logger.getLogger(
                    CommonsMathSolver.class.getName());


    private static final int MAX_ITERS = 50_000;
    private static final double TOL = 1e-6;
    private static final BigDecimal EXACT_TOL = new BigDecimal(TOL);
    // Match the Phase 2 reduced-cost test in StabilizedSimplexSolver.
    private static final double OPTIMALITY_TOLERANCE = 1e-6d;

    @Override
    public LPSolution solve(AbstractLPModel model) {

        // Preserve the existing input validation.
        if (model == null || !model.isBuilt()) {
            return solveAttempt(model, false);
        }

        // Reject non-finite input before exact presolve arithmetic.
        for (Constraint row : model.getConstraints()) {
            if (!Double.isFinite(row.getRhs())) {
                return failedSolution(model.getVariables());
            }
            for (Double coefficient : row.getCoefficients().values()) {
                if (coefficient == null || !Double.isFinite(coefficient)) {
                    return failedSolution(model.getVariables());
                }
            }
        }

        // Prefer a smaller tableau for large LPs.
        final boolean lowerShiftFirst =
                model.getVariables().size() >= 8192;

        final LPSolution first =
                solveAttempt(model, lowerShiftFirst);

        if (first.isFeasible()) {
            return first;
        }

        SOLVER_LOGGER.fine(
                "LP_STRATEGY_RETRY: "
                        + (lowerShiftFirst
                            ? "CENTERED"
                            : "LOWER_SHIFT"));

        return solveAttempt(model, !lowerShiftFirst);
    }


    private LPSolution solveAttempt(
            final AbstractLPModel model,
            final boolean lowerShift) {

        SOLVER_LOGGER.fine(
                "LP_STRATEGY: "
                        + (lowerShift
                            ? "LOWER_SHIFT"
                            : "CENTERED"));
        if (model == null) {
            throw new IllegalArgumentException("Model must not be null.");
        }

        if (!model.isBuilt()) {
            throw new IllegalStateException("Model must be built.");
        }

        final List<Variable> vars = model.getVariables();
        final int n = vars.size();

        final int[] root = new int[n];
        final int[] sign = new int[n];
        final double[] lower = new double[n];
        final double[] upper = new double[n];

        for (int i = 0; i < n; i++) {
            root[i] = i;
            sign[i] = 1;
            lower[i] = vars.get(i).getLowerBound();
            upper[i] = vars.get(i).getUpperBound();

            if (Double.isNaN(lower[i])
                    || Double.isNaN(upper[i])
                    || lower[i] == Double.POSITIVE_INFINITY
                    || upper[i] == Double.NEGATIVE_INFINITY
                    || lower[i] > upper[i]) {
                throw new IllegalArgumentException(
                        "Invalid variable bounds.");
            }
        }

        int zeroFixes = 0;
        int mergedVariables = 0;
        int passes = 0;

        boolean changed;

        // Propagate zero fluxes and signed variable equivalences.
        do {
            changed = false;
            passes++;

            for (Constraint c : model.getConstraints()) {

                if (c.getRelation() != Constraint.Relation.EQ
                        || c.getRhs() != 0.0d) {
                    continue;
                }

                final Map<Integer, BigDecimal> terms =
                        aggregate(model, c.getCoefficients(), root, sign);

                terms.entrySet().removeIf(e ->
                        lower[e.getKey()] == 0.0d
                        && upper[e.getKey()] == 0.0d);

                if (terms.isEmpty()) {
                    continue;
                }

                // A homogeneous singleton forces zero.
                if (terms.size() == 1) {
                    int r = terms.keySet().iterator().next();

                    if (lower[r] > 0.0d || upper[r] < 0.0d) {
                        return failedSolution(vars);
                    }

                    lower[r] = 0.0d;
                    upper[r] = 0.0d;

                    zeroFixes++;
                    changed = true;
                    continue;
                }

                // Detect rows whose terms all have the same sign.
                boolean nonNegative = true;
                boolean nonPositive = true;

                for (Map.Entry<Integer, BigDecimal> e
                        : terms.entrySet()) {

                    final int r = e.getKey();
                    final boolean positive =
                            e.getValue().signum() > 0;

                    nonNegative &= positive
                            ? lower[r] >= 0.0d
                            : upper[r] <= 0.0d;

                    nonPositive &= positive
                            ? upper[r] <= 0.0d
                            : lower[r] >= 0.0d;
                }

                if (nonNegative || nonPositive) {
                    for (int r : terms.keySet()) {

                        if (lower[r] > 0.0d || upper[r] < 0.0d) {
                            return failedSolution(vars);
                        }

                        lower[r] = 0.0d;
                        upper[r] = 0.0d;
                        zeroFixes++;
                    }

                    changed = true;
                    continue;
                }

                // Merge variables linked by x = y or x = -y.
                if (terms.size() == 2) {
                    List<Map.Entry<Integer, BigDecimal>> pair =
                            new ArrayList<>(terms.entrySet());

                    final int a = pair.get(0).getKey();
                    final int b = pair.get(1).getKey();

                    final BigDecimal ca = pair.get(0).getValue();
                    final BigDecimal cb = pair.get(1).getValue();

                    if (ca.abs().compareTo(cb.abs()) != 0) {
                        continue;
                    }

                    final int factor =
                            -ca.signum() * cb.signum();

                    final double lb = factor == 1
                            ? lower[a] : -upper[a];

                    final double ub = factor == 1
                            ? upper[a] : -lower[a];

                    lower[b] = Math.max(lower[b], lb);
                    upper[b] = Math.min(upper[b], ub);

                    if (lower[b] > upper[b]) {
                        return failedSolution(vars);
                    }

                    for (int i = 0; i < n; i++) {
                        if (root[i] == a) {
                            root[i] = b;
                            sign[i] *= factor;
                        }
                    }

                    mergedVariables++;
                    changed = true;
                }
            }

        } while (changed);


        final int[] index = new int[n];
        final int[] negativeIndex = new int[n];
        final int[] orientation = new int[n];
        final double[] offsets = new double[n];

        Arrays.fill(index, -1);
        Arrays.fill(negativeIndex, -1);
        Arrays.fill(orientation, 1);

        final List<Double> widths = new ArrayList<>();

        int fixedRoots = 0;
        int oneSidedRoots = 0;
        int freeRoots = 0;

        for (int i = 0; i < n; i++) {

            if (root[i] != i) {
                continue;
            }

            final double lb = lower[i];
            final double ub = upper[i];

            if (lb == ub) {
                offsets[i] = lb;
                fixedRoots++;
                continue;
            }

            if (Double.isFinite(lb)
                    && Double.isFinite(ub)) {

                if (lowerShift) {

                    // Preserve the validated finite-bound transformation.
                    offsets[i] = lb;

                    index[i] = widths.size();
                    final double width = ub - lb;

                    if (!Double.isFinite(width)) {
                        return failedSolution(vars);
                    }

                    widths.add(width);

                } else {

                    // Prefer the origin whenever it is feasible.
                    if (lb < 0.0d && ub > 0.0d) {

                        offsets[i] = 0.0d;

                        index[i] = widths.size();
                        widths.add(ub);

                        negativeIndex[i] = widths.size();
                        widths.add(-lb);

                    } else {

                        // Use the finite bound closest to zero.
                        final double width = ub - lb;

                        if (!Double.isFinite(width)) {
                            return failedSolution(vars);
                        }

                        if (ub <= 0.0d) {
                            offsets[i] = ub;
                            orientation[i] = -1;
                        } else {
                            offsets[i] = lb;
                        }

                        index[i] = widths.size();
                        widths.add(width);
                    }

                }

            } else if (Double.isFinite(lb)) {

                // Lower-bounded variable.
                offsets[i] = lb;

                index[i] = widths.size();
                widths.add(Double.POSITIVE_INFINITY);

                oneSidedRoots++;

            } else if (Double.isFinite(ub)) {

                // Upper-bounded variable.
                offsets[i] = ub;
                orientation[i] = -1;

                index[i] = widths.size();
                widths.add(Double.POSITIVE_INFINITY);

                oneSidedRoots++;

            } else {

                // Free variable: x = positive - negative.
                offsets[i] = 0.0d;

                index[i] = widths.size();
                widths.add(Double.POSITIVE_INFINITY);

                negativeIndex[i] = widths.size();
                widths.add(Double.POSITIVE_INFINITY);

                freeRoots++;
            }
        }

        final int m = widths.size();

        SOLVER_LOGGER.fine("One-sided unbounded roots: "
                + oneSidedRoots);

        SOLVER_LOGGER.fine("Free roots: " + freeRoots);

        SOLVER_LOGGER.fine("Presolve passes: " + passes);
        SOLVER_LOGGER.fine("Original variables: " + n);
        SOLVER_LOGGER.fine("Derived zero fixes: " + zeroFixes);
        SOLVER_LOGGER.fine("Merged variables: " + mergedVariables);
        SOLVER_LOGGER.fine("Fixed root variables: " + fixedRoots);
        SOLVER_LOGGER.fine("Reduced variables: " + m);



        final double[] columnScale = new double[m];

        double minimumScale = Double.POSITIVE_INFINITY;
        double maximumScale = 0.0d;

        for (int j = 0; j < m; j++) {

            final double width = widths.get(j);

            if (Double.isNaN(width)
                    || width <= 0.0d) {
                return failedSolution(vars);
            }

            final double scale =
                    Double.isInfinite(width)
                            ? 1.0d
                            : Math.scalb(
                                    1.0d,
                                    Math.getExponent(width));

            if (!Double.isFinite(scale)
                    || scale <= 0.0d) {
                return failedSolution(vars);
            }

            columnScale[j] = scale;

            minimumScale = Math.min(minimumScale, scale);
            maximumScale = Math.max(maximumScale, scale);
        }

        SOLVER_LOGGER.fine("Minimum column scale: "
                + minimumScale);

        SOLVER_LOGGER.fine("Maximum column scale: "
                + maximumScale);

        final double[] objective = new double[m];

        for (Double coefficient
                : model.getObjectiveCoefficients().values()) {

            if (coefficient == null
                    || !Double.isFinite(coefficient)) {
                return failedSolution(vars);
            }
        }

        // Aggregate signed objective coefficients before scaling.
        for (Map.Entry<Integer, BigDecimal> e
                : aggregate(
                model,
                model.getObjectiveCoefficients(),
                root,
                sign).entrySet()) {

            final int r = e.getKey();
            final BigDecimal coefficient = e.getValue();

            if (index[r] >= 0) {

                final double scaled = coefficient
                        .multiply(BigDecimal.valueOf(orientation[r]))
                        .multiply(new BigDecimal(columnScale[index[r]]))
                        .doubleValue();

                if (!Double.isFinite(scaled) || scaled == 0.0d) {
                    return failedSolution(vars);
                }

                objective[index[r]] = scaled;
            }

            if (negativeIndex[r] >= 0) {

                final double scaled = coefficient.negate()
                        .multiply(new BigDecimal(
                                columnScale[negativeIndex[r]]))
                        .doubleValue();

                if (!Double.isFinite(scaled) || scaled == 0.0d) {
                    return failedSolution(vars);
                }

                objective[negativeIndex[r]] = scaled;
            }
        }

        final List<LinearConstraint> constraints =
                new ArrayList<>();

        int removedRows = 0;

        // Substitute aliases and shift remaining coordinates.
        for (Constraint c : model.getConstraints()) {
            final double[] coefficients = new double[m];

            BigDecimal rhs = new BigDecimal(c.getRhs());

            for (Map.Entry<Integer, BigDecimal> e
                    : aggregate(model, c.getCoefficients(), root, sign).entrySet()) {

                final int r = e.getKey();

                rhs = rhs.subtract(e.getValue().multiply(
                        new BigDecimal(offsets[r])));

                if (index[r] >= 0) {
                    final double coefficient =
                            e.getValue().doubleValue()
                                    * orientation[r];

                    final double scaledCoefficient =
                            coefficient * columnScale[index[r]];

                    if (!Double.isFinite(scaledCoefficient)
                            || (coefficient != 0.0d
                            && scaledCoefficient == 0.0d)) {
                        return failedSolution(vars);
                    }

                    coefficients[index[r]] =
                            scaledCoefficient;

                    if (negativeIndex[r] >= 0) {

                        final double negative = -e.getValue().doubleValue()
                                * columnScale[negativeIndex[r]];

                        if (!Double.isFinite(negative) || negative == 0.0d) {
                            return failedSolution(vars);
                        }
                        coefficients[negativeIndex[r]] = negative;
                    }
                }
            }

            final Relationship relationship;

            switch (c.getRelation()) {
                case EQ:
                    relationship = Relationship.EQ;
                    break;
                case LEQ:
                    relationship = Relationship.LEQ;
                    break;
                case GEQ:
                    relationship = Relationship.GEQ;
                    break;
                default:
                    throw new IllegalArgumentException(
                            "Unknown relationship.");
            }

            boolean constant = true;

            for (double coefficient : coefficients) {
                if (coefficient != 0.0d) {
                    constant = false;
                    break;
                }
            }

            if (constant) {
                // The residual of a constant row is zero minus the shifted RHS.
                if (violation(c.getRelation(), rhs.negate()).compareTo(EXACT_TOL) > 0) {
                    return failedSolution(vars);
                }

                removedRows++;
                continue;
            }

            if (!Double.isFinite(rhs.doubleValue())) {
                return failedSolution(vars);
            }


            // A large RHS must not push the pivot below the cutoff.
            double maximum = 0.0d;

            for (double coefficient : coefficients) {
                maximum = Math.max(
                        maximum,
                        Math.abs(coefficient));
            }

            if (!Double.isFinite(maximum)
                    || maximum == 0.0d) {
                return failedSolution(vars);
            }

            final int shift = -binaryExponent(maximum);

            for (int j = 0; j < m; j++) {
                final double previous = coefficients[j];
                coefficients[j] = Math.scalb(previous, shift);

                if (!Double.isFinite(coefficients[j])
                        || (previous != 0.0d
                        && coefficients[j] == 0.0d)) {
                    return failedSolution(vars);
                }
            }

            final double scaledRhs =
                    Math.scalb(rhs.doubleValue(), shift);

            if (!Double.isFinite(scaledRhs)
                    || (rhs.signum() != 0
                    && scaledRhs == 0.0d)) {
                return failedSolution(vars);
            }

            constraints.add(new LinearConstraint(
                    coefficients,
                    relationship,
                    scaledRhs));

        }

        SOLVER_LOGGER.fine("Original model constraints: "
                + model.getConstraints().size());

        SOLVER_LOGGER.fine("Removed model constraints: "
                + removedRows);

        SOLVER_LOGGER.fine("Reduced model constraints: "
                + constraints.size());


        // Add finite upper bounds for transformed coordinates.
        for (int j = 0; j < m; j++) {

            if (widths.get(j) == Double.POSITIVE_INFINITY) {
                continue;
            }

            final double width =
                    widths.get(j) / columnScale[j];

            if (!Double.isFinite(width)
                    || width < 0.0d) {
                return failedSolution(vars);
            }

            final double[] coefficients = new double[m];
            coefficients[j] = 1.0d;

            constraints.add(new LinearConstraint(
                    coefficients,
                    Relationship.LEQ,
                    width));
        }


        SOLVER_LOGGER.fine("Total solver constraints: "
                + constraints.size());

        final GoalType goal =
                model.getDirection() == OptimizationDirection.MAXIMIZE
                        ? GoalType.MAXIMIZE
                        : GoalType.MINIMIZE;


        final SimplexSolver solver = new StabilizedSimplexSolver()
                .withLowerShiftStrategy(lowerShift);

        SOLVER_LOGGER.fine(
                "Using power-of-two row and column scaling");


        try {
            double[] point = new double[m];

            if (m > 0) {
                final PointValuePair result = solver.optimize(
                        new MaxIter(MAX_ITERS),
                        new LinearObjectiveFunction(
                                normalizeObjective(objective), 0.0d),
                        new LinearConstraintSet(constraints),
                        goal,
                        new NonNegativeConstraint(true)
                );

                if (result == null
                        || !Double.isFinite(result.getValue())
                        || result.getPoint() == null
                        || result.getPoint().length != m) {
                    return failedSolution(vars);
                }

                point = result.getPoint();
            }

            final Map<String, Double> values =
                    new LinkedHashMap<>();

            double boundViolation = 0.0d;

            // Reconstruct original variables.
            for (int i = 0; i < n; i++) {
                final int r = root[i];


                double coordinate = offsets[r];

                if (index[r] >= 0) {

                    coordinate += orientation[r]
                            * point[index[r]]
                            * columnScale[index[r]];
                }

                if (negativeIndex[r] >= 0) {

                    coordinate -= point[negativeIndex[r]]
                            * columnScale[negativeIndex[r]];
                }

                final double value = sign[i] * coordinate;

                if (!Double.isFinite(value)) {
                    return failedSolution(vars);
                }

                values.put(vars.get(i).getName(), value);

                boundViolation = Math.max(
                        boundViolation,
                        vars.get(i).getLowerBound() - value);

                boundViolation = Math.max(
                        boundViolation,
                        value - vars.get(i).getUpperBound());
            }

            // Recompute the objective using exact accumulation.
            BigDecimal exactObjective = BigDecimal.ZERO;

            for (Map.Entry<String, Double> e
                    : model.getObjectiveCoefficients().entrySet()) {

                exactObjective = exactObjective.add(
                        new BigDecimal(e.getValue()).multiply(
                                new BigDecimal(values.get(e.getKey()))));
            }

            final double objectiveValue = exactObjective.doubleValue();

            SOLVER_LOGGER.fine("Iterations: "
                    + solver.getIterations());

            SOLVER_LOGGER.fine("Objective: " + objectiveValue);

            SOLVER_LOGGER.fine("Maximum bound violation: "
                    + boundViolation);

            if (!Double.isFinite(objectiveValue)
                    || !Double.isFinite(boundViolation)
                    || boundViolation > TOL
                    || !validateConstraints(model.getConstraints(), values)) {
                return failedSolution(vars);
            }

            return new LPSolution(
                    values, objectiveValue, true);

        } catch (Exception ex) {
            SOLVER_LOGGER.fine("Iterations: "
                    + solver.getIterations());

            SOLVER_LOGGER.log(java.util.logging.Level.FINE,
                    ex.toString(), ex);

            return failedSolution(vars);
        }
    }

    // Aggregate signed aliases using exact coefficient arithmetic.
    private static Map<Integer, BigDecimal> aggregate(
            AbstractLPModel model,
            Map<String, Double> coefficients,
            int[] root,
            int[] sign) {

        final Map<Integer, BigDecimal> terms =
                new LinkedHashMap<>();

        for (Map.Entry<String, Double> e
                : coefficients.entrySet()) {

            final int i = model.getVariableIndex(e.getKey());

            BigDecimal coefficient =
                    new BigDecimal(e.getValue());

            if (sign[i] < 0) {
                coefficient = coefficient.negate();
            }

            terms.merge(
                    root[i],
                    coefficient,
                    BigDecimal::add);
        }

        terms.entrySet().removeIf(
                e -> e.getValue().signum() == 0);

        return terms;
    }

    // Accumulate the original residual exactly, including the RHS.
    private static boolean validateConstraints(
            List<Constraint> constraints, Map<String, Double> values) {
        BigDecimal maximum = BigDecimal.ZERO;

        for (Constraint c : constraints) {
            if (!Double.isFinite(c.getRhs())) {
                return false;
            }
            BigDecimal residual = new BigDecimal(-c.getRhs());
            for (Map.Entry<String, Double> term : c.getCoefficients().entrySet()) {
                final Double coefficient = term.getValue();
                final Double value = values.get(term.getKey());
                if (coefficient == null || !Double.isFinite(coefficient)
                        || value == null || !Double.isFinite(value)) {
                    return false;
                }

                // Avoid decimal products for zero and unit terms.
                if (value == 0.0d || coefficient == 0.0d) {
                    continue;
                }
                final BigDecimal x = new BigDecimal(value);
                if (coefficient == 1.0d) {
                    residual = residual.add(x);
                } else if (coefficient == -1.0d) {
                    residual = residual.subtract(x);
                } else {
                    residual = residual.add(new BigDecimal(coefficient).multiply(x));
                }
            }

            maximum = maximum.max(violation(c.getRelation(), residual));
        }

        SOLVER_LOGGER.fine("Maximum constraint violation: " + maximum);
        return maximum.compareTo(EXACT_TOL) <= 0;
    }

    private static BigDecimal violation(
            Constraint.Relation relation, BigDecimal residual) {
        switch (relation) {
            case EQ:
                return residual.abs();
            case LEQ:
                return residual.max(BigDecimal.ZERO);
            case GEQ:
                return residual.negate().max(BigDecimal.ZERO);
            default:
                throw new IllegalArgumentException("Unknown relationship.");
        }
    }

    // Floor of log2 for positive finite values, including subnormals.
    private static int binaryExponent(double value) {
        return value < Double.MIN_NORMAL
                ? Math.getExponent(Math.scalb(value, 54)) - 54
                : Math.getExponent(value);
    }

    /**
     * Scales small objective coefficients without changing the optimum.
     */
    private static double[] normalizeObjective(double[] objective) {
        double minimum = Double.POSITIVE_INFINITY;
        double maximum = 0.0d;

        for (double coefficient : objective) {
            if (!Double.isFinite(coefficient)) {
                throw new IllegalStateException(
                        "Non-finite objective coefficient.");
            }

            if (coefficient != 0.0d) {
                minimum = Math.min(minimum, Math.abs(coefficient));
                maximum = Math.max(maximum, Math.abs(coefficient));
            }
        }

        if (maximum == 0.0d) {
            return objective;
        }

        // Keep the existing scaling for small objectives. Increase the
        // common shift only as needed to clear the strict cost cutoff.
        final int maxExponent = binaryExponent(maximum);
        int shift = Math.max(0, -maxExponent);
        if (Math.scalb(minimum, shift) <= OPTIMALITY_TOLERANCE) {
            shift = binaryExponent(OPTIMALITY_TOLERANCE) - binaryExponent(minimum);
            if (Math.scalb(minimum, shift) <= OPTIMALITY_TOLERANCE) {
                shift++;
            }
        }

        if (shift == 0) {
            return objective;
        }
        if (maxExponent + shift > Double.MAX_EXPONENT) {
            throw new IllegalStateException(
                    "Objective range exceeds safe power-of-two scaling.");
        }

        final double[] normalized = objective.clone();
        for (int j = 0; j < normalized.length; j++) {
            normalized[j] = Math.scalb(normalized[j], shift);
        }

        return normalized;
    }

    private static LPSolution failedSolution(
            List<Variable> vars) {

        final Map<String, Double> values =
                new LinkedHashMap<>();

        for (Variable variable : vars) {
            values.put(variable.getName(), 0.0d);
        }

        return new LPSolution(
                values, Double.NaN, false);
    }
}
