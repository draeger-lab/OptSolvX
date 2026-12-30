# OptSolvX

[![License (MIT)](https://img.shields.io/badge/license-MIT-blue.svg?style=plastic)](http://opensource.org/licenses/MIT)
![Code Size](https://img.shields.io/github/languages/code-size/draeger-lab/OptSolvX.svg?style=plastic)
![Downloads of all releases](https://img.shields.io/github/downloads/draeger-lab/OptSolvX/total.svg?style=plastic)

OptSolvX is a flexible Java library for solving linear programming (LP) problems with multiple interchangeable solver
backends.  
It provides a clean, test-driven API for building, comparing and extending LP solvers.  
OptSolvX is intended for applications in mathematics, research, and systems biology.


► Features
----------------------------

- Solver-agnostic LP core: `AbstractLPModel`, `Variable`, `Constraint`, `OptimizationDirection`, `LPSolution`
- Unified solver adapter interface: `LPSolverAdapter`
- Pluggable backends: `CommonsMathSolver`, `OjAlgoSolver`, `GurobiSolver`, `GlopSolver` (GLPK, CBC, SCIP, CPLEX planned)
- Test-driven development with JUnit 5
- Clean logging & validation (build checks, bounds, relations)
- Easy to extend with custom backends; demo included

► Status
----------------------------

- LP modeling & solving: maximize/minimize, EQ/LEQ/GEQ constraints, variable bounds, build() workflow
- Backends: Commons Math, ojAlgo, Gurobi and Google GLOP adapters available (`CommonsMathSolver`, `OjAlgoSolver`, `GurobiSolver`, `GlopSolver`)
- Gurobi is an optional backend requiring a valid Gurobi license
- Google GLOP is an optional open-source backend provided by OR-Tools
- Builds: Java 22 by default; optional Java 8 bytecode via compat8 profile (classifier jdk8)

► Installation
----------------------------

Requirements: Maven ≥ 3.9, Java 22 or newer (for building).

Optional: build an additional Java 8 bytecode artifact via profile compat8.

```bash
git clone https://github.com/draeger-lab/OptSolvX.git
cd OptSolvX
```

Default (Java 22) - installs to local Maven repo

```bash
mvn clean install
```

Optional: Java 8 bytecode JAR (classifier jdk8)

```bash
mvn -P compat8 -DskipTests clean package
```

Artifacts

- target/optsolvx-<version>.jar - Java 22 (default)
- target/optsolvx-<version>-jdk8.jar - Java 8 bytecode (compatibility)

► Java Version
----------------------------

OptSolvX requires **Java 22 or newer** to build the library.  
The build enforces this via the Maven Enforcer plugin.

If a different JDK is active, the build will fail early with a clear message.  
Optional: use the `compat8` profile to produce a Java 8 bytecode JAR for downstream projects.

► Solver selection
----------------------------

Use `SolverRegistry.names()` to list registered names and aliases at runtime.
The built-in names are `commons-math` (default, aliases `commonsmath` and `cm`),
`ojalgo` (alias `oj`), `gurobi` and `glop`. Registration alone does not check dependencies
or licenses. `SolverRegistry.create(String)` accepts case-insensitive names and
ignores surrounding whitespace. Applications can register additional factories
via `register`, including providers discovered with `ServiceLoader`.

► Gurobi Backend (Optional)
----------------------------

OptSolvX supports Gurobi as an optional LP solver backend alongside
Commons Math, ojAlgo and Google GLOP.

The integration uses Gurobi Optimizer 13.0.3 through the official
Java Maven dependency.

**Requirements:**

- A valid Gurobi license (academic or commercial, as applicable)
- A supported operating system and architecture
- The Gurobi Java dependency on the runtime classpath

Gurobi is initialized only when explicitly selected and used to solve
an LP. Commons Math remains the default backend.

Run the demo with Gurobi:

```bash
mvn compile exec:java -Dexec.args=gurobi
```

Select Gurobi programmatically:

```java
LPSolverAdapter solver = OptSolvXConfig.resolve(model, "gurobi");
LPSolution solution = solver.solve(model);
```

Downstream Maven projects using OptSolvX must explicitly declare
the Gurobi dependency if they want to use this backend:

```xml
<dependency>
    <groupId>com.gurobi</groupId>
    <artifactId>gurobi</artifactId>
    <version>13.0.3</version>
</dependency>
```

**Numerical handling:**

- Power-of-two scaling of uniformly small objectives and constraint rows
- Zero-flux derivation for sign-definite homogeneous equalities
- Absolute feasibility tolerance of `1e-6` in original LP units, with exact
  products and sums of the stored binary values
- Independent objective recomputation with one final rounding to `double`.
  Only the internal comparison with Gurobi also accepts an adjacent finite
  `double` when its spacing exceeds `1e-6`. The recomputed value is returned.
- Explicit rejection of constraint coefficients below Gurobi's supported
  threshold when they cannot be safely transformed by the adapter

Missing dependencies, licensing errors and unsupported coefficient
ranges are reported explicitly. No automatic fallback to another
solver is performed.

Further information about Gurobi and academic licensing:
https://www.gurobi.com/


► Google GLOP Backend (Optional)
----------------------------

OptSolvX supports Google GLOP through the official OR-Tools
Java Maven dependency (version 9.14.6206).

**Requirements:**

- A supported operating system and architecture
- OR-Tools and its native runtime dependencies on the classpath
- No commercial solver license required

GLOP loads its native libraries on first use.
Commons Math remains the default backend.

Run the demo with GLOP:

```bash
mvn compile exec:java -Dexec.args=glop
```

Select GLOP programmatically:

```java
LPSolverAdapter solver = OptSolvXConfig.resolve(model, "glop");
LPSolution solution = solver.solve(model);
```

Downstream Maven projects must explicitly declare the
OR-Tools dependency to use this backend:

```xml
<dependency>
    <groupId>com.google.ortools</groupId>
    <artifactId>ortools-java</artifactId>
    <version>9.14.6206</version>
</dependency>
```

**Numerical handling:**

- Power-of-two scaling for uniformly small objectives and constraint rows
- Zero-value derivation for sign-definite homogeneous equalities
- Exact products and residuals of the stored binary inputs, with an inclusive
  absolute feasibility tolerance of `1e-6` in original LP units
- Independent objective recomputation with one final rounding. Only the
  internal comparison with GLOP also accepts an adjacent finite double.
  The returned objective is always the independently recomputed value.
- Adaptive retry without presolve after an ABNORMAL solver status

The retry uses a fresh GLOP solver instance and preserves the
original LP model and validation tolerances. Only optimal,
validated solutions are accepted. No automatic fallback to
another solver is performed.

**Runtime considerations:**

The first invocation may incur a noticeable native library
loading overhead, particularly on macOS. Subsequent solves
within the same JVM reuse the loaded native libraries.

Further information:
https://developers.google.com/optimization/


► Testing
----------------------------

All mathematical LP tests are found in `src/test/java/org/optsolvx/tests/lp`.

Biological and advanced tests (e.g., with SBML) will be added in the future under `src/test/java/org/optsolvx/bio`.

Run the standard test suite without requiring a Gurobi license:

```bash
mvn test
```

Gurobi and GLOP optimization tests are disabled by default.

Run the Gurobi-specific tests with a valid license:

```bash
mvn test -Doptsolvx.test.gurobi=true -Dtest=GurobiSolverTest
```

Run the GLOP-specific tests:

```bash
mvn test -Doptsolvx.test.glop=true -Dtest=GlopSolverTest
```

Run the complete test suite, including Gurobi and GLOP:

```bash
mvn clean verify -Doptsolvx.test.gurobi=true -Doptsolvx.test.glop=true
```

► Quick Demo
----------------------------

Run the built-in demo (max x + y with two constraints) using the OptSolvX backend-selection mechanism.

**From IDE:** run `org.optsolvx.backend.demo.SolverDemo`.

**From Maven (CLI):**

```bash
mvn -q exec:java
# If needed:
# mvn -q -DskipTests exec:java -Dexec.mainClass=org.optsolvx.backend.demo.SolverDemo
```

By default, the solver is chosen via `OptSolvXConfig` using:

- CLI override (first argument)
- Per-model preference (`model.setPreferredSolver(...)`)
- Java system property (`optsolvx.solver`)
- Environment variable (`OPTSOLVX_SOLVER`)
- User config (`~/.optsolvx/config.properties`)
- Built-in default (`commons-math`)

You can explicitly select a backend like this:

```bash
mvn -q exec:java -Dexec.args="ojalgo"
```

Expected Output for the demo problem:

```text
Variable values: {x=3.0, y=0.5}
Objective: 3.5
Feasible:  true
```

***Optional debug:*** enable verbose model logging in the demo:

```java
model.setDebug(true); // call before model.build()
```

► Contribution
----------------------------

Contributions and feedback are welcome! Please open issues or pull requests on this Repository.

### Optional GLOP retry regression test

The adaptive GLOP implementation can be tested against an
externally supplied LP fixture derived from the BiGG Models
v1.6 iAF987 metabolic model.

The regression test verifies that GLOP recovers from an
`ABNORMAL` result by retrying without presolve and returns
the expected objective value within an absolute tolerance
of `1e-6`.

```bash
mvn -Doptsolvx.test.glop=true \
    -Doptsolvx.test.glop.retry.fixture=/path/to/iAF987.lpbin \
    -Dtest=GlopRetryRegressionTest test
```

The fixture contains only the translated LP variables,
bounds, constraints, objective coefficients, and optimization
direction in the `OPTSOLVX-LP-1` binary format.

The fixture is not distributed with OptSolvX. The test is
disabled unless explicitly enabled with a fixture path,
since numerical solver behaviour may depend on the platform.
