// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The class store agrees with its oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.internal.m3.intern:+open java.compiler
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED,java.compiler
 *          ClassSpaceNative.java ClassSpaceSelfTest.java ClassSpaceJUnitTest.java
 * @run junit/othervm --patch-module java.base=${test.classes}
 *          --add-reads java.base=ALL-UNNAMED,java.compiler
 *          jdk.internal.m3.intern.ClassSpaceJUnitTest
 */

package jdk.internal.m3.intern;

import org.junit.jupiter.api.Test;

/**
 * JUnit 5 admission of the relocated class-store oracle ClassSpaceSelfTest (recipe class-space-20261107; M3JDK-authored
 * module template, test scope). The donor crate ran the same main from Maven verify through exec-maven-plugin; the
 * module runs it in the test phase, Java-only (the optional JNI lane runs in differential.sh).
 */
final class ClassSpaceJUnitTest {
    @Test
    void classStoreOracle() throws Exception {
        ClassSpaceSelfTest.main(new String[0]);
    }
}
