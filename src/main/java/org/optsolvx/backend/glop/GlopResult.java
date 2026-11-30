package org.optsolvx.backend.glop;

import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.Variable;
import org.optsolvx.solver.LPSolution;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Validates GLOP solutions in the original LP coordinates.
 */
final class GlopResult {

    private static final double TOLERANCE = 1e-6d;

    private GlopResult() {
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

            Variable variable = variables.get(i);
            double x = point[i];

            if (!Double.isFinite(x)
                    || variable.getLowerBound() - x > TOLERANCE
                    || x - variable.getUpperBound() > TOLERANCE) {

                return failed(model);
            }

            values.put(variable.getName(), x);
        }

        // Validate the original constraints.
        for (Constraint row : model.getConstraints()) {

            if (GlopSolver.isSignDefiniteZeroEquality(model, row)) {

                for (Map.Entry<String, Double> term :
                        row.getCoefficients().entrySet()) {

                    if (term.getValue() != 0.0d
                            && Math.abs(values.get(term.getKey()))
                            > TOLERANCE) {

                        return failed(model);
                    }
                }
            }

            double divisor = GlopSolver.constraintDivisor(row);

            double residual =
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

                default:
                    return failed(model);
            }
        }

        // Recompute the objective in its original units.
        double objective = dot(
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
            Map<String, Double> coefficients,
            Map<String, Double> values,
            double divisor) {

        double sum = 0.0d;

        for (Map.Entry<String, Double> term :
                coefficients.entrySet()) {

            sum += (term.getValue() / divisor)
                    * values.get(term.getKey());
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