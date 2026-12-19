/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary Plain-literal facts agree with java.util.regex.Pattern on unpaired surrogates
 * @modules java.base/jdk.m3.precompute
 * @run main RegexStringSurrogatesTest
 */

import jdk.m3.precompute.RegexStringSignals;

public final class RegexStringSurrogatesTest {
    private RegexStringSurrogatesTest() { }

    public static void main(String[] args) {
        String[] atoms = {"", "a", "\ud83d", "\ude00", "\ud83d\ude00", "\u00e9"};
        for (String first : atoms) {
            for (String second : atoms) {
                for (String before : atoms) {
                    for (String after : atoms) {
                        // Throws when a fact disagrees with Pattern.
                        RegexStringSignals.verifyPlainLiteralAgainstJdk(
                                first + second, before + first + second + after);
                    }
                }
            }
        }
        if (!RegexStringSignals.analyze("\ud83d\ude00", "a\ud83d\ude00").plainLiteral()) {
            throw new AssertionError("a surrogate pair is a plain literal");
        }
    }
}
