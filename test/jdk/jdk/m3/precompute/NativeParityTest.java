// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The optional native library gives the text signals of the Java code
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.precompute:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          NativeParityTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.precompute.NativeParityTest
 */

package jdk.m3.precompute;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class NativeParityTest {
    @Test
    void nativeLexicalAndSimilarityBatchesMatchCanonicalJava() {
        String path = System.getProperty("m3.precompute.native.path");
        String pathFile = System.getProperty("m3.precompute.native.pathFile");
        Assumptions.assumeTrue(
                (path != null && !path.isBlank()) || (pathFile != null && !pathFile.isBlank()),
                "native M3 precompute path not configured");

        List<String> values =
                List.of(
                        "",
                        "plain text",
                        "while (x != 0) { x &= x - 1; }",
                        "^[a-z]+\\d{2}$",
                        "x -> x + 1",
                        "Type::method",
                        "unicode\u1680\u2003\u2028\u3000space",
                        "x".repeat(1023) + "->tail",
                        "x".repeat(1023) + "::tail");

        Packed packed = pack(values);
        var nativeLexical = CodeTextSignalBatchNative.loadRequired();
        long[] javaPacked =
                CodeTextSignalBatchJava.INSTANCE.analyze(
                        packed.units(),
                        packed.offsets(),
                        packed.lengths(),
                        CodeTextSignalBatch.Limits.DEFAULT,
                        null);
        long[] nativePacked =
                nativeLexical.analyze(
                        packed.units(),
                        packed.offsets(),
                        packed.lengths(),
                        CodeTextSignalBatch.Limits.DEFAULT,
                        null);
        assertArrayEquals(javaPacked, nativePacked);

        int[] lengths = new int[values.size()];
        long[] hashes = new long[values.size()];
        TextSignals query = TextSignals.compile(values.get(2));
        for (int index = 0; index < values.size(); index++) {
            TextSignals signals = TextSignals.compile(values.get(index));
            lengths[index] = signals.metrics().utf16Length();
            hashes[index] = signals.simHash64();
        }
        int[] javaScores =
                SimilarityBatchJava.INSTANCE.scores(
                        query.metrics().utf16Length(),
                        query.simHash64(),
                        lengths,
                        hashes,
                        SimilarityBatch.Limits.DEFAULT,
                        null);
        int[] nativeScores =
                SimilarityBatchNative.loadRequired().scores(
                        query.metrics().utf16Length(),
                        query.simHash64(),
                        lengths,
                        hashes,
                        SimilarityBatch.Limits.DEFAULT,
                        null);
        assertArrayEquals(javaScores, nativeScores);
    }

    private static Packed pack(List<String> values) {
        ArrayList<Character> all = new ArrayList<>();
        int[] offsets = new int[values.size()];
        int[] lengths = new int[values.size()];
        for (int row = 0; row < values.size(); row++) {
            String value = values.get(row);
            offsets[row] = all.size();
            lengths[row] = value.length();
            for (int index = 0; index < value.length(); index++) all.add(value.charAt(index));
        }
        char[] units = new char[all.size()];
        for (int index = 0; index < units.length; index++) units[index] = all.get(index);
        return new Packed(units, offsets, lengths);
    }

    private record Packed(char[] units, int[] offsets, int[] lengths) {}
}
