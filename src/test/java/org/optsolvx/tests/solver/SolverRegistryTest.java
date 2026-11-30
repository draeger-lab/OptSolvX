package org.optsolvx.tests.solver;

import org.junit.jupiter.api.Test;
import org.optsolvx.backend.commonsmath.CommonsMathSolver;
import org.optsolvx.backend.gurobi.GurobiSolver;
import org.optsolvx.backend.ojalgo.OjAlgoSolver;
import org.optsolvx.backend.glop.GlopSolver;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.solver.OptSolvXConfig;
import org.optsolvx.solver.SolverRegistry;

import static org.junit.jupiter.api.Assertions.*;

class SolverRegistryTest {

    @Test
    void createsCommonsMathSolver() {
        assertInstanceOf(
                CommonsMathSolver.class,
                SolverRegistry.create("commons-math")
        );
    }

    @Test
    void createsOjAlgoSolver() {
        assertInstanceOf(
                OjAlgoSolver.class,
                SolverRegistry.create("ojalgo")
        );
    }

    @Test
    void createsGurobiSolver() {
        assertInstanceOf(
                GurobiSolver.class,
                SolverRegistry.create("gurobi")
        );
    }

    @Test
    void resolvesPreferredGurobiSolver() {
        AbstractLPModel model = new AbstractLPModel();
        model.setPreferredSolver("gurobi");

        assertInstanceOf(
                GurobiSolver.class,
                OptSolvXConfig.resolve(model, null)
        );
    }

    @Test
    void explicitOverrideHasPriority() {
        AbstractLPModel model = new AbstractLPModel();
        model.setPreferredSolver("ojalgo");

        assertInstanceOf(
                GurobiSolver.class,
                OptSolvXConfig.resolve(model, "gurobi")
        );
    }

    @Test
    void resolvesGlobalGurobiSolver() {
        String previous = OptSolvXConfig.getGlobalSolver();

        try {
            OptSolvXConfig.setGlobalSolver("gurobi");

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
    void createsGlopSolver() {
        assertInstanceOf(
                GlopSolver.class,
                SolverRegistry.create("glop")
        );
    }

    @Test
    void resolvesPreferredGlopSolver() {
        AbstractLPModel model = new AbstractLPModel();
        model.setPreferredSolver("glop");

        assertInstanceOf(
                GlopSolver.class,
                OptSolvXConfig.resolve(model, null)
        );
    }

    @Test
    void explicitGlopOverrideHasPriority() {
        AbstractLPModel model = new AbstractLPModel();
        model.setPreferredSolver("ojalgo");

        assertInstanceOf(
                GlopSolver.class,
                OptSolvXConfig.resolve(model, "glop")
        );
    }

    @Test
    void resolvesGlobalGlopSolver() {
        String previous = OptSolvXConfig.getGlobalSolver();

        try {
            OptSolvXConfig.setGlobalSolver("glop");

            assertInstanceOf(
                    GlopSolver.class,
                    OptSolvXConfig.resolve(null, null)
            );
        } finally {
            OptSolvXConfig.setGlobalSolver(previous);
        }
    }
}
