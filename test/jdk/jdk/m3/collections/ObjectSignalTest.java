/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Object first-pass signals agree with the donor oracle and a per-row model
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/ObjectSignalReferenceModel.java
 *          ../../internal/m3/collections/ObjectSignalSelfTest.java ObjectSignalTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ObjectSignalTest
 */

package jdk.m3.collections;
import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.ObjectSignalReferenceModel;
import jdk.internal.m3.collections.ObjectSignalSelfTest;
/** Owning-module JUnit test of the relocated object first-pass signal family (recipe object-signal-20261107). */
final class ObjectSignalTest {
    @Test void donorOracleStringEqualsContainsMasksAndBulkParity() throws Exception {
        ObjectSignalSelfTest.main(new String[0]);
    }

    @Test void naivePerRowReferenceModel() throws Exception {
        ObjectSignalReferenceModel.main(new String[0]);
    }
}
