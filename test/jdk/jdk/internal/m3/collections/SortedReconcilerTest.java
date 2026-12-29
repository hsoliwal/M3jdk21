// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The sorted reconciler classifies rows in merge order and refuses unsorted or duplicate
 *          keys
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SortedReconcilerTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.SortedReconcilerTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class SortedReconcilerTest {
    @Test
    void classifiesMatchedMismatchedAndOneSidedRowsInLinearMergeOrder() {
        var result = SortedReconciler.reconcile(
                List.of(
                        new SortedReconciler.Item<>(1, "A"),
                        new SortedReconciler.Item<>(2, "B"),
                        new SortedReconciler.Item<>(4, "D-left")),
                List.of(
                        new SortedReconciler.Item<>(1, "A"),
                        new SortedReconciler.Item<>(3, "C"),
                        new SortedReconciler.Item<>(4, "D-right")),
                Comparator.naturalOrder(),
                Objects::equals);

        assertEquals(List.of(2), result.onlyLeft().stream().map(SortedReconciler.Item::key).toList());
        assertEquals(List.of(3), result.onlyRight().stream().map(SortedReconciler.Item::key).toList());
        assertEquals(List.of(1), result.matched().stream().map(SortedReconciler.Item::key).toList());
        assertEquals(List.of(4), result.mismatched().stream().map(SortedReconciler.Difference::key).toList());
        assertFalse(result.equivalent());
    }

    @Test
    void rejectsUnsortedOrDuplicateKeysInsteadOfProducingAmbiguousReceipt() {
        assertThrows(
                IllegalArgumentException.class,
                () -> SortedReconciler.reconcile(
                        List.of(
                                new SortedReconciler.Item<>(2, "B"),
                                new SortedReconciler.Item<>(1, "A")),
                        List.of(),
                        Comparator.<Integer>naturalOrder(),
                        Objects::equals));

        assertThrows(
                IllegalArgumentException.class,
                () -> SortedReconciler.reconcile(
                        List.of(
                                new SortedReconciler.Item<>(1, "A"),
                                new SortedReconciler.Item<>(1, "B")),
                        List.of(),
                        Comparator.<Integer>naturalOrder(),
                        Objects::equals));
    }
}
