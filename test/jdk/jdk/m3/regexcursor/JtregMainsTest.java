// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary The JUnit entry of the jtreg mains of this folder runs each of them as jtreg does
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it. The mains are compiled first, without the patch, because a
 *          class in the unnamed package cannot be part of java.base.
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open java.base/jdk.internal.mindex
 * @compile CursorCompileLimitsTest.java GrammarEarleyDifferentialTest.java
 *          GrammarImageToolSpecSupplyTest.java GrammarOwnerPropertyTest.java
 *          GrammarPinnedSyntaxImageTest.java GrammarSpecificationOwnerIntegrationTest.java
 *          GrammarSyntaxImageAdmissionTest.java Rfc8259Utf8Test.java
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          JtregMainsTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.JtregMainsTest
 */

package jdk.m3.regexcursor;

import java.lang.reflect.InvocationTargetException;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * JUnit/Maven entry point for the jtreg tests of this folder that run as main programs, so that
 * the Maven bridge runs and measures them as GrammarCandidateProofsTest does for the proofs.
 * They are in the unnamed package, so they are looked up by name: through the loader of this
 * class, which loads them in the Maven bridge, or through the system class loader when this
 * class is patched into java.base and has none, as under jtreg.
 */
class JtregMainsTest {
    @ParameterizedTest
    @ValueSource(strings = {
        "CursorCompileLimitsTest",
        "GrammarEarleyDifferentialTest",
        "GrammarImageToolSpecSupplyTest",
        "GrammarOwnerPropertyTest",
        "GrammarPinnedSyntaxImageTest",
        "GrammarSpecificationOwnerIntegrationTest",
        "GrammarSyntaxImageAdmissionTest",
        "Rfc8259Utf8Test"})
    void runsAsJtregDoes(String name) throws Throwable {
        ClassLoader loader = JtregMainsTest.class.getClassLoader();
        if (loader == null) loader = ClassLoader.getSystemClassLoader();
        try {
            Class.forName(name, true, loader).getMethod("main", String[].class)
                    .invoke(null, (Object) new String[0]);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
