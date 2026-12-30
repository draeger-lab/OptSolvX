package org.optsolvx.tests.lp.ojalgo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.optsolvx.backend.ojalgo.OjAlgoSolver;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.solver.LPSolution;
import org.optsolvx.solver.LPSolverAdapter;
import org.optsolvx.tests.lp.BaseLPSolverTest;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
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

    @ParameterizedTest
    @EnumSource(Constraint.Relation.class)
    void validatesCancellationInEveryTermOrder(Constraint.Relation relation)
            throws ReflectiveOperationException {

        Map<String, Double> coefficients = Map.of("x", 1e16d, "y", 1.0d, "z", -1e16d);
        Map<String, Double> values = Map.of("x", 1.0d, "y", 1.0d, "z", 1.0d);
        for (String order : List.of("xyz", "xzy", "yxz", "yzx", "zxy", "zyx")) {
            Map<String, Double> row = new LinkedHashMap<>();
            for (String name : order.split("")) {
                row.put(name, coefficients.get(name));
            }

            // The exact left-hand side is 1 in every permutation.
            assertTrue(validate(rowModel(row, relation, 1.0d), values), order);
            assertEquals(relation == Constraint.Relation.GEQ,
                    validate(rowModel(row, relation, 0.0d), values), order);
            assertEquals(relation == Constraint.Relation.LEQ,
                    validate(rowModel(row, relation, 2.0d), values), order);
        }
    }

    @Test
    void validatesProductsBeforeRounding() throws ReflectiveOperationException {
        // (10^8 + 1)^2 - (10^16 + 2 * 10^8) = 1.
        Map<String, Double> row = Map.of("x", 100000001.0d, "y", -10000000200000000.0d);
        Map<String, Double> values = Map.of("x", 100000001.0d, "y", 1.0d);
        assertFalse(validate(rowModel(row, Constraint.Relation.EQ, 0.0d), values));
        assertTrue(validate(rowModel(row, Constraint.Relation.EQ, 1.0d), values));

        // The stored binary value of 0.1 is slightly larger than 1/10.
        assertFalse(validate(rowModel(Map.of("x", 1e16d), Constraint.Relation.LEQ, 1e15d),
                Map.of("x", 0.1d)));
    }

    @ParameterizedTest
    @EnumSource(Constraint.Relation.class)
    void comparesExactResidualsAtTheInclusiveTolerance(Constraint.Relation relation)
            throws ReflectiveOperationException {

        AbstractLPModel model = rowModel(
                Map.of("x", 1.0d, "y", 1.0d), relation, 1e16d);
        for (double delta : new double[]{Math.nextDown(TOLERANCE), TOLERANCE,
                Math.nextUp(TOLERANCE)}) {
            boolean within = delta <= TOLERANCE;
            assertEquals(within || relation == Constraint.Relation.GEQ,
                    validate(model, Map.of("x", 1e16d, "y", delta)));
            assertEquals(within || relation == Constraint.Relation.LEQ,
                    validate(model, Map.of("x", 1e16d, "y", -delta)));
        }
    }

    @Test
    void checksInclusiveBoundTolerance() throws ReflectiveOperationException {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, 0.0d);
        model.build();
        for (double sign : new double[]{-1.0d, 1.0d}) {
            assertTrue(validate(model, Map.of("x", sign * TOLERANCE)));
            assertFalse(validate(model, Map.of("x", sign * Math.nextUp(TOLERANCE))));
        }
    }

    @Test
    void rejectsNonFiniteRowData() throws ReflectiveOperationException {
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY}) {
            assertFalse(validate(rowModel(Map.of("x", invalid), Constraint.Relation.EQ, 0.0d),
                    Map.of("x", 0.0d)));
            assertFalse(validate(rowModel(Map.of("x", 1.0d), Constraint.Relation.LEQ, invalid),
                    Map.of("x", 0.0d)));
        }
    }

    @Test
    void recomputesObjectiveWithoutLosingSmallTermsOrRoundingProducts() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 1.0d, 1.0d);
        model.addVariable("y", 1.0d, 1.0d);
        model.addVariable("z", 1.0d, 1.0d);
        model.addVariable("w", 100000001.0d, 100000001.0d);
        model.setObjective(Map.of("x", 1e16d, "y", 1.0d, "z", -1e16d),
                OptimizationDirection.MAXIMIZE);
        model.build();

        LPSolverAdapter solver = getSolver();
        LPSolution first = solver.solve(model);
        assertTrue(first.isFeasible());
        assertEquals(1.0d, first.getObjectiveValue());

        model.setObjective(Map.of("w", 100000001.0d, "x", -10000000200000000.0d),
                OptimizationDirection.MINIMIZE);
        model.build();
        LPSolution second = solver.solve(model);
        assertTrue(second.isFeasible());
        assertEquals(1.0d, second.getObjectiveValue());
    }

    @Test
    void rejectsAnOverflowingObjective() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 2.0d, 2.0d);
        model.setObjective(Map.of("x", Double.MAX_VALUE), OptimizationDirection.MAXIMIZE);
        model.build();

        LPSolution solution = getSolver().solve(model);
        assertFalse(solution.isFeasible());
        assertTrue(Double.isNaN(solution.getObjectiveValue()));
    }

    private static AbstractLPModel rowModel(Map<String, Double> row,
            Constraint.Relation relation, double rhs) {
        AbstractLPModel model = new AbstractLPModel();
        for (String name : row.keySet()) {
            model.addVariable(name, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        }
        model.addConstraint("row", row, relation, rhs);
        model.build();
        return model;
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
