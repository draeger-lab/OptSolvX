package org.optsolvx.tests.lp.gurobi;

import org.junit.jupiter.api.Test;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.solver.LPSolution;
import org.optsolvx.solver.LPSolverAdapter;
import org.optsolvx.solver.OptSolvXConfig;
import org.optsolvx.tests.lp.BaseLPSolverTest;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(
        named = "optsolvx.test.gurobi",
        matches = "true"
)

class GurobiSolverTest extends BaseLPSolverTest {
    private static final double TOL = 1e-6d;

    @Override
    protected LPSolverAdapter getSolver() {
        return OptSolvXConfig.resolve(null, "gurobi");
    }

    @Test
    void solve_requires_non_null_model() {
        assertThrows(IllegalArgumentException.class, () -> getSolver().solve(null));
    }

    @Test
    void solve_requires_build() {
        assertThrows(IllegalStateException.class, () -> getSolver().solve(new AbstractLPModel()));
    }

    @Test
    void solvesMixedRelationsAndBoundsInBothDirections() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("fixed", -2.0d, -2.0d);
        model.addVariable("x", Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        model.addVariable("y", Double.NEGATIVE_INFINITY, -1.0d);
        model.addVariable("slack", 0.0d, Double.POSITIVE_INFINITY);
        model.addConstraint("balance", Map.of("x", 2.0d, "y", 1.0d, "fixed", 1.0d),
                Constraint.Relation.EQ, -5.0d);
        model.addConstraint("floor", Map.of("x", 1.0d), Constraint.Relation.GEQ, -4.0d);
        model.addConstraint("cap", Map.of("x", 1.0d, "slack", 1.0d), Constraint.Relation.LEQ, 3.0d);
        model.setObjective(Map.of("x", -2.0d, "fixed", 1.0d), OptimizationDirection.MINIMIZE);
        model.build();
        LPSolverAdapter solver = getSolver();
        LPSolution minimum = solver.solve(model);
        assertTrue(minimum.isFeasible());
        assertEquals(List.of("fixed", "x", "y", "slack"), List.copyOf(minimum.getVariableValues().keySet()));
        assertEquals(3.0d, minimum.getVariableValues().get("x"), TOL);
        assertEquals(-9.0d, minimum.getVariableValues().get("y"), TOL);
        assertEquals(0.0d, minimum.getVariableValues().get("slack"), TOL);
        assertEquals(-8.0d, minimum.getObjectiveValue(), TOL);

        model.setDirection(OptimizationDirection.MAXIMIZE);
        model.build();
        LPSolution maximum = solver.solve(model);
        assertTrue(maximum.isFeasible());
        assertEquals(-1.0d, maximum.getVariableValues().get("x"), TOL);
        assertEquals(-1.0d, maximum.getVariableValues().get("y"), TOL);
        assertEquals(0.0d, maximum.getObjectiveValue(), TOL);
        assertEquals(-8.0d, minimum.getObjectiveValue(), TOL);
    }

