/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A pointer text is read the same way in every default locale; in Turkish, the refusal
 *          of a text with the letter I names the letter i, not a dotless i
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main/othervm -Duser.language=tr -Duser.country=TR PointerTextLocaleTest
 */

import java.util.Locale;

import jdk.internal.m3.paradigm.context.IPointer;

public class PointerTextLocaleTest {
    public static void main(String[] args) {
        check("tr".equals(Locale.getDefault().getLanguage()), "locale " + Locale.getDefault());
        check(IPointer.parse("UX1A").equals(IPointer.seq(0x1a)), "upper-case prefix");
        String wanted = refusal("i");
        try {
            throw new AssertionError("UXI gave " + IPointer.parse("UXI"));
        } catch (NumberFormatException refused) {
            check(wanted.equals(refused.getMessage()),
                    "refusal \"" + refused.getMessage() + "\" instead of \"" + wanted + "\"");
        }
    }

    /** The message of the refusal of these digits, as the locale-free reading gives it. */
    private static String refusal(String digits) {
        try {
            throw new AssertionError(digits + " gave " + Long.parseUnsignedLong(digits, 16));
        } catch (NumberFormatException refused) {
            return refused.getMessage();
        }
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}
