// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The stable deduplicator keeps first occurrences in input order and reports duplicate
 *          keys
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          StableDeduplicatorTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.StableDeduplicatorTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class StableDeduplicatorTest {
    @Test
    void preservesFirstOccurrenceAndInputOrder() {
        record Row(String id, String value) {}

        List<Row> result = StableDeduplicator.distinctBy(
                List.of(
                        new Row("b", "first-b"),
                        new Row("a", "first-a"),
                        new Row("b", "second-b"),
                        new Row("c", "first-c"),
                        new Row("a", "second-a")),
                Row::id);

        assertEquals(
                List.of(
                        new Row("b", "first-b"),
                        new Row("a", "first-a"),
                        new Row("c", "first-c")),
                result);
    }

    @Test
    void reportsDuplicateKeysInFirstDuplicateOrder() {
        assertEquals(
                List.of("b", "a"),
                StableDeduplicator.duplicateKeys(
                        List.of("b1", "a1", "b2", "c1", "a2", "b3"),
                        value -> value.substring(0, 1)));
    }
}