    @Test
    void infeasibleRowReturnsFailedSolution() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, 1.0d);
        model.addConstraint("floor", Map.of("x", 1.0d), Constraint.Relation.GEQ, 2.0d);
        model.build();
        assertFailed(getSolver().solve(model));
    }

    @Test
    void unboundedObjectiveReturnsFailedSolution() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, Double.POSITIVE_INFINITY);
        model.setObjective(Map.of("x", 1.0d), OptimizationDirection.MAXIMIZE);
        model.build();
        assertFailed(getSolver().solve(model));
    }

    @Test
    void smallObjectiveRetainsItsOriginalUnits() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, 1.0d);
        model.setObjective(Map.of("x", 1e-8d), OptimizationDirection.MAXIMIZE);
        model.build();
        LPSolution result = getSolver().solve(model);
        assertTrue(result.isFeasible());
        assertEquals(1.0d, result.getVariableValues().get("x"), TOL);
        assertEquals(1e-8d, result.getObjectiveValue(), 1e-12d);
    }

    @Test
    void emptyObjectiveSolvesAFeasibilityProblem() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 3.0d, 3.0d);
        model.build();
        LPSolution result = getSolver().solve(model);
        assertTrue(result.isFeasible());
        assertEquals(3.0d, result.getVariableValues().get("x"), TOL);
        assertEquals(0.0d, result.getObjectiveValue(), TOL);
    }

    private static void assertFailed(LPSolution result) {
        assertFalse(result.isFeasible());
        assertTrue(Double.isNaN(result.getObjectiveValue()));
        assertEquals(Map.of("x", 0.0d), result.getVariableValues());
    }

    @Test
    void solve_preserves_small_equality_constraints() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);

        model.addConstraint(
                "smallEquality",
                Map.of("x", 1e-14d),
                Constraint.Relation.EQ,
                2e-14d
        );

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MAXIMIZE
        );

        model.build();

        LPSolution solution = getSolver().solve(model);

        assertTrue(solution.isFeasible());
        assertEquals(2.0d, solution.getVariableValues().get("x"), TOL);
        assertEquals(2.0d, solution.getObjectiveValue(), TOL);
    }

    @Test
    void solve_preserves_small_geq_constraints() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);

        model.addConstraint(
                "smallLowerBound",
                Map.of("x", 1e-14d),
                Constraint.Relation.GEQ,
                3e-14d
        );

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MINIMIZE
        );

        model.build();

        LPSolution solution = getSolver().solve(model);

        assertTrue(solution.isFeasible());
        assertEquals(3.0d, solution.getVariableValues().get("x"), TOL);
        assertEquals(3.0d, solution.getObjectiveValue(), TOL);
    }

    @Test
    void solve_preserves_mixed_constraint_coefficients() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);
        model.addVariable("y", 0.0d, 1.0d);

        model.addConstraint(
                "mixedBalance",
                Map.of("x", 1e-14d, "y", 1.0d),
                Constraint.Relation.EQ,
                0.0d
        );

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MAXIMIZE
        );

        model.build();

        LPSolution solution = getSolver().solve(model);

        assertTrue(solution.isFeasible());
        assertEquals(0.0d, solution.getVariableValues().get("x"), TOL);
        assertEquals(0.0d, solution.getVariableValues().get("y"), TOL);
        assertEquals(0.0d, solution.getObjectiveValue(), TOL);
    }

    @Test
    void solve_detects_infeasible_zero_flux_constraint() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 1.0d, 10.0d);
        model.addVariable("y", 0.0d, 1.0d);

        model.addConstraint(
                "balance",
                Map.of("x", 1e-14d, "y", 1.0d),
                Constraint.Relation.EQ,
                0.0d
        );

        model.build();

        LPSolution solution = getSolver().solve(model);

        assertFalse(solution.isFeasible());
        assertTrue(Double.isNaN(solution.getObjectiveValue()));
    }

    @Test
    void solve_rejects_unsupported_coefficient_range() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);
        model.addVariable("y", 0.0d, 1.0d);

        model.addConstraint(
                "mixedBalance",
                Map.of("x", 1e-14d, "y", -1.0d),
                Constraint.Relation.EQ,
                0.0d
        );

        model.build();

        assertThrows(
                IllegalArgumentException.class,
                () -> getSolver().solve(model)
        );
    }

    @Test
    void solve_preserves_small_constraint_coefficients() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);

        model.addConstraint(
                "smallConstraint",
                Map.of("x", 1e-14d),
                Constraint.Relation.LEQ,
                1e-14d
        );

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MAXIMIZE
        );

        model.build();

        LPSolution solution = getSolver().solve(model);

        assertTrue(solution.isFeasible());

        assertEquals(
                1.0d,
                solution.getVariableValues().get("x"),
                1e-6d
        );

        assertEquals(
                1.0d,
                solution.getObjectiveValue(),
                1e-6d
        );
    }

    @Test
    void acceptsLargeObjectivesAfterScaling() {
        for (double sign : new double[]{1.0d, -1.0d}) {
            AbstractLPModel model = new AbstractLPModel();
            model.addVariable("x", 1.0d, 1.0d);
            model.addVariable("y", 1e12d, 1e12d);
            model.setObjective(Map.of("x", sign * 0.1d, "y", sign * 0.03d),
                    OptimizationDirection.MAXIMIZE);
            model.build();

            LPSolution solution = getSolver().solve(model);
            assertTrue(solution.isFeasible());
            assertEquals(sign * 30000000000.1d, solution.getObjectiveValue());
        }
    }
}
