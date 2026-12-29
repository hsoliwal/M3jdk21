/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Filtered navigable views keep comparator exceptions, bounds and nullable values
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          FilteredNavigableComparatorContract.java FilteredNavigableComparatorTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.FilteredNavigableComparatorTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

final class FilteredNavigableComparatorTest {
    @Test void comparatorExceptionsRemainObservable() {
        FilteredNavigableComparatorContract.exceptionPreservation();
    }
    @Test void boundedQueriesAndNullableValuesRemainSupported() {
        FilteredNavigableComparatorContract.boundedAndNullableParity();
    }
}
