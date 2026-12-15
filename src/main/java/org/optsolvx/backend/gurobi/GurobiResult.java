package org.optsolvx.backend.gurobi;

import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.Variable;
import org.optsolvx.solver.LPSolution;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Checks the native solution in the original LP coordinates. */
final class GurobiResult {

    private GurobiResult() {
    }

    static LPSolution validate(AbstractLPModel model, double[] point, double reportedObjective) {
        List<Variable> variables = model.getVariables();
        if (point == null || point.length != variables.size() || !Double.isFinite(reportedObjective)) {
            return failed(model);
        }

        Map<String, Double> values = new LinkedHashMap<>();
        for (int i = 0; i < point.length; i++) {
            Variable variable = variables.get(i);
            if (!LpValidation.withinBounds(variable, point[i])) {
                return failed(model);
            }
            values.put(variable.getName(), point[i]);
        }

        for (Constraint row : model.getConstraints()) {
            if (!LpValidation.satisfies(row, values)) {
                return failed(model);
            }

            // Preserve the extra checks for derived zero constraints.
            if (GurobiSolver.hasSmallCoefficient(row, GurobiSolver.constraintDivisor(row))
                    && GurobiSolver.isSignDefiniteZeroEquality(model, row)) {
                for (Map.Entry<String, Double> term : row.getCoefficients().entrySet()) {
                    if (term.getValue() != 0.0d
                            && Math.abs(values.get(term.getKey())) > LpValidation.TOLERANCE) {
                        return failed(model);
                    }
                }
            }
        }

        BigDecimal exact = LpValidation.dot(model.getObjectiveCoefficients(), values);
        double objective = exact == null ? Double.NaN : exact.doubleValue();
        if (!Double.isFinite(objective) || !consistentObjective(objective, reportedObjective)) {
            return failed(model);
        }
        return new LPSolution(values, objective, true);
    }

    // Native accumulation can round to a neighbour. Never apply this to feasibility.
    private static boolean consistentObjective(double objective, double reported) {
        return Math.abs(objective - reported) <= LpValidation.TOLERANCE
                || reported == Math.nextDown(objective)
                || reported == Math.nextUp(objective);
    }

    static LPSolution failed(AbstractLPModel model) {
        Map<String, Double> values = new LinkedHashMap<>();
        for (Variable v : model.getVariables()) {
            values.put(v.getName(), 0.0d);
        }
        return new LPSolution(values, Double.NaN, false);
    }
}
