// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Byte-exact regression against stored CPython 3.15.2 oracle outputs ({@code harness/oracle_patterns.py}
 * over the owner's unmodified compilers): each {@code parity/<id>.json} job must produce exactly
 * {@code parity/<id>.out}.
 */
class OracleFixtureTest {
    static Stream<String> jobs() {
        return Stream.of("fx-base", "fx-leafswap", "ok-t-empty", "ok-t-pid-4", "ok-t-astral", "err-t-extra",
                "err-t-surrogate-1", "err-t-fold-binding-str", "err-t-config-3", "err-t-op-3",
                "real-t-ceilpow2-recurrence", "real-t-spp-X-PackedMinMaxHeap", "gen-t-000", "ok-s-tiebreak",
                "ok-s-repeat-module", "err-s-inf-spec", "real-s-tools-skeleton", "gen-s-000");
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream in = OracleFixtureTest.class.getResourceAsStream("parity/" + name)) {
            if (in == null) {
                throw new IOException("missing resource " + name);
            }
            return in.readAllBytes();
        }
    }

    @ParameterizedTest
    @MethodSource("jobs")
    void matchesOracleBytes(String id) throws IOException {
        Object job = PyJsonLoads.loads(new String(resource(id + ".json"), StandardCharsets.UTF_8));
        assertArrayEquals(resource(id + ".out"), PyValue.utf8SurrogatePass(JobRunner.run(job)), id);
    }
}
