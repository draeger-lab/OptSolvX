package org.optsolvx.tests.lp.gurobi;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint.Relation;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.solver.LPSolution;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Exercise the package-private validator independently of a native solve. */
class GurobiResultTest {
    private static final double TOL = 1e-6d;

    private static LPSolution validate(AbstractLPModel model, double reported, double... point)
            throws ReflectiveOperationException {
        model.build();
        Method method = Class.forName("org.optsolvx.backend.gurobi.GurobiResult")
                .getDeclaredMethod("validate", AbstractLPModel.class, double[].class, double.class);
        method.setAccessible(true);
        return (LPSolution) method.invoke(null, model, point, reported);
    }

    private static AbstractLPModel model(String... names) {
        AbstractLPModel model = new AbstractLPModel();
        for (String name : names) {
            model.addVariable(name, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        }
        return model;
    }

    private static void rejected(LPSolution result) {
        assertFalse(result.isFeasible());
        assertTrue(Double.isNaN(result.getObjectiveValue()));
        assertTrue(result.getVariableValues().values().stream().allMatch(x -> x == 0.0d));
    }

    @ParameterizedTest
    @EnumSource(Relation.class)
    void cancellationPreservesBothSignsAndAllOrders(Relation relation) throws Exception {
        for (String order : new String[]{"xyz", "xzy", "yxz", "yzx", "zxy", "zyx"}) {
            Map<String, Double> row = new LinkedHashMap<>();
            for (String name : order.split("")) {
                row.put(name, name.equals("z") ? -1.0d : 1.0d);
            }
            AbstractLPModel m = model("x", "y", "z");
            m.addConstraint("balance", row, relation, 0.0d);
            assertEquals(relation == Relation.GEQ,
                    validate(m, 0.0d, 1e12d, 1e-5d, 1e12d).isFeasible(), order);
            assertEquals(relation == Relation.LEQ,
                    validate(m, 0.0d, 1e12d, -1e-5d, 1e12d).isFeasible(), order);
            assertTrue(validate(m, 0.0d, 1e12d, 0.0d, 1e12d).isFeasible());
        }
    }

    @Test
    void acceptsValidCancellingEquality() throws Exception {
        AbstractLPModel m = model("x", "y", "z");
        Map<String, Double> row = new LinkedHashMap<>();
        row.put("x", 1.0d);
        row.put("y", 1.0d);
        row.put("z", -1.0d);
        m.addConstraint("match", row, Relation.EQ, 1e-5d);
        assertTrue(validate(m, 0.0d, 1e12d, 1e-5d, 1e12d).isFeasible());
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
    void divisionCanHideABinaryResidual() throws Exception {
        AbstractLPModel m = model("x", "y");
        m.addConstraint("row", Map.of("x", 0.15d, "y", -0.45d), Relation.GEQ, 0.0d);
        assertEquals(0.0d, (0.15d / 0.45d) * 3e12d - 1e12d);
        rejected(validate(m, 0.0d, 3e12d, 1e12d));
    }

    @Test
    void usesOriginalUnitsForSmallRows() throws Exception {
        AbstractLPModel m = model("x");
        m.addConstraint("small", Map.of("x", 0.25d), Relation.EQ, 0.0d);
        assertTrue(validate(m, 0.0d, 4.0d * TOL).isFeasible());
        rejected(validate(m, 0.0d, Math.nextUp(4.0d * TOL)));
    }

    @ParameterizedTest
    @EnumSource(Relation.class)
    void subtractsRhsBeforeTestingTheInclusiveTolerance(Relation relation) throws Exception {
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
        }
        m = new AbstractLPModel();
        m.addVariable("x", 0.0d, 1.0d);
        m.addVariable("y", 0.0d, 1.0d);
        m.addConstraint("zero", Map.of("x", 1e-14d, "y", 1.0d), Relation.EQ, 0.0d);
        rejected(validate(m, 0.0d, 1.0d, 0.0d));
        assertTrue(validate(m, 0.0d, 0.0d, 0.0d).isFeasible());
    }

    @Test
    void rejectsIncompleteOrNonFiniteResults() throws Exception {
        AbstractLPModel m = model("x");
        rejected(validate(m, 0.0d));
        rejected(validate(m, 0.0d, 1.0d, 2.0d));
        rejected(validate(m, 0.0d, (double[]) null));
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            rejected(validate(m, invalid, 1.0d));
            rejected(validate(m, 0.0d, invalid));
        }
        m.setObjective(Map.of("missing", 1.0d), OptimizationDirection.MINIMIZE);
        rejected(validate(m, 0.0d, 1.0d));
        m = model("x");
        m.addConstraint("bad", Map.of("missing", 1.0d), Relation.EQ, 0.0d);
        rejected(validate(m, 0.0d, 1.0d));
    }

