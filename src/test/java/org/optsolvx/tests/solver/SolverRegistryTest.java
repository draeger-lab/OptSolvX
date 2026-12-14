package org.optsolvx.tests.solver;

import org.junit.jupiter.api.Test;
import org.optsolvx.backend.commonsmath.CommonsMathSolver;
import org.optsolvx.backend.gurobi.GurobiSolver;
import org.optsolvx.backend.ojalgo.OjAlgoSolver;
import org.optsolvx.backend.glop.GlopSolver;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.solver.LPSolverAdapter;
import org.optsolvx.solver.OptSolvXConfig;
import org.optsolvx.solver.SolverRegistry;

import java.util.ServiceLoader;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SolverRegistryTest {

    // Pin the external spellings independently of the production registry.
    private static final String COMMONS_MATH = "commons-math";
    private static final String OJALGO = "ojalgo";
    private static final String GLOP = "glop";
    private static final String GUROBI = "gurobi";

    @Test
    void exposesRegisteredNamesAndNormalizesAliases() {
        Set<String> names = SolverRegistry.names();
        assertTrue(names.containsAll(Set.of(COMMONS_MATH, OJALGO, GUROBI, GLOP, "cm", "commonsmath", "oj")));
        assertThrows(UnsupportedOperationException.class, () -> names.remove(GUROBI));
        assertInstanceOf(CommonsMathSolver.class, SolverRegistry.create(" CM "));
        assertInstanceOf(CommonsMathSolver.class, SolverRegistry.create("CommonsMath"));
        assertInstanceOf(OjAlgoSolver.class, SolverRegistry.create(" OJ "));
        assertTrue(SolverRegistry.has(" GuRoBi "));
    }

    @Test
    void serviceProvidersCanBeRegisteredUnderCustomNames() {
        LPSolverAdapter provider = ServiceLoader.load(LPSolverAdapter.class).stream()
                .filter(p -> p.type() == CommonsMathSolver.class).findFirst().orElseThrow().get();
        Set<String> names = SolverRegistry.names();
        SolverRegistry.register("test-provider", () -> provider);
        SolverRegistry.registerAlias("test-alias", "test-provider");
        assertTrue(names.contains("test-provider"));
        assertSame(provider, SolverRegistry.create(" TEST-ALIAS "));
    }

    @Test
    void rejectsInvalidSelectionsAndUnknownAliasTargets() {
        assertFalse(SolverRegistry.has(null));
        assertFalse(SolverRegistry.has("unknown-solver"));
        assertThrows(IllegalArgumentException.class, () -> SolverRegistry.create(null));
        assertThrows(IllegalArgumentException.class, () -> SolverRegistry.create("  "));
        assertThrows(IllegalArgumentException.class,
                () -> SolverRegistry.registerAlias("bad-alias", "unknown-solver"));
        assertThrows(IllegalArgumentException.class,
                () -> OptSolvXConfig.resolve(null, "unknown-solver"));
    }

    @Test
    void modelPrecedesGlobalAndUnknownGlobalUsesDefault() {
        String previous = OptSolvXConfig.getGlobalSolver();
        try {
            OptSolvXConfig.setGlobalSolver(GUROBI);
            AbstractLPModel model = new AbstractLPModel();
            model.setPreferredSolver(OJALGO);
            assertInstanceOf(OjAlgoSolver.class, OptSolvXConfig.resolve(model, null));
            OptSolvXConfig.setGlobalSolver("unknown-solver");
            assertInstanceOf(CommonsMathSolver.class, OptSolvXConfig.resolve(null, null));
        } finally {
            OptSolvXConfig.setGlobalSolver(previous);
        }
    }

    @Test
    void createsCommonsMathSolver() {
        assertInstanceOf(
                CommonsMathSolver.class,
                SolverRegistry.create(COMMONS_MATH)
        );
    }

    @Test
    void createsOjAlgoSolver() {
        assertInstanceOf(
                OjAlgoSolver.class,
                SolverRegistry.create(OJALGO)
        );
    }

    @Test
    void createsGurobiSolver() {
        assertInstanceOf(
                GurobiSolver.class,
                SolverRegistry.create(GUROBI)
        );
    }

    @Test
    void resolvesPreferredGurobiSolver() {
        AbstractLPModel model = new AbstractLPModel();
        model.setPreferredSolver(GUROBI);

        assertInstanceOf(
                GurobiSolver.class,
                OptSolvXConfig.resolve(model, null)
        );
    }

    @Test
    void explicitOverrideHasPriority() {
        AbstractLPModel model = new AbstractLPModel();
        model.setPreferredSolver(OJALGO);

        assertInstanceOf(
                GurobiSolver.class,
                OptSolvXConfig.resolve(model, GUROBI)
        );
    }

    @Test
    void resolvesGlobalGurobiSolver() {
        String previous = OptSolvXConfig.getGlobalSolver();

        try {
            OptSolvXConfig.setGlobalSolver(GUROBI);

            assertInstanceOf(
                    GurobiSolver.class,
                    OptSolvXConfig.resolve(null, null)
            );
        } finally {
            OptSolvXConfig.setGlobalSolver(previous);
        }
    }

    @Test
    void rejectsUnknownSolver() {
        assertThrows(
                IllegalArgumentException.class,
                () -> SolverRegistry.create("unknown-solver")
        );
    }

    @Test
    void resolvesNormalizedGlopNameWithoutChangingTheDefault() {
        assertTrue(SolverRegistry.has(" GLoP "));
        assertInstanceOf(GlopSolver.class, SolverRegistry.create(" GLoP "));
        assertFalse(SolverRegistry.has("glop-unknown"));
        assertThrows(IllegalArgumentException.class, () -> SolverRegistry.create("glop-unknown"));
        assertInstanceOf(CommonsMathSolver.class, SolverRegistry.create("cm"));
    }

    @Test
    void createsGlopSolver() {
        assertInstanceOf(
                GlopSolver.class,
                SolverRegistry.create(GLOP)
        );
    }

    @Test
    void resolvesPreferredGlopSolver() {
        AbstractLPModel model = new AbstractLPModel();
        model.setPreferredSolver(GLOP);

        assertInstanceOf(
                GlopSolver.class,
                OptSolvXConfig.resolve(model, null)
        );
    }

    @Test
    void explicitGlopOverrideHasPriority() {
        AbstractLPModel model = new AbstractLPModel();
        model.setPreferredSolver(OJALGO);

        assertInstanceOf(
                GlopSolver.class,
                OptSolvXConfig.resolve(model, GLOP)
        );
    }

    @Test
    void resolvesGlobalGlopSolver() {
        String previous = OptSolvXConfig.getGlobalSolver();

        try {
            OptSolvXConfig.setGlobalSolver(GLOP);

            assertInstanceOf(
                    GlopSolver.class,
                    OptSolvXConfig.resolve(null, null)
            );
        } finally {
            OptSolvXConfig.setGlobalSolver(previous);
        }
    }
}
