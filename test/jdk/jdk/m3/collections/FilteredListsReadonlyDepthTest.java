// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Nested read-only filtered lists never recurse or leak write access
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/FilteredListsReadonlyDepthProof.java
 *          FilteredListsReadonlyDepthTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.FilteredListsReadonlyDepthTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.FilteredListsReadonlyDepthProof;

/** Actual module JUnit harness of the isolated repeated-readonly contract oracle. */
final class FilteredListsReadonlyDepthTest {
    @Test void nestedReadOnlyNeverRecursesOrLeaksWriteAccess() {
        FilteredListsReadonlyDepthProof.main(new String[0]);
    }
}