    @Test
    void recomputesSignedObjectivesAndRejectsMismatches() throws Exception {
        for (double sign : new double[]{1.0d, -1.0d}) {
            AbstractLPModel m = model("x", "y", "z");
            m.setObjective(Map.of("x", sign, "y", sign, "z", -sign), OptimizationDirection.MAXIMIZE);
            assertEquals(sign * 1e-5d, validate(m, sign * 1e-5d, 1e12d, 1e-5d, 1e12d).getObjectiveValue());
            rejected(validate(m, 0.0d, 1e12d, 1e-5d, 1e12d));
            assertTrue(validate(m, sign * TOL, 0.0d, 0.0d, 0.0d).isFeasible());
            rejected(validate(m, sign * Math.nextUp(TOL), 0.0d, 0.0d, 0.0d));
        }
    }

    @Test
    void rejectsOverflowButAllowsFiniteCancellation() throws Exception {
        AbstractLPModel m = model("x", "y");
        m.setObjective(Map.of("x", Double.MAX_VALUE, "y", -Double.MAX_VALUE), OptimizationDirection.MINIMIZE);
        rejected(validate(m, Double.MAX_VALUE, 2.0d, 0.0d));
        assertEquals(0.0d, validate(m, 0.0d, 2.0d, 2.0d).getObjectiveValue());
    }

    @Test
    void rejectsNonFiniteRowAndObjectiveData() throws Exception {
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            AbstractLPModel m = model("x");
            m.setObjective(Map.of("x", invalid), OptimizationDirection.MINIMIZE);
            rejected(validate(m, 0.0d, 0.0d));
            m = model("x");
            m.addConstraint("bad", Map.of("x", invalid), Relation.EQ, 0.0d);
            rejected(validate(m, 0.0d, 0.0d));
            m = model("x");
            m.addConstraint("bad", Map.of("x", 1.0d), Relation.EQ, invalid);
            rejected(validate(m, 0.0d, 0.0d));
        }
    }

    @Test
    void normalizationPreservesStoredCoefficientsExactly() throws Exception {
        Method divisor = Class.forName("org.optsolvx.backend.gurobi.GurobiSolver")
                .getDeclaredMethod("constraintDivisor", org.optsolvx.model.Constraint.class);
        divisor.setAccessible(true);
        for (double largest : new double[]{0.45d, 0.1d, Double.MIN_NORMAL, 3.0d * Double.MIN_VALUE}) {
            double smaller = largest / 3.0d;
            var row = model("x").addConstraint("row", Map.of("x", smaller), Relation.EQ, largest);
            double scale = (double) divisor.invoke(null, row);
            assertTrue(largest / scale >= 1.0d && largest / scale < 2.0d);
            assertEquals(0, new BigDecimal(smaller / scale).multiply(new BigDecimal(scale))
                    .compareTo(new BigDecimal(smaller)));
        }
    }

    @Test
    void toleratesOnlyAdjacentLargeReportedValuesAndReturnsTheExactRecomputation() throws Exception {
        for (double sign : new double[]{1.0d, -1.0d}) {
            AbstractLPModel m = model("x", "y");
            m.setObjective(Map.of("x", sign * 0.1d, "y", sign * 0.03d), OptimizationDirection.MAXIMIZE);
            double expected = new BigDecimal(sign * 0.1d).add(
                    new BigDecimal(sign * 0.03d).multiply(new BigDecimal(1e12d))).doubleValue();
            double reported = sign * 300000000001.0d * 0.1d;
            assertTrue(Math.abs(reported - expected) > TOL);
            assertEquals(expected, validate(m, reported, 1.0d, 1e12d).getObjectiveValue());
            rejected(validate(m, Math.nextAfter(reported, sign * Double.MAX_VALUE), 1.0d, 1e12d));
        }
    }
}
