package org.optsolvx.backend.ojalgo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation.Result;
import org.ojalgo.optimisation.Optimisation.State;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.solver.LPSolution;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class OjAlgoResultTest {

    private static AbstractLPModel model() {
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, 10.0d);
        model.addVariable("y", 0.0d, 10.0d);
        model.addConstraint("balance", Map.of("x", 1.0d, "y", 1.0d),
                Constraint.Relation.EQ, 4.0d);
        model.setObjective(Map.of("x", 1.0d), OptimizationDirection.MAXIMIZE);
        model.build();
        return model;
    }

    private static LPSolution solveOnce(Function<ExpressionsBasedModel, Result> optimise) {
        AtomicInteger calls = new AtomicInteger();
        OjAlgoSolver solver = new OjAlgoSolver(ebm -> {
            assertEquals(1, calls.incrementAndGet(), "Unexpected retry");
            return optimise.apply(ebm);
        });
        LPSolution solution = solver.solve(model());
        assertEquals(1, calls.get());
        return solution;
    }

    private static void assertRejected(LPSolution solution) {
        assertFalse(solution.isFeasible());
        assertTrue(Double.isNaN(solution.getObjectiveValue()));
        assertEquals(Map.of("x", 0.0d, "y", 0.0d), solution.getVariableValues());
    }

    @Test
    void solvesOnceWithTheDefaultSolver() {
        LPSolution solution = solveOnce(ExpressionsBasedModel::minimise);
        assertTrue(solution.isFeasible());
        assertEquals(4.0d, solution.getObjectiveValue(), 1e-6d);
    }

    @ParameterizedTest
    @EnumSource(value = State.class, names = {"FEASIBLE", "INFEASIBLE", "UNBOUNDED", "FAILED"})
    void rejectsNonOptimalStatesEvenWithAValidVector(State state) {
        assertRejected(solveOnce(m -> Result.of(state, 4.0d, 0.0d)));
    }

    @Test
    void rejectsInvalidOptimalVectorsWithoutRetrying() {
        assertRejected(solveOnce(m -> Result.of(State.OPTIMAL, 9.0d, 9.0d)));
        assertRejected(solveOnce(m -> Result.of(State.OPTIMAL, -1.0d, 5.0d)));
        assertRejected(solveOnce(m -> Result.of(State.OPTIMAL, 4.0d)));
        assertRejected(solveOnce(m -> Result.of(State.OPTIMAL, 4.0d, 0.0d, 0.0d)));
        assertRejected(solveOnce(m -> Result.of(State.OPTIMAL, Double.NaN, 0.0d)));
        assertRejected(solveOnce(m -> Result.of(State.OPTIMAL, Double.POSITIVE_INFINITY, 0.0d)));
        assertRejected(solveOnce(m -> Result.of(State.OPTIMAL, 4.0d, Double.NEGATIVE_INFINITY)));
    }

    @Test
    void handlesMissingResultsAndSolverExceptionsWithoutRetrying() {
        assertRejected(solveOnce(m -> null));
        assertRejected(solveOnce(m -> {
            throw new IllegalStateException("Simulated solver failure");
        }));
    }
}
