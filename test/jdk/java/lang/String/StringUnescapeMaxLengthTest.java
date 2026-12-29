/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 */

/*
 * @test
 * @summary The escape readers of String read an escape at the end of a Latin-1 String of
 *          Integer.MAX_VALUE - 2 units as they read it in a short String: unescapeProperties
 *          keeps a backslash-u with too few digits, unescapeJava rejects it with
 *          IllegalArgumentException, and unescapeCss and translateEscapesFor(FTL) translate a
 *          hex escape, also the low half of a pair that unescapeCss looks for
 * @requires vm.bits == 64 & os.maxMemory >= 10g
 * @modules java.base/java.lang:+open
 * @run main/othervm -Xmx6g -XX:+CompactStrings StringUnescapeMaxLengthTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * An index near the end of such a String plus the length of an escape passes
 * Integer.MAX_VALUE. Each case puts the escape in the last units, where that sum overflows, and
 * expects what the same escape gives at the end of a short String. Needs about 4.5 GB of heap.
 */
public class StringUnescapeMaxLengthTest {
    /** The length of the longest Latin-1 String: the largest byte[] the VM makes. */
    private static final int LENGTH = Integer.MAX_VALUE - 2;
    private static final List<String> FAILURES = new ArrayList<>();
    private static int checks;

    public static void main(String[] args) throws Exception {
        check("unescapeProperties", StringUnescapeMaxLengthTest::propertiesEscape);
        check("unescapeJava", StringUnescapeMaxLengthTest::javaEscape);
        check("unescapeCss", StringUnescapeMaxLengthTest::cssEscape);
        check("unescapeCss low half", StringUnescapeMaxLengthTest::cssLowHalf);
        check("translateEscapesFor(FTL)", StringUnescapeMaxLengthTest::ftlEscape);
        System.out.println(checks + " checks, " + FAILURES.size() + " failures");
        FAILURES.forEach(System.out::println);
        if (!FAILURES.isEmpty()) throw new AssertionError(FAILURES.size() + " failures");
    }

    /** A backslash-u at the end has too few digits: the String is returned as it is. */
    private static String propertiesEscape() {
        String text = text("x", "\\u");
        return text.unescapeProperties() == text ? null : "the String was changed";
    }

    /** A backslash-u at the end has too few digits: IllegalArgumentException. */
    private static String javaEscape() {
        String text = text("x", "\\u");
        try {
            text.unescapeJava();
            return "no IllegalArgumentException";
        } catch (IllegalArgumentException expected) {
            String message = expected.getMessage();
            return message.startsWith("Less than 4 hex digits") ? null : message;
        }
    }

    /**
     * A one-digit hex escape at the end gives its code point. The seven-unit escapes before it
     * each give one 'A', so that the result fits the heap next to the String and the builder.
     */
    private static String cssEscape() {
        String text = text("\\000041", "\\4");
        String result = text.unescapeCss();
        return compare(result, 7, "\u0004", 2);
    }

    /**
     * After a hex escape of a high surrogate, unescapeCss reads the next escape as a possible low
     * half: here one digit at the end, which is no low half, so the high one gives U+FFFD and the
     * digit its own code point. The private step is called with a short builder, as unescapeCss
     * presizes a Latin-1 builder of the length, which cannot take U+FFFD.
     */
    private static String cssLowHalf() throws Throwable {
        String text = text("x", "\\D800\\1");
        Method step = String.class.getDeclaredMethod("appendCssHexEscape",
                StringBuilder.class, int.class, int.class);
        step.setAccessible(true);
        StringBuilder out = new StringBuilder();
        try {
            int end = (int) step.invoke(text, out, LENGTH - 6, LENGTH);
            if (end != LENGTH - 2) return "the high half ends at " + end;
            end = (int) step.invoke(text, out, LENGTH - 1, LENGTH);
            if (end != LENGTH) return "the last escape ends at " + end;
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
        return out.toString().equals("�\u0001") ? null : "appended " + codes(out);
    }

    /** A backslash-x and one hex digit at the end give its unit; see cssEscape. */
    private static String ftlEscape() {
        String text = text("\\x0041", "\\x4");
        String result = text.translateEscapesFor(String.EscapeSyntax.FTL);
        return compare(result, 6, "\u0004", 3);
    }

    /**
     * Checks the result of a text of {@code width}-unit escapes that each give 'A', the 'x' up to
     * the tail of {@code tailLength} units and the tail, which gives {@code last}.
     */
    private static String compare(String result, int width, String last, int tailLength) {
        int prefix = LENGTH - tailLength;
        String expected = "A".repeat(prefix / width) + "x".repeat(prefix % width) + last;
        if (result.equals(expected)) return null;
        return "length " + result.length() + " instead of " + expected.length() + ", ends with "
                + codes(result.substring(Math.max(0, result.length() - 8)));
    }

    /**
     * A Latin-1 String of LENGTH units: {@code unit} repeated, 'x' up to the tail, then
     * {@code tail}.
     */
    private static String text(String unit, String tail) {
        byte[] bytes = new byte[LENGTH];
        int prefix = LENGTH - tail.length();
        int whole = prefix - prefix % unit.length();
        for (int i = 0; i < unit.length(); i++) bytes[i] = (byte) unit.charAt(i);
        for (int filled = unit.length(); filled < whole; ) {
            int count = Math.min(filled, whole - filled);
            System.arraycopy(bytes, 0, bytes, filled, count);
            filled += count;
        }
        Arrays.fill(bytes, whole, prefix, (byte) 'x');
        for (int i = 0; i < tail.length(); i++) bytes[prefix + i] = (byte) tail.charAt(i);
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    private static String codes(CharSequence units) {
        StringBuilder out = new StringBuilder();
        units.codePoints().forEach(c -> out.append(String.format("U+%04X ", c)));
        return out.toString().trim();
    }

    private interface Case {
        /** Returns null when the case holds, else what went wrong. */
        String run() throws Throwable;
    }

    private static void check(String name, Case test) {
        checks++;
        String failure;
        try {
            failure = test.run();
        } catch (Throwable thrown) {
            failure = thrown.toString();
        }
        System.out.println(name + ": " + (failure == null ? "ok" : failure));
        if (failure != null) FAILURES.add(name + ": " + failure);
    }
}
