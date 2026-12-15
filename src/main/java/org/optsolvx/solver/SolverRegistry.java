package org.optsolvx.solver;

import org.optsolvx.backend.commonsmath.CommonsMathSolver;
import org.optsolvx.backend.ojalgo.OjAlgoSolver;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public final class SolverRegistry {
    private static final Map<String, Supplier<LPSolverAdapter>> SUPPLIERS = new ConcurrentHashMap<>();

    static final String DEFAULT_NAME = "commons-math";


    static {
        registerBuiltIn(DEFAULT_NAME, CommonsMathSolver::new, "commonsmath", "cm");
        registerBuiltIn("ojalgo", OjAlgoSolver::new, "oj");
        registerBuiltIn("gurobi", SolverRegistry::createGurobi);
        registerBuiltIn("glop", SolverRegistry::createGlop);
    }

    private static void registerBuiltIn(String name, Supplier<LPSolverAdapter> factory,
                                        String... aliases) {
        register(name, factory);
        for (String alias : aliases) {
            registerAlias(alias, name);
        }
    }

    // Load the optional Gurobi backend only when selected.
    private static LPSolverAdapter createGurobi() {
        try {
            Class.forName(
                    "com.gurobi.gurobi.GRBModel",
                    false,
                    SolverRegistry.class.getClassLoader()
            );

            return Class.forName(
                            "org.optsolvx.backend.gurobi.GurobiSolver"
                    ).asSubclass(LPSolverAdapter.class)
                    .getDeclaredConstructor()
                    .newInstance();

        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException(
                    "Gurobi requires com.gurobi:gurobi on the runtime classpath.",
                    ex
            );
        } catch (ReflectiveOperationException | LinkageError ex) {
            throw new IllegalStateException(
                    "Cannot load the Gurobi backend. Check the runtime dependencies.",
                    ex
            );
        }
    }

    // Load the optional GLOP backend only when selected.
    private static LPSolverAdapter createGlop() {

        try {
            Class.forName(
                    "com.google.ortools.linearsolver.MPSolver",
                    false,
                    SolverRegistry.class.getClassLoader()
            );

            return Class.forName(
                            "org.optsolvx.backend.glop.GlopSolver"
                    ).asSubclass(LPSolverAdapter.class)
                    .getDeclaredConstructor()
                    .newInstance();

        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException(
                    "GLOP requires com.google.ortools:ortools-java "
                            + "on the runtime classpath.",
                    ex
            );

        } catch (ReflectiveOperationException | LinkageError ex) {
            throw new IllegalStateException(
                    "Cannot load the GLOP backend. "
                            + "Check the runtime dependencies.",
                    ex
            );
        }
    }

    private static String norm(String s) {
        return s == null ? null : s.trim().toLowerCase(Locale.ROOT);
    }

    public static void register(String name, Supplier<LPSolverAdapter> supplier) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(supplier, "supplier");
        SUPPLIERS.put(norm(name), supplier);
    }

    /**
     * Optional helper to map an alias to an existing canonical name.
     */
    public static void registerAlias(String alias, String canonical) {
        Objects.requireNonNull(alias, "alias");
        Objects.requireNonNull(canonical, "canonical");
        Supplier<LPSolverAdapter> s = SUPPLIERS.get(norm(canonical));
        if (s == null) throw new IllegalArgumentException("Unknown canonical solver: " + canonical);
        SUPPLIERS.put(norm(alias), s);
    }

    public static boolean has(String name) {
        String n = norm(name);
        return n != null && SUPPLIERS.containsKey(n);
    }

    public static LPSolverAdapter create(String name) {
        String n = norm(name);
        if (n == null || n.isEmpty()) {
            throw new IllegalArgumentException("Solver name must not be null/empty. Known: " + SUPPLIERS.keySet());
        }
        Supplier<LPSolverAdapter> s = SUPPLIERS.get(n);
        if (s == null) {
            throw new IllegalArgumentException("Unknown solver: " + name + " (known: " + SUPPLIERS.keySet() + ")");
        }
        return s.get();
    }

    /**
     * Returns a read-only live view of registered names, including aliases.
     * Registration does not guarantee that optional dependencies are installed.
     */
    public static Set<String> names() {
        return Collections.unmodifiableSet(SUPPLIERS.keySet());
    }

    private SolverRegistry() {
    }
}
