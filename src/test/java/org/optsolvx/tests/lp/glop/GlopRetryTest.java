package org.optsolvx.tests.lp.glop;

import com.google.ortools.Loader;
import com.google.ortools.linearsolver.MPSolver;
import com.google.ortools.linearsolver.MPSolver.ResultStatus;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.optsolvx.backend.glop.GlopSolver;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.solver.LPSolution;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "optsolvx.test.glop", matches = "true")
class GlopRetryTest {

    @BeforeAll
    static void loadBeforeReadingNativeStatusCodes() {
        Loader.loadNativeLibraries();
    }

    // Exercise real GLOP instances, controlling only the requested failure statuses.
    private static LPSolution run(ResultStatus... statuses) throws Exception {
        List<String> events = new ArrayList<>();
        int[] attempts = {0};
        Supplier<MPSolver> factory = () -> {
            int index = attempts[0]++;
            assertTrue(index < statuses.length, "Unexpected extra attempt");
            events.add("create");
            return new MPSolver("retry-test", MPSolver.OptimizationProblemType.GLOP_LINEAR_PROGRAMMING) {
                @Override
                public boolean setSolverSpecificParametersAsString(String parameters) {
                    events.add(parameters);
                    return super.setSolverSpecificParametersAsString(parameters);
                }

                @Override
                public ResultStatus solve() {
                    events.add("solve");
                    assertEquals(OptimizationProblemType.GLOP_LINEAR_PROGRAMMING, problemType());
                    assertEquals(1, numVariables());
                    return statuses[index] == ResultStatus.OPTIMAL ? super.solve() : statuses[index];
                }

                @Override
                public synchronized void delete() {
                    events.add("delete");
                    super.delete();
                }
            };
        };

        var constructor = GlopSolver.class.getDeclaredConstructor(Supplier.class);
        constructor.setAccessible(true);
        AbstractLPModel model = new AbstractLPModel();
        model.addVariable("x", 0.0d, 3.0d);
        model.setObjective(Map.of("x", 2.0d), OptimizationDirection.MAXIMIZE);
        model.build();
        LPSolution result = constructor.newInstance(factory).solve(model);
        assertEquals(statuses.length, attempts[0]);
        List<String> expected = new ArrayList<>(List.of("create", "solve", "delete"));
        if (statuses.length == 2) {
            expected.addAll(List.of("create", "use_preprocessing: false", "solve", "delete"));
        }
        assertEquals(expected, events);
        return result;
    }

    private static void assertOptimal(LPSolution result) {
        assertTrue(result.isFeasible());
        assertEquals(3.0d, result.getVariableValues().get("x"), 1e-6d);
        assertEquals(6.0d, result.getObjectiveValue(), 1e-6d);
    }

    private static void assertFailed(LPSolution result) {
        assertFalse(result.isFeasible());
        assertTrue(Double.isNaN(result.getObjectiveValue()));
        assertEquals(Map.of("x", 0.0d), result.getVariableValues());
    }

    @Test
    void firstSuccessNeedsNoRetry() throws Exception {
        assertOptimal(run(ResultStatus.OPTIMAL));
    }

    @Test
    void recoversOnAFreshSolverWithoutPreprocessing() throws Exception {
        assertOptimal(run(ResultStatus.ABNORMAL, ResultStatus.OPTIMAL));
    }

    @ParameterizedTest
    @EnumSource(value = ResultStatus.class, names = {"ABNORMAL", "INFEASIBLE", "UNBOUNDED"})
    void stopsAfterFailedRetry(ResultStatus status) throws Exception {
        assertFailed(run(ResultStatus.ABNORMAL, status));
    }

    @ParameterizedTest
    @EnumSource(value = ResultStatus.class, names = {"ABNORMAL", "OPTIMAL"}, mode = EnumSource.Mode.EXCLUDE)
    void otherStatusesNeverTriggerARetry(ResultStatus status) throws Exception {
        assertFailed(run(status));
    }
}
