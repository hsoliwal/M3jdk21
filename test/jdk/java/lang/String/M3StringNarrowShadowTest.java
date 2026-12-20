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
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @summary A long Latin-1 String whose M3 storage is a range of a UTF-16 text gets a value laid
 *          out in Latin-1 only, as on the stock path: repeat, concatenation, join and substring
 *          allocate about one copy of the result, and a Latin-1 repeat longer than the UTF-16
 *          maximum length is not refused with the UTF-16 length limit; a text of more than one
 *          window, Latin-1 or with a wide unit at a window edge, keeps its value and coder
 * @modules java.base/java.lang:+open
 *          java.management
 *          jdk.management
 * @run main/othervm -Xmx256m M3StringNarrowShadowTest
 * @run main/othervm -Xmx256m -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *                   M3StringNarrowShadowTest
 * @run main/othervm -Xmx256m -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *                   -XX:-CompactStrings M3StringNarrowShadowTest
 */

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.function.Supplier;

public class M3StringNarrowShadowTest {
    private static final com.sun.management.ThreadMXBean THREADS =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    /** Units of each measured result. */
    private static final int UNITS = 1 << 20;
    /** Units of the UTF-16 window through which M3String.narrowShadow reads a text. */
    private static final int WINDOW = 1 << 13;
    private static Field value;
    private static Field coder;
    private static Field m3;

    public static void main(String[] args) throws Exception {
        value = field("String", "value");
        coder = field("String", "coder");
        m3 = field("String", "m3");
        String latin = narrow('a', 'b', (char) 0x100);
        String other = narrow('c', 'd', (char) 0x101);
        String half = latin.repeat(UNITS / 4);
        String rest = other.repeat(UNITS / 4);
        String both = half.concat(rest);
        String expected = "ab".repeat(UNITS / 4) + "cd".repeat(UNITS / 4);
        oneCopy("repeat", () -> latin.repeat(UNITS / 2), "ab".repeat(UNITS / 2));
        oneCopy("concat", () -> half.concat(rest), expected);
        oneCopy("+", () -> half + rest, expected);
        oneCopy("join", () -> String.join("", half, rest), expected);
        oneCopy("substring", () -> both.substring(1, UNITS - 1),
                expected.substring(1, UNITS - 1));
        windowEdges();
        beyondUtf16Limit(latin);
    }

    /**
     * Texts of more than one window of M3String.narrowShadow: a Latin-1 text whose length is
     * not a multiple of the window, and UTF-16 texts with one wide unit in the first window, in
     * a later window or in the last, partial window. Each is made as a range of a UTF-16 text
     * and as a concatenation of two such ranges, and must have the value bytes, coder and hash
     * of the same text made from its chars.
     */
    private static void windowEdges() throws Exception {
        int length = 3 * WINDOW + 5;
        int[] wideAt = {-1, 0, 100, WINDOW - 1, WINDOW, WINDOW + 3000, 3 * WINDOW, length - 1};
        for (int at : wideAt) {
            char[] units = new char[length];
            for (int i = 0; i < length; i++) {
                units[i] = (char) ('a' + i % 26);
            }
            if (at >= 0) {
                units[at] = (char) 0x100;
            }
            String name = at < 0 ? "Latin-1 text of " + length + " units"
                    : "wide unit at " + at + " of " + length + " units";
            same(name + ", range", range(units, 0, length, 3), units);
            int split = WINDOW / 2;
            same(name + ", concatenation",
                    range(units, 0, split, 1).concat(range(units, split, length, 2)), units);
        }
        System.out.println("window edges: " + 2 * wideAt.length + " texts");
    }

    /** {@code units[from, to)} as a range, at offset, of a UTF-16 text that ends in a wide unit. */
    private static String range(char[] units, int from, int to, int offset) {
        char[] owner = new char[offset + to - from + 1];
        Arrays.fill(owner, 0, offset, 'z');
        System.arraycopy(units, from, owner, offset, to - from);
        owner[owner.length - 1] = (char) 0x3a9;
        return new String(owner).substring(offset, offset + to - from);
    }

    /** The text has the value bytes, coder and hash of the same text made from its chars. */
    private static void same(String name, String text, char[] units) throws Exception {
        String model = new String(units);
        check(text.length() == units.length, name + ": length " + text.length());
        check(coder.getByte(text) == coder.getByte(model),
                name + ": coder " + coder.getByte(text) + ", expected " + coder.getByte(model));
        check(Arrays.equals((byte[]) value.get(text), (byte[]) value.get(model)),
                name + ": value bytes");
        check(text.hashCode() == model.hashCode(), name + ": hash");
    }

    /** {@code "xy"} as a range of the UTF-16 text {@code "xy" + wide}. */
    private static String narrow(char x, char y, char wide) throws Exception {
        String text = new String(new char[] {x, y, wide});
        String range = text.substring(0, 2);
        System.out.println("range of a UTF-16 text: M3-backed " + (m3.get(range) != null)
                + ", coder " + coder.getByte(range));
        return range;
    }

    /** The result equals the expected text and its making allocates about one copy of it. */
    private static void oneCopy(String name, Supplier<String> operation, String expected)
            throws Exception {
        operation.get(); // the first call may link call sites
        long before = THREADS.getCurrentThreadAllocatedBytes();
        String result = operation.get();
        long used = THREADS.getCurrentThreadAllocatedBytes() - before;
        check(result.equals(expected), name + ": content");
        check(coder.getByte(result) == coder.getByte(new String(expected.toCharArray())),
                name + ": coder");
        int bytes = ((byte[]) value.get(result)).length;
        System.out.println(name + ": value " + bytes + " bytes, allocated " + used);
        check(used <= bytes + bytes / 2 + (1 << 16),
                name + ": allocated " + used + " bytes for a value of " + bytes + " bytes");
    }

    /**
     * A Latin-1 String may be longer than a UTF-16 String. The repeat fails only for want of
     * heap (-Xmx256m), as on the stock path, not with the UTF-16 length limit.
     */
    private static void beyondUtf16Limit(String latin) {
        int count = (1 << 29) + 1;
        try {
            String result = latin.repeat(count);
            check(result.length() == 2 * count, "repeat beyond the UTF-16 limit: length");
        } catch (OutOfMemoryError e) {
            String message = String.valueOf(e.getMessage());
            System.out.println("repeat beyond the UTF-16 limit: " + message);
            check(!message.startsWith("UTF16 String size"),
                    "a Latin-1 repeat was refused with the UTF-16 limit: " + message);
        }
    }

    private static Field field(String type, String name) throws Exception {
        Field field = Class.forName("java.lang." + type).getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
