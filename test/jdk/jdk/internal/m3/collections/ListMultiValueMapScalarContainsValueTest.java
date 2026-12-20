/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Scalar value membership of the multi-value map keeps callbacks and backed views
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open jdk.management java.management
 * @compile --patch-module jdk.m3.collections=${test.src}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED,jdk.management,java.management
 *          ListMultiValueMapScalarContainsValueContract.java
 *          ListMultiValueMapScalarContainsValueTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED,jdk.management,java.management
 *          jdk.internal.m3.collections.ListMultiValueMapScalarContainsValueTest
 */

package jdk.internal.m3.collections;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** Runs the real scalar-view contract when the actual arrays JNI library is configured. */
@EnabledIfSystemProperty(named = "m3.arrays.native.path", matches = ".+")
final class ListMultiValueMapScalarContainsValueTest {
    @Test
    void scalarMembershipPreservesCallbacksAndBackedViews() {
        ListMultiValueMapScalarContainsValueContract.main(new String[0]);
    }
}
