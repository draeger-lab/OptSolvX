
package org.optsolvx.tests.lp.commonsmath;

import org.apache.commons.math3.linear.Array2DRowRealMatrix;
import org.apache.commons.math3.optim.linear.LinearConstraint;
import org.apache.commons.math3.optim.linear.LinearObjectiveFunction;
import org.apache.commons.math3.optim.linear.Relationship;
import org.apache.commons.math3.optim.linear.StabilizedSimplexSolver;
import org.apache.commons.math3.optim.nonlinear.scalar.GoalType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.optsolvx.backend.commonsmath.CommonsMathSolver;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.solver.LPSolution;
import org.optsolvx.solver.LPSolverAdapter;
import org.optsolvx.tests.lp.BaseLPSolverTest;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class CommonsMathSolverTest extends BaseLPSolverTest {

    private static final double TOL = 1e-6;

    @Override
    protected LPSolverAdapter getSolver() {
        return new CommonsMathSolver();
    }

    @Test
    void solve_requires_build() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, 10.0d);

        assertThrows(
                IllegalStateException.class,
                () -> getSolver().solve(model));
    }

    @Test
    void solve_requires_non_null_model() {
        assertThrows(
                IllegalArgumentException.class,
                () -> getSolver().solve(null));
    }

    @Test
    void testMinimizationWithEquality() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);
        model.addVariable("y", 0.0d, 10.0d);

        model.addConstraint(
                "balance",
                Map.of("x", 1.0d, "y", 1.0d),
                Constraint.Relation.EQ,
                5.0d);

        model.setObjective(
                Map.of("x", 2.0d, "y", 3.0d),
                OptimizationDirection.MINIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(5.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(0.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(10.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testFixedVariableSubstitution() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 2.0d, 2.0d);
        model.addVariable("y", 0.0d, 10.0d);

        model.addConstraint(
                "balance",
                Map.of("x", 1.0d, "y", 1.0d),
                Constraint.Relation.EQ,
                5.0d);

        model.setObjective(
                Map.of("x", 4.0d, "y", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(2.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(3.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(11.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testAllVariablesFixed() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 2.0d, 2.0d);
        model.addVariable("y", -3.0d, -3.0d);

        model.addConstraint(
                "balance",
                Map.of("x", 1.0d, "y", 1.0d),
                Constraint.Relation.EQ,
                -1.0d);

        model.setObjective(
                Map.of("x", 2.0d, "y", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(2.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(-3.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(1.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testNegativeBounds() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", -10.0d, -2.0d);

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(-2.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(-2.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testBoundsCrossingZero() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", -5.0d, 10.0d);

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MINIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(-5.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(-5.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testInfiniteUpperBound() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, Double.POSITIVE_INFINITY);

        model.addConstraint(
                "limit",
                Map.of("x", 1.0d),
                Constraint.Relation.LEQ,
                7.0d);

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(7.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(7.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testInfiniteLowerBound() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", Double.NEGATIVE_INFINITY, 0.0d);

        model.addConstraint(
                "limit",
                Map.of("x", 1.0d),
                Constraint.Relation.GEQ,
                -4.0d);

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MINIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(-4.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(-4.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testFreeVariable() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable(
                "x",
                Double.NEGATIVE_INFINITY,
                Double.POSITIVE_INFINITY);

        model.addConstraint(
                "limit",
                Map.of("x", 1.0d),
                Constraint.Relation.LEQ,
                -2.0d);

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(-2.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(-2.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testEqualVariableMerging() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);
        model.addVariable("y", 0.0d, 4.0d);

        model.addConstraint(
                "coupling",
                Map.of("x", 1.0d, "y", -1.0d),
                Constraint.Relation.EQ,
                0.0d);

        model.setObjective(
                Map.of("x", 1.0d, "y", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(4.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(4.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(8.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testOppositeVariableMerging() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", -10.0d, 10.0d);
        model.addVariable("y", -4.0d, 4.0d);

        model.addConstraint(
                "coupling",
                Map.of("x", 1.0d, "y", 1.0d),
                Constraint.Relation.EQ,
                0.0d);

        model.setObjective(
                Map.of("x", 1.0d, "y", -1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(4.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(-4.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(8.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testZeroFluxPropagation() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);
        model.addVariable("y", 0.0d, 10.0d);
        model.addVariable("z", 0.0d, 10.0d);

        model.addConstraint(
                "balance",
                Map.of("x", 1.0d, "y", 1.0d),
                Constraint.Relation.EQ,
                0.0d);

        model.addConstraint(
                "coupling",
                Map.of("y", 1.0d, "z", -1.0d),
                Constraint.Relation.EQ,
                0.0d);

        model.setObjective(
                Map.of("z", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(0.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(0.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(0.0d, sol.getVariableValues().get("z"), TOL);
        assertEquals(0.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testInfeasibleModel() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 1.0d);

        model.addConstraint(
                "impossible",
                Map.of("x", 1.0d),
                Constraint.Relation.GEQ,
                2.0d);

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertFalse(sol.isFeasible());
        assertTrue(Double.isNaN(sol.getObjectiveValue()));
    }

    @Test
    void testUnboundedModel() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, Double.POSITIVE_INFINITY);

        model.addConstraint(
                "lower",
                Map.of("x", 1.0d),
                Constraint.Relation.GEQ,
                1.0d);

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertFalse(sol.isFeasible());
        assertTrue(Double.isNaN(sol.getObjectiveValue()));
    }

    @Test
    void testDegenerateConstraints() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 10.0d);
        model.addVariable("y", 0.0d, 10.0d);

        model.addConstraint(
                "balance1",
                Map.of("x", 1.0d, "y", 1.0d),
                Constraint.Relation.EQ,
                4.0d);

        model.addConstraint(
                "balance2",
                Map.of("x", 2.0d, "y", 2.0d),
                Constraint.Relation.EQ,
                8.0d);

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(4.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(0.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(4.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testSmallObjectiveCoefficient() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 1.0d);

        model.setObjective(
                Map.of("x", 1e-8),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(1.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(1e-8, sol.getObjectiveValue(), 1e-12);
    }

    @Test
    void testLargeRhsDoesNotHideLimitingCoefficient() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, Double.POSITIVE_INFINITY);
        model.addConstraint("limit", Map.of("x", 1.0d),
                Constraint.Relation.LEQ, 1e12d);
        model.setObjective(Map.of("x", 1.0d), OptimizationDirection.MAXIMIZE);
        model.build();

        LPSolution sol = getSolver().solve(model);
        assertTrue(sol.isFeasible());
        assertEquals(1e12d, sol.getVariableValues().get("x"), TOL);
        assertEquals(1e12d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testNegativeLargeRhs() {
        for (Constraint.Relation relation : new Constraint.Relation[]{
                Constraint.Relation.EQ, Constraint.Relation.GEQ}) {
            AbstractLPModel model = new AbstractLPModel();
            model.addVariable("x", Double.NEGATIVE_INFINITY, 0.0d);
            model.addConstraint("limit", Map.of("x", 1.0d), relation, -1e12d);
            model.setObjective(Map.of("x", 1.0d), OptimizationDirection.MINIMIZE);
            model.build();

            LPSolution sol = getSolver().solve(model);
            assertTrue(sol.isFeasible(), relation.name());
            assertEquals(-1e12d, sol.getVariableValues().get("x"), TOL);
            assertEquals(-1e12d, sol.getObjectiveValue(), TOL);
        }
    }

    @Test
    void testSubnormalRow() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, Double.POSITIVE_INFINITY);
        model.addConstraint("limit", Map.of("x", Double.MIN_VALUE),
                Constraint.Relation.LEQ, 3.0d * Double.MIN_VALUE);
        model.setObjective(Map.of("x", 1.0d), OptimizationDirection.MAXIMIZE);
        model.build();

        LPSolution sol = getSolver().solve(model);
        assertTrue(sol.isFeasible());
        assertEquals(3.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testUnrepresentableRowScaling() {
        // Overflow of the RHS, underflow of the RHS or a nonzero term.
        for (double[] row : new double[][]{
                {Double.MIN_VALUE, 0.0d, 1.0d},
                {4.0d, 0.0d, Double.MIN_VALUE},
                {4.0d, Double.MIN_VALUE, 1.0d}}) {
            AbstractLPModel model = new AbstractLPModel();
            model.addVariable("x", 0.0d, 1.0d);
            model.addVariable("y", 0.0d, 1.0d);
            model.addConstraint("limit", Map.of("x", row[0], "y", row[1]),
                    Constraint.Relation.LEQ, row[2]);
            model.setObjective(Map.of("x", 1.0d), OptimizationDirection.MAXIMIZE);
            model.build();

            assertFalse(getSolver().solve(model).isFeasible());
        }
    }

    @Test
    void testObjectiveAcrossColumnScales() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, 0.001d);
        model.addVariable("y", 0.0d, 0.001d);
        model.addVariable("z", 0.0d, 1024.0d);
        model.setObjective(Map.of("x", 0.001d, "y", 0.001d, "z", 0.001d),
                OptimizationDirection.MAXIMIZE);
        model.build();

        LPSolution sol = getSolver().solve(model);
        assertTrue(sol.isFeasible());
        assertAll(
                () -> assertEquals(0.001d, sol.getVariableValues().get("x"), 1e-12d),
                () -> assertEquals(0.001d, sol.getVariableValues().get("y"), 1e-12d),
                () -> assertEquals(1024.0d, sol.getVariableValues().get("z"), TOL),
                () -> assertEquals(1.024002d, sol.getObjectiveValue(), 1e-12d));
    }

    @Test
    void testMixedCostsMinimization() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, 1.0d);
        model.addVariable("y", 0.0d, 1.0d);
        model.addVariable("z", 0.0d, 1.0d);
        model.addConstraint("tradeoff", Map.of("x", 1.0d, "y", 1.0d),
                Constraint.Relation.LEQ, 1.0d);
        model.setObjective(Map.of("x", -1e-10d, "y", -6e-10d, "z", -2.0d),
                OptimizationDirection.MINIMIZE);
        model.build();

        LPSolution sol = getSolver().solve(model);
        assertTrue(sol.isFeasible());
        assertEquals(0.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(1.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(1.0d, sol.getVariableValues().get("z"), TOL);
        assertEquals(-2.0000000006d, sol.getObjectiveValue(), 1e-14d);
    }

    @Test
    void testZeroObjective() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 2.0d, 3.0d);
        model.setObjective(Map.of("x", 0.0d), OptimizationDirection.MAXIMIZE);
        model.build();

        LPSolution sol = getSolver().solve(model);
        assertTrue(sol.isFeasible());
        assertEquals(0.0d, sol.getObjectiveValue());
        assertTrue(sol.getVariableValues().get("x") >= 2.0d);
        assertTrue(sol.getVariableValues().get("x") <= 3.0d);
    }

    @Test
    void testSubnormalObjectiveRatio() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, 1.0d);
        model.addVariable("y", 0.0d, 1.0d);
        model.setObjective(Map.of("x", Double.MIN_VALUE, "y", -1e-300d),
                OptimizationDirection.MAXIMIZE);
        model.build();

        LPSolution sol = getSolver().solve(model);
        assertTrue(sol.isFeasible());
        assertEquals(1.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(0.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(Double.MIN_VALUE, sol.getObjectiveValue());
    }

    @Test
    void testObjectiveScalingLimits() {
        // No common safe shift, column overflow, column underflow.
        for (double[] data : new double[][]{
                {Double.MIN_VALUE, 1.0d, 1.0d},
                {Double.MAX_VALUE, 0.0d, 2.0d},
                {Double.MIN_VALUE, 0.0d, 0.25d}}) {
            AbstractLPModel model = new AbstractLPModel();
            model.addVariable("x", 0.0d, data[2]);
            model.addVariable("y", 0.0d, 1.0d);
            model.setObjective(Map.of("x", data[0], "y", data[1]),
                    OptimizationDirection.MAXIMIZE);
            model.build();

            LPSolution sol = getSolver().solve(model);
            assertFalse(sol.isFeasible());
            assertTrue(Double.isNaN(sol.getObjectiveValue()));
        }
    }

    @Test
    void testFixedDecimalEquality() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.1d, 0.1d);
        model.addConstraint("balance", Map.of("x", 3.0d),
                Constraint.Relation.EQ, 0.3d);
        model.build();

        LPSolution sol = getSolver().solve(model);
        assertTrue(sol.isFeasible());
        assertEquals(0.1d, sol.getVariableValues().get("x"), TOL);
    }

    @ParameterizedTest
    @EnumSource(Constraint.Relation.class)
    void testConstantConstraintTolerance(Constraint.Relation relation) {
        // With x fixed at zero, a negative RHS violates LEQ and vice versa.
        final double sign = relation == Constraint.Relation.GEQ ? 1.0d : -1.0d;
        assertAll(
                () -> assertTrue(constantFeasible(relation, sign * Math.nextDown(TOL))),
                () -> assertTrue(constantFeasible(relation, sign * TOL)),
                () -> assertFalse(constantFeasible(relation, sign * Math.nextUp(TOL))),
                () -> assertTrue(constantFeasible(relation, -sign * TOL)),
                () -> assertEquals(relation != Constraint.Relation.EQ,
                        constantFeasible(relation, -sign * Math.nextUp(TOL))));
    }

    private boolean constantFeasible(Constraint.Relation relation, double rhs) {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, 0.0d);
        model.addConstraint("constant", Map.of("x", 1.0d), relation, rhs);
        model.build();
        return getSolver().solve(model).isFeasible();
    }

    private static Map<String, Double> cancellationTerms() {
        Map<String, Double> terms = new LinkedHashMap<>();
        terms.put("x", 1.0d);
        terms.put("y", 1.0d);
        terms.put("z", 1.0d);
        return terms;
    }

    @Test
    void testCancellationInOriginalConstraint() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 1e16d, 1e16d);
        model.addVariable("y", 1.0d, 1.0d);
        model.addVariable("z", -1e16d, -1e16d);
        model.addConstraint("balance", cancellationTerms(), Constraint.Relation.EQ, 1.0d);
        model.build();

        assertTrue(getSolver().solve(model).isFeasible());
    }

    @ParameterizedTest
    @EnumSource(Constraint.Relation.class)
    void testHiddenConstraintViolation(Constraint.Relation relation)
            throws ReflectiveOperationException {
        final boolean lower = relation == Constraint.Relation.GEQ;
        final double sign = lower ? -1.0d : 1.0d;
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", sign * 1e16d, sign * 1e16d);
        model.addVariable("y", sign, sign);
        // z remains active. The shifted RHS rounds away the unit term.
        model.addVariable("z", Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        Constraint row = model.addConstraint("balance", cancellationTerms(), relation, 0.0d);
        model.setObjective(Map.of("z", sign), OptimizationDirection.MAXIMIZE);
        model.build();

        Map<String, Double> candidate =
                Map.of("x", sign * 1e16d, "y", sign, "z", -sign * 1e16d);
        assertAll(
                () -> assertFalse(validate(row, candidate)),
                () -> assertFalse(getSolver().solve(model).isFeasible()));
    }

    @Test
    void testOriginalResidualPrecision() throws ReflectiveOperationException {
        Constraint largeRhs = new Constraint("large", Map.of("x", 1.0d, "y", 1.0d),
                Constraint.Relation.EQ, 1e16d);
        Constraint tinyExcess = new Constraint("tiny", Map.of("x", 1.0d, "y", 1.0d),
                Constraint.Relation.LEQ, 0.0d);
        Constraint products = new Constraint("products", Map.of("x", 2.0d, "y", -2.0d),
                Constraint.Relation.EQ, 0.0d);

        assertAll(
                () -> assertFalse(validate(largeRhs, Map.of("x", 1e16d, "y", 1.0d))),
                () -> assertFalse(validate(tinyExcess, Map.of("x", TOL, "y", Double.MIN_VALUE))),
                () -> assertTrue(validate(products, Map.of(
                        "x", Double.MAX_VALUE, "y", Double.MAX_VALUE))),
                () -> assertFalse(validate(products, Map.of(
                        "x", Double.MAX_VALUE, "y", 0.0d))));
    }

    @Test
    void testInvalidConstraintValues() throws ReflectiveOperationException {
        Constraint row = new Constraint("row", Map.of("x", 1.0d), Constraint.Relation.EQ, 0.0d);
        assertFalse(validate(row, Map.of()));
        for (double invalid : new double[]{
                Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertFalse(validate(row, Map.of("x", invalid)));
            assertFalse(validate(new Constraint("bad", Map.of("x", invalid),
                    Constraint.Relation.EQ, 0.0d), Map.of("x", 0.0d)));
            assertFalse(validate(new Constraint("bad", Map.of("x", 1.0d),
                    Constraint.Relation.LEQ, invalid), Map.of("x", 0.0d)));
        }
    }

    @Test
    void testNonFiniteConstraintInput() {
        for (double[] row : new double[][]{
                {Double.NaN, 0.0d}, {1.0d, Double.POSITIVE_INFINITY}}) {
            AbstractLPModel model = new AbstractLPModel();
            model.addVariable("x", 0.0d, 1.0d);
            model.addConstraint("bad", Map.of("x", row[0]), Constraint.Relation.EQ, row[1]);
            model.build();

            assertFalse(getSolver().solve(model).isFeasible());
        }
    }

    // Exercise the final validator independently of presolve.
    private static boolean validate(Constraint row, Map<String, Double> values)
            throws ReflectiveOperationException {
        Method method = CommonsMathSolver.class.getDeclaredMethod(
                "validateConstraints", List.class, Map.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, List.of(row), values);
    }

    @Test
    void testNoConstraintMinimum() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, Double.POSITIVE_INFINITY);
        model.setObjective(Map.of("x", 1.0d), OptimizationDirection.MINIMIZE);
        model.build();

        LPSolution sol = getSolver().solve(model);
        assertTrue(sol.isFeasible());
        assertEquals(0.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(0.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testNoConstraintUnbounded() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, Double.POSITIVE_INFINITY);
        model.setObjective(Map.of("x", 1.0d), OptimizationDirection.MAXIMIZE);
        model.build();

        LPSolution sol = getSolver().solve(model);
        assertFalse(sol.isFeasible());
        assertTrue(Double.isNaN(sol.getObjectiveValue()));
    }

    @Test
    void testAllRowsRemovedByPresolve() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 4.0d, Double.POSITIVE_INFINITY);
        model.addVariable("y", 2.0d, 2.0d);
        model.addConstraint("fixed", Map.of("y", 3.0d), Constraint.Relation.EQ, 6.0d);
        model.setObjective(Map.of("x", -1.0d, "y", 3.0d), OptimizationDirection.MAXIMIZE);
        model.build();

        LPSolution sol = getSolver().solve(model);
        assertTrue(sol.isFeasible());
        assertEquals(4.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(2.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(2.0d, sol.getObjectiveValue(), TOL);
    }

    @Test
    void testDegenerateLeavingRows() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, Double.POSITIVE_INFINITY);
        model.addVariable("y", 0.0d, 3.0d);
        // Distinct increasing pivots in [1, 2) keep their order after scaling.
        for (int i = 0; i < 128; i++) {
            model.addConstraint("limit" + i, Map.of("x", 1.0d + i / 128.0d),
                    Constraint.Relation.LEQ, 0.0d);
        }
        model.setObjective(Map.of("x", 2.0d, "y", 1.0d), OptimizationDirection.MAXIMIZE);
        model.build();

        LPSolution sol = getSolver().solve(model);
        assertTrue(sol.isFeasible());
        double x = sol.getVariableValues().get("x");
        assertEquals(0.0d, x, TOL);
        assertEquals(3.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(3.0d, sol.getObjectiveValue(), TOL);
        for (Constraint row : model.getConstraints()) {
            assertTrue(row.getCoefficients().get("x") * x <= row.getRhs() + TOL);
        }
    }

    @Test
    void testPivotScanAndTieBreaking() throws ReflectiveOperationException {
        double[] entries = new double[128];
        for (int i = 0; i < entries.length; i++) {
            entries[i] = 1.0d + i / 128.0d;
        }
        entries[126] = entries[127];
        assertPivot(entries, new double[entries.length], 127);
    }

    @Test
    void testPivotGuardKeepsWeakerAlternative() throws ReflectiveOperationException {
        // Row 3 is at the cutoff. It rules out step 0.1001 but permits 0.0995.
        assertPivot(new double[]{1e-9d, 1.5e-9d, 1e-10d},
                new double[]{0.0995d * 1e-9d, 0.1001d * 1.5e-9d, 0.0d}, 1);
    }

    @Test
    void testPivotScanWithManyRejectedRows() throws ReflectiveOperationException {
        double[] entries = new double[128];
        double[] rhs = new double[entries.length];
        for (int i = 0; i < entries.length - 1; i++) {
            entries[i] = 1e-9d * (1.0d + i / 128.0d);
            rhs[i] = entries[i] * (i == 0 ? 0.0995d : 0.1001d);
        }
        // Only the first candidate passes the last row's guard.
        entries[127] = 1e-10d;
        assertPivot(entries, rhs, 1);
    }

    // Inspect one pivot in the package-private Commons Math 3.6.1 tableau.
    private static void assertPivot(double[] entries, double[] rhs, int expectedRow)
            throws ReflectiveOperationException {
        List<LinearConstraint> rows = new ArrayList<>();
        for (int i = 0; i < entries.length; i++) {
            rows.add(new LinearConstraint(new double[]{entries[i]}, Relationship.LEQ, rhs[i]));
        }

        Class<?> type = Class.forName("org.apache.commons.math3.optim.linear.SimplexTableau");
        var constructor = type.getDeclaredConstructor(LinearObjectiveFunction.class,
                Collection.class, GoalType.class, boolean.class, double.class, int.class);
        constructor.setAccessible(true);
        Object tableau = constructor.newInstance(new LinearObjectiveFunction(
                new double[]{1.0d}, 0.0d), rows, GoalType.MAXIMIZE, true, TOL, 10);

        var field = type.getDeclaredField("tableau");
        field.setAccessible(true);
        var original = (Array2DRowRealMatrix) field.get(tableau);
        var counting = new Array2DRowRealMatrix(original.getDataRef(), false) {
            int reads;

            @Override
            public double getEntry(int row, int column) {
                if (row > 0 && column == 1) {
                    reads++;
                }
                return super.getEntry(row, column);
            }
        };
        field.set(tableau, counting);
        Method iterate = StabilizedSimplexSolver.class.getDeclaredMethod("doIteration", type);
        iterate.setAccessible(true);
        iterate.invoke(new StabilizedSimplexSolver(), tableau);

        Method basic = type.getDeclaredMethod("getBasicRow", int.class);
        basic.setAccessible(true);
        assertEquals(expectedRow, basic.invoke(tableau, 1));
        // Count column accesses, independent of CPU speed and JIT warmup.
        assertTrue(counting.reads <= 12 * entries.length, "Pivot column reads: " + counting.reads);
    }

    @Test
    void testRepeatedSolve() {
        LPSolverAdapter solver = getSolver();

        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", -5.0d, 10.0d);

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution first = solver.solve(model);

        assertTrue(first.isFeasible());
        assertEquals(10.0d, first.getObjectiveValue(), TOL);

        model.setObjective(
                Map.of("x", 1.0d),
                OptimizationDirection.MINIMIZE);

        model.build();

        LPSolution second = solver.solve(model);

        assertTrue(second.isFeasible());
        assertEquals(-5.0d, second.getObjectiveValue(), TOL);

        assertEquals(10.0d, first.getObjectiveValue(), TOL);
    }

    @Test
    void testMergedObjectiveCancellation() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 0.0d, 1.0d);
        model.addVariable("y", 0.0d, 1.0d);
        model.addVariable("z", 0.0d, 1.0d);

        model.addConstraint(
                "couplingXY",
                Map.of("x", 1.0d, "y", -1.0d),
                Constraint.Relation.EQ,
                0.0d);

        model.addConstraint(
                "couplingYZ",
                Map.of("y", 1.0d, "z", -1.0d),
                Constraint.Relation.EQ,
                0.0d);

        model.setObjective(
                Map.of("x", 1e16d, "y", 1.0d, "z", -1e16d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(1.0d, sol.getVariableValues().get("x"), TOL);
        assertEquals(1.0d, sol.getVariableValues().get("y"), TOL);
        assertEquals(1.0d, sol.getVariableValues().get("z"), TOL);
        assertEquals(1.0d, sol.getObjectiveValue(), TOL);
    }
    @Test
    void testFixedObjectiveCancellation() {
        AbstractLPModel model = new AbstractLPModel();

        model.addVariable("x", 1.0d, 1.0d);
        model.addVariable("y", 1.0d, 1.0d);
        model.addVariable("z", 1.0d, 1.0d);

        model.setObjective(
                Map.of("x", 1e16d, "y", 1.0d, "z", -1e16d),
                OptimizationDirection.MAXIMIZE);

        model.build();

        LPSolution sol = getSolver().solve(model);

        assertTrue(sol.isFeasible());
        assertEquals(1.0d, sol.getObjectiveValue(), TOL);
    }
}
