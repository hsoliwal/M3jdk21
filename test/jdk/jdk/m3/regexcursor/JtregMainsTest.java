// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors
package jdk.m3.regexcursor;

import java.lang.reflect.InvocationTargetException;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * JUnit/Maven entry point for the jtreg tests of this folder that run as main programs, so that
 * the Maven bridge runs and measures them as GrammarCandidateProofsTest does for the proofs.
 * They are in the unnamed package, so they are looked up by name.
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
        try {
            Class.forName(name).getMethod("main", String[].class)
                    .invoke(null, (Object) new String[0]);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
