package org.optsolvx.tests.lp.glop;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.Constraint.Relation;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.solver.LPSolution;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GlopResultTest {
    private static final double TOL = 1e-6d;

    private static AbstractLPModel model(String... names) {
        AbstractLPModel m = new AbstractLPModel();
        for (String name : names) {
            m.addVariable(name, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        }
        return m;
    }

    private static LPSolution validate(AbstractLPModel m, double nativeValue, double... point)
            throws ReflectiveOperationException {
        m.build();
        Method method = Class.forName("org.optsolvx.backend.glop.GlopResult")
                .getDeclaredMethod("validate", AbstractLPModel.class, double[].class, double.class);
        method.setAccessible(true);
        return (LPSolution) method.invoke(null, m, point, nativeValue);
    }

    private static void rejected(LPSolution result) {
        assertFalse(result.isFeasible());
        assertTrue(Double.isNaN(result.getObjectiveValue()));
        assertTrue(result.getVariableValues().values().stream().allMatch(v -> v == 0.0d));
    }

    @ParameterizedTest
    @EnumSource(Relation.class)
    void cancellationPreservesEveryOrder(Relation relation) throws Exception {
        Map<String, Double> coeffs = Map.of("x", 1e16d, "y", 1.0d, "z", -1e16d);
        for (String order : new String[]{"xyz", "xzy", "yxz", "yzx", "zxy", "zyx"}) {
            Map<String, Double> row = new LinkedHashMap<>();
            for (String name : order.split("")) {
                row.put(name, coeffs.get(name));
            }
            for (double rhs : new double[]{0.0d, 1.0d, 2.0d}) {
                AbstractLPModel m = model("x", "y", "z");
                m.addConstraint("balance", row, relation, rhs);
                boolean valid = rhs == 1.0d || (relation == Relation.LEQ && rhs > 1.0d)
                        || (relation == Relation.GEQ && rhs < 1.0d);
                assertEquals(valid, validate(m, 0.0d, 1.0d, 1.0d, 1.0d).isFeasible(), order);
            }
        }
    }

    @Test
    void signedObjectivePreservesCancellation() throws Exception {
        for (double sign : new double[]{1.0d, -1.0d}) {
            AbstractLPModel m = model("x", "y", "z");
            m.setObjective(Map.of("x", sign * 1e16d, "y", sign, "z", -sign * 1e16d),
                    OptimizationDirection.MAXIMIZE);
            assertEquals(sign, validate(m, sign, 1.0d, 1.0d, 1.0d).getObjectiveValue());
            rejected(validate(m, 0.0d, 1.0d, 1.0d, 1.0d));
        }
    }

    @Test
    void preservesProductsBeforeRounding() throws Exception {
        Map<String, Double> row = Map.of("x", 100000001.0d, "y", -10000000200000000.0d);
        AbstractLPModel m = model("x", "y");
        m.addConstraint("wrong", row, Relation.EQ, 0.0d);
        rejected(validate(m, 0.0d, 100000001.0d, 1.0d));
        m = model("x", "y");
        m.addConstraint("right", row, Relation.EQ, 1.0d);
        m.setObjective(row, OptimizationDirection.MINIMIZE);
        assertEquals(1.0d, validate(m, 1.0d, 100000001.0d, 1.0d).getObjectiveValue());
    }

    @Test
    void originalUnitsDetermineFeasibility() throws Exception {
        AbstractLPModel m = model("x", "y");
        m.addConstraint("row", Map.of("x", 0.15d, "y", -0.45d), Relation.GEQ, 0.0d);
        rejected(validate(m, 0.0d, 3e12d, 1e12d));
        m = model("x");
        m.addConstraint("small", Map.of("x", 0.25d), Relation.EQ, 0.0d);
        assertTrue(validate(m, 0.0d, 4.0d * TOL).isFeasible());
        rejected(validate(m, 0.0d, Math.nextUp(4.0d * TOL)));
    }

    @ParameterizedTest
    @EnumSource(Relation.class)
    void subtractsRhsBeforeComparingWithTolerance(Relation relation) throws Exception {
        AbstractLPModel m = model("x", "y");
        m.addConstraint("row", Map.of("x", 1.0d, "y", 1.0d), relation, 1e16d);
        for (double d : new double[]{Math.nextDown(TOL), TOL, Math.nextUp(TOL)}) {
            assertEquals(d <= TOL || relation == Relation.GEQ, validate(m, 0.0d, 1e16d, d).isFeasible());
            assertEquals(d <= TOL || relation == Relation.LEQ, validate(m, 0.0d, 1e16d, -d).isFeasible());
        }
    }

    @Test
    void checksBoundsAndDerivedZeros() throws Exception {
        AbstractLPModel m = new AbstractLPModel();
        m.addVariable("x", 0.0d, 0.0d);
        for (double sign : new double[]{-1.0d, 1.0d}) {
            assertTrue(validate(m, 0.0d, sign * TOL).isFeasible());
            rejected(validate(m, 0.0d, sign * Math.nextUp(TOL)));
            assertTrue(validate(m, sign * TOL, 0.0d).isFeasible());
            rejected(validate(m, sign * Math.nextUp(TOL), 0.0d));
        }
        m = new AbstractLPModel();
        m.addVariable("x", 0.0d, 1.0d);
        m.addVariable("y", 0.0d, 1.0d);
        m.addConstraint("zero", Map.of("x", 1e-8d, "y", 1.0d), Relation.EQ, 0.0d);
        rejected(validate(m, 0.0d, 1.0d, 0.0d));
        assertTrue(validate(m, 0.0d, 0.0d, 0.0d).isFeasible());
    }

    @Test
    void rejectsMissingValues() throws Exception {
        AbstractLPModel m = model("x");
        rejected(validate(m, 0.0d));
        rejected(validate(m, 0.0d, 1.0d, 2.0d));
        rejected(validate(m, 0.0d, (double[]) null));
        m.setObjective(Map.of("missing", 1.0d), OptimizationDirection.MINIMIZE);
        rejected(validate(m, 0.0d, 1.0d));
        m = model("x");
        m.addConstraint("bad", Map.of("missing", 1.0d), Relation.EQ, 0.0d);
        rejected(validate(m, 0.0d, 1.0d));
    }

    @Test
    void rejectsNonFiniteData() throws Exception {
        for (double bad : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            AbstractLPModel m = model("x");
            rejected(validate(m, bad, 1.0d));
            rejected(validate(m, 0.0d, bad));
            m.setObjective(Map.of("x", bad), OptimizationDirection.MINIMIZE);
            rejected(validate(m, 0.0d, 0.0d));
            m = model("x");
            m.addConstraint("row", Map.of("x", bad), Relation.EQ, 0.0d);
            rejected(validate(m, 0.0d, 0.0d));
            m = model("x");
            m.addConstraint("row", Map.of("x", 1.0d), Relation.EQ, bad);
            rejected(validate(m, 0.0d, 0.0d));
        }
    }

    @Test
    void rejectsObjectiveOverflow() throws Exception {
        AbstractLPModel m = model("x", "y");
        m.setObjective(Map.of("x", Double.MAX_VALUE, "y", -Double.MAX_VALUE), OptimizationDirection.MINIMIZE);
        rejected(validate(m, Double.MAX_VALUE, 2.0d, 0.0d));
        assertEquals(0.0d, validate(m, 0.0d, 2.0d, 2.0d).getObjectiveValue());
    }

    @Test
    void checksReportedObjectiveButReturnsRecomputedValue() throws Exception {
        for (double sign : new double[]{1.0d, -1.0d}) {
            AbstractLPModel m = model("x", "y");
            m.setObjective(Map.of("x", sign * 0.1d, "y", sign * 0.3d), OptimizationDirection.MAXIMIZE);
            double expected = new BigDecimal(sign * 0.1d).multiply(new BigDecimal(1e12d)).doubleValue();
            double reported = sign * (0.1d / 0.3d) * 1e12d * 0.3d;
            assertTrue(Math.abs(reported - expected) > TOL);
            assertEquals(expected, validate(m, reported, 1e12d, 0.0d).getObjectiveValue());
            rejected(validate(m, Math.nextAfter(reported, sign * Double.MAX_VALUE), 1e12d, 0.0d));
        }
    }

    @Test
    void scalingPreservesEveryBit() throws Exception {
        Method divisor = Class.forName("org.optsolvx.backend.glop.GlopSolver")
                .getDeclaredMethod("constraintDivisor", Constraint.class);
        divisor.setAccessible(true);
        for (double largest : new double[]{0.45d, 0.1d, Double.MIN_NORMAL, 3.0d * Double.MIN_VALUE}) {
            double smaller = largest / 3.0d;
            Constraint row = model("x").addConstraint("row", Map.of("x", smaller), Relation.EQ, largest);
            double scale = (double) divisor.invoke(null, row);
            assertTrue(largest / scale >= 1.0d && largest / scale < 2.0d);
            assertEquals(0, new BigDecimal(smaller / scale).multiply(new BigDecimal(scale))
                    .compareTo(new BigDecimal(smaller)));
        }
    }

    @Test
    void matchesGurobiForCommonNumericalChecks() throws Exception {
        Method gurobi = Class.forName("org.optsolvx.backend.gurobi.GurobiResult")
                .getDeclaredMethod("validate", AbstractLPModel.class, double[].class, double.class);
        gurobi.setAccessible(true);
        for (Relation relation : Relation.values()) {
            AbstractLPModel m = model("x", "y", "z");
            m.addConstraint("row", Map.of("x", 1e16d, "y", 1.0d, "z", -1e16d), relation, 0.0d);
            m.setObjective(Map.of("x", 1e11d), OptimizationDirection.MINIMIZE);
            m.build();
            double adjacent = Math.nextUp(1e11d);
            for (double y : new double[]{-Math.nextUp(TOL), -TOL, TOL, Math.nextUp(TOL)}) {
                double[] point = {1.0d, y, 1.0d};
                for (double reported : new double[]{1e11d, adjacent, Math.nextUp(adjacent)}) {
                    LPSolution expected = (LPSolution) gurobi.invoke(null, m, point, reported);
                    LPSolution result = validate(m, reported, point);
                    assertEquals(expected.isFeasible(), result.isFeasible());
                    assertEquals(expected.getObjectiveValue(), result.getObjectiveValue());
                    assertEquals(expected.getVariableValues(), result.getVariableValues());
                }
            }
        }
    }
}
