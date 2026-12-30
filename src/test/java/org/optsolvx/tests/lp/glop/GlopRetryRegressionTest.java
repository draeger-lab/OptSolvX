package org.optsolvx.tests.lp.glop;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.optsolvx.backend.glop.GlopSolver;
import org.optsolvx.model.AbstractLPModel;
import org.optsolvx.model.Constraint;
import org.optsolvx.model.OptimizationDirection;
import org.optsolvx.solver.LPSolution;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(
        named = "optsolvx.test.glop",
        matches = "true")
class GlopRetryRegressionTest {

    private static final double TOLERANCE = 1e-6d;

    private static final double EXPECTED_OBJECTIVE =
            0.04732237606d;

    private static final String EXPECTED_SHA256 =
            "debda3fd41d43b711f7a86d09681e4928716171b4d24b6aaef5ed586ff1564a7";

    private static final String RETRY_MESSAGE =
            "GLOP: retrying without presolve after ABNORMAL";

    @Test
    @EnabledIfSystemProperty(
            named = "optsolvx.test.glop.retry.fixture",
            matches = ".+")
    void recoversFromAbnormalResultWithoutPresolve() throws Exception {

        Path fixture = Path.of(
                System.getProperty(
                        "optsolvx.test.glop.retry.fixture"));

        assertTrue(Files.isRegularFile(fixture));

        String checksum = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256")
                        .digest(Files.readAllBytes(fixture)));

        assertEquals(EXPECTED_SHA256, checksum);

        AbstractLPModel model = readModel(fixture);

        assertEquals(1285, model.getVariables().size());
        assertEquals(1109, model.getConstraints().size());
        assertTrue(model.isBuilt());

        AtomicInteger retries = new AtomicInteger();

        Logger logger = Logger.getLogger(
                GlopSolver.class.getName());

        Level previousLevel = logger.getLevel();

        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (RETRY_MESSAGE.equals(record.getMessage())) {
                    retries.incrementAndGet();
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };

        handler.setLevel(Level.ALL);

        LPSolution solution;

        try {
            logger.setLevel(Level.FINE);
            logger.addHandler(handler);

            solution = new GlopSolver().solve(model);

        } finally {
            logger.removeHandler(handler);
            logger.setLevel(previousLevel);
            handler.close();
        }

        assertTrue(solution.isFeasible());

        assertEquals(
                EXPECTED_OBJECTIVE,
                solution.getObjectiveValue(),
                TOLERANCE);

        assertEquals(
                1,
                retries.get(),
                "Expected exactly one retry without presolve");
    }

    private static AbstractLPModel readModel(Path path)
            throws IOException {

        AbstractLPModel model = new AbstractLPModel();

        try (DataInputStream in = new DataInputStream(
                Files.newInputStream(path))) {

            assertEquals("OPTSOLVX-LP-1", in.readUTF());

            int variables = in.readInt();

            for (int i = 0; i < variables; i++) {
                String name = in.readUTF();
                double lower = in.readDouble();
                double upper = in.readDouble();

                model.addVariable(name, lower, upper);
            }

            int constraints = in.readInt();

            for (int i = 0; i < constraints; i++) {
                String name = in.readUTF();

                Constraint.Relation relation =
                        Constraint.Relation.valueOf(in.readUTF());

                double rhs = in.readDouble();

                model.addConstraint(
                        name,
                        readCoefficients(in),
                        relation,
                        rhs);
            }

            OptimizationDirection direction =
                    OptimizationDirection.valueOf(in.readUTF());

            model.setObjective(
                    readCoefficients(in),
                    direction);

            assertEquals(-1, in.read(), "Unexpected trailing data");
        }

        model.build();

        return model;
    }

    private static Map<String, Double> readCoefficients(
            DataInputStream in) throws IOException {

        int count = in.readInt();

        Map<String, Double> coefficients = new LinkedHashMap<>();

        for (int i = 0; i < count; i++) {
            String name = in.readUTF();
            double value = in.readDouble();

            assertNull(coefficients.put(name, value));
        }

        return coefficients;
    }
}
