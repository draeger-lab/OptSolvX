package org.optsolvx.backend.gurobi;

import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.Variable;
import org.optsolvx.solver.LPSolution;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks the native solution in the original LP coordinates.
 */
final class GurobiResult {

    private static final double TOLERANCE = 1e-6d;

    private GurobiResult() {
    }

    static LPSolution validate(
            AbstractLPModel model,
            double[] point,
            double reportedObjective) {

        final List<Variable> variables = model.getVariables();

        if (point.length != variables.size()
                || !Double.isFinite(reportedObjective)) {

            return failed(model);
        }

        final Map<String, Double> values = new LinkedHashMap<>();

        // Validate variable values and bounds.
        for (int i = 0; i < point.length; i++) {

            final Variable v = variables.get(i);
            final double x = point[i];

            if (!Double.isFinite(x)
                    || v.getLowerBound() - x > TOLERANCE
                    || x - v.getUpperBound() > TOLERANCE) {

                return failed(model);
            }

            values.put(v.getName(), x);
        }

        // Validate constraints in the original LP.
        for (Constraint row : model.getConstraints()) {

            final double divisor =
                    GurobiSolver.constraintDivisor(row);

            // Independently validate derived zero constraints.
            if (GurobiSolver.hasSmallCoefficient(row, divisor)
                    && GurobiSolver.isSignDefiniteZeroEquality(model, row)) {

                for (Map.Entry<String, Double> term :
                        row.getCoefficients().entrySet()) {

                    if (term.getValue() != 0.0d
                            && Math.abs(values.get(term.getKey()))
                            > TOLERANCE) {

                        return failed(model);
                    }
                }
            }

            final double residual =
                    dot(row.getCoefficients(), values, divisor)
                            - row.getRhs() / divisor;

            if (!Double.isFinite(residual)) {
                return failed(model);
            }

            switch (row.getRelation()) {
                case EQ:
                    if (Math.abs(residual) > TOLERANCE) {
                        return failed(model);
                    }
                    break;

                case LEQ:
                    if (residual > TOLERANCE) {
                        return failed(model);
                    }
                    break;

                case GEQ:
                    if (residual < -TOLERANCE) {
                        return failed(model);
                    }
                    break;
            }
        }

        // Recompute the objective in its original units.
        final double objective = dot(
                model.getObjectiveCoefficients(),
                values,
                1.0d
        );

        if (!Double.isFinite(objective)
                || Math.abs(objective - reportedObjective)
                > TOLERANCE) {

            return failed(model);
        }

        return new LPSolution(values, objective, true);
    }

    private static double dot(
            Map<String, Double> terms,
            Map<String, Double> values,
            double divisor) {

        double sum = 0.0d;

        for (Map.Entry<String, Double> term : terms.entrySet()) {
            sum += (term.getValue() / divisor)
                    * values.get(term.getKey());
        }

        return sum;
    }

    static LPSolution failed(AbstractLPModel model) {

        final Map<String, Double> values = new LinkedHashMap<>();

        for (Variable v : model.getVariables()) {
            values.put(v.getName(), 0.0d);
        }

        return new LPSolution(values, Double.NaN, false);
    }
}
