/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A failed JNI array copy in the derivative regex kernel is an OutOfMemoryError
 * @modules java.base/jdk.m3.precompute
 * @run main/othervm -XX:+UnlockDiagnosticVMOptions -XX:NativeMemoryTracking=summary
 *      -XX:MallocLimit=internal:3m:oom jdk.m3.precompute.test.DerivativeRegexCopyFailure
 */
package jdk.m3.precompute.test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import jdk.m3.precompute.RegexDerivative;
import jdk.m3.precompute.RegexDerivative.Backend;
import jdk.m3.precompute.RegexDerivative.Expr;

/**
 * The VM option makes a large Get&lt;Type&gt;ArrayElements copy return NULL, and the VM does not
 * throw for it. The batch grows until each of its arrays is the one that fails: every call has to
 * be exact or throw OutOfMemoryError, not a LinkageError that blames the library. The library is
 * optional: without it the test only says so, unless m3.test.native.required is set.
 */
public final class DerivativeRegexCopyFailure {
    private static final int STEP = 16 * 1024;
    private static final int LIMIT = 320 * 1024;

    private DerivativeRegexCopyFailure() { }

    public static void main(String[] args) {
        Expr pairs = RegexDerivative.plus(RegexDerivative.literal("ab"));
        RegexDerivative program = RegexDerivative.compile(
                pairs, RegexDerivative.alphabetFor(List.of(pairs), null), null);
        try {
            program.matchesBatch(List.of("ab"), Backend.JNI, null);
        } catch (IllegalStateException missing) {
            if (Boolean.getBoolean("m3.test.native.required")) throw missing;
            System.out.println("SKIPPED: " + missing.getMessage());
            return;
        }
        int exact = 0;
        int refused = 0;
        for (int rows = STEP; rows <= LIMIT; rows += STEP) {
            List<String> values = new ArrayList<>(Collections.nCopies(rows, "ab"));
            values.set(rows - 1, "ba");
            try {
                boolean[] matches = program.matchesBatch(values, Backend.JNI, null).matches();
                for (int row = 0; row < rows; row++) {
                    if (matches[row] != (row < rows - 1)) {
                        throw new AssertionError(rows + " rows, wrong answer in row " + row);
                    }
                }
                exact++;
            } catch (OutOfMemoryError expected) {
                refused++;
            }
        }
        System.out.println("PASS exact=" + exact + " refused=" + refused);
        if (exact == 0 || refused == 0) throw new AssertionError("limit not crossed");
    }
}
