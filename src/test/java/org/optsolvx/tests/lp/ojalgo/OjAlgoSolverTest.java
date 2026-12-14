package org.optsolvx.tests.lp.ojalgo;

import org.junit.jupiter.api.Test;
import org.optsolvx.backend.ojalgo.OjAlgoSolver;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.solver.LPSolution;
import org.optsolvx.solver.LPSolverAdapter;
import org.optsolvx.tests.lp.BaseLPSolverTest;

import java.lang.reflect.Method;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class OjAlgoSolverTest extends BaseLPSolverTest {

    private static final double TOLERANCE = 1e-6d;

    @Override
    protected LPSolverAdapter getSolver() {
        return new OjAlgoSolver();
    }

    @Test
    void testSolveRequiresNonNullModel() {
        assertThrows(
                IllegalArgumentException.class,
                () -> getSolver().solve(null)
        );
    }

    @Test
    void testSolveRequiresBuiltModel() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, 10.0d);

        assertThrows(
                IllegalStateException.class,
                () -> getSolver().solve(model)
        );
    }

    @Test
    void testMinimizationWithMixedConstraints() {
        AbstractLPModel model =
                createMixedConstraintModel(
                        OptimizationDirection.MINIMIZE);

        LPSolution solution = getSolver().solve(model);

        assertTrue(solution.isFeasible());
        assertEquals(1.0d, solution.getVariableValues().get("x"), TOLERANCE);
        assertEquals(3.0d, solution.getVariableValues().get("y"), TOLERANCE);
        assertEquals(1.0d, solution.getObjectiveValue(), TOLERANCE);
    }

    @Test
    void testMaximizationWithMixedConstraints() {
        AbstractLPModel model =
                createMixedConstraintModel(
                        OptimizationDirection.MAXIMIZE);

        LPSolution solution = getSolver().solve(model);

        assertTrue(solution.isFeasible());
        assertEquals(3.0d, solution.getVariableValues().get("x"), TOLERANCE);
        assertEquals(1.0d, solution.getVariableValues().get("y"), TOLERANCE);
        assertEquals(3.0d, solution.getObjectiveValue(), TOLERANCE);
    }

    @Test
    void testInfeasibleModelReturnsFailedSolution() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);

        model.addConstraint(
                "c1", Map.of("x", 1.0d),
                Constraint.Relation.LEQ, 2.0d);

        model.addConstraint(
                "c2", Map.of("x", 1.0d),
                Constraint.Relation.GEQ, 5.0d);

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution solution = getSolver().solve(model);

        assertFalse(solution.isFeasible());
        assertTrue(Double.isNaN(solution.getObjectiveValue()));
        assertEquals(0.0d, solution.getVariableValues().get("x"), TOLERANCE);
    }

    @Test
    void testUnboundedObjectiveReturnsFailedSolution() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, Double.POSITIVE_INFINITY);
        model.setObjective(Map.of("x", 1.0d), OptimizationDirection.MAXIMIZE);
        model.build();

        LPSolution solution = getSolver().solve(model);

        assertFalse(solution.isFeasible());
        assertTrue(Double.isNaN(solution.getObjectiveValue()));
        assertEquals(Map.of("x", 0.0d), solution.getVariableValues());
    }

    @Test
    void testValidationAcceptsFeasibleVector()
            throws ReflectiveOperationException {

        AbstractLPModel model =
                createMixedConstraintModel(
                        OptimizationDirection.MAXIMIZE);

        assertTrue(validate(
                model, Map.of("x", 2.0d, "y", 2.0d)));

        // Small numerical deviations are permitted.
        assertTrue(validate(
                model, Map.of("x", 2.0d, "y", 2.0d + 1e-8d)));
    }

    @Test
    void testValidationRejectsConstraintViolations()
            throws ReflectiveOperationException {

        AbstractLPModel model =
                createMixedConstraintModel(
                        OptimizationDirection.MAXIMIZE);

        // Equality violation.
        assertFalse(validate(
                model, Map.of("x", 2.0d, "y", 3.0d)));

        // Upper constraint violation.
        assertFalse(validate(
                model, Map.of("x", 4.0d, "y", 0.0d)));

        // Lower constraint violation.
        assertFalse(validate(
                model, Map.of("x", 0.0d, "y", 4.0d)));
    }

    @Test
    void testValidationRejectsBoundViolations()
            throws ReflectiveOperationException {

        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);
        model.build();

        assertFalse(validate(model, Map.of("x", -1.0d)));
        assertFalse(validate(model, Map.of("x", 11.0d)));

        assertTrue(validate(model, Map.of("x", 0.0d)));
        assertTrue(validate(model, Map.of("x", 10.0d)));
    }

    @Test
    void testValidationRejectsNonFiniteValues()
            throws ReflectiveOperationException {

        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);
        model.build();

        assertFalse(validate(model, Map.of("x", Double.NaN)));
        assertFalse(validate(model, Map.of("x", Double.POSITIVE_INFINITY)));
        assertFalse(validate(model, Map.of("x", Double.NEGATIVE_INFINITY)));
    }

    @Test
    void testValidationRejectsMissingVariableValues()
            throws ReflectiveOperationException {

        AbstractLPModel model =
                createMixedConstraintModel(
                        OptimizationDirection.MAXIMIZE);

        assertFalse(validate(model, Map.of("x", 2.0d)));
        assertFalse(validate(model, Map.of()));
    }

    private AbstractLPModel createMixedConstraintModel(
            OptimizationDirection direction) {

        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);
        model.addVariable("y", 0.0d, 10.0d);

        model.addConstraint(
                "equality",
                Map.of("x", 1.0d, "y", 1.0d),
                Constraint.Relation.EQ,
                4.0d);

        model.addConstraint(
                "upper",
                Map.of("x", 1.0d),
                Constraint.Relation.LEQ,
                3.0d);

        model.addConstraint(
                "lower",
                Map.of("x", 1.0d),
                Constraint.Relation.GEQ,
                1.0d);

        model.setObjective(
                Map.of("x", 1.0d),
                direction);

        model.build();

        return model;
    }

    // Test the internal validator with controlled solution vectors.
    private boolean validate(
            AbstractLPModel model,
            Map<String, Double> values)
            throws ReflectiveOperationException {

        Method method = OjAlgoSolver.class.getDeclaredMethod(
                "validateSolution",
                AbstractLPModel.class,
                Map.class
        );

        method.setAccessible(true);

        return (Boolean) method.invoke(
                new OjAlgoSolver(), model, values);
    }
}
