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
 * @summary A String made from bytes, chars, code points or a builder has the units that the
 *          charset decoders give; plain bytes cost no memory beyond the String and its array, and
 *          M3 admission keeps its thread-local entry from one String to the next
 * @modules java.base/java.lang:+open
 *          java.management
 *          jdk.charsets
 *          jdk.management
 * @run main/othervm -Xint StringConstructorMemoryTest
 * @run main/othervm -Xint -XX:-CompactStrings StringConstructorMemoryTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *                   StringConstructorMemoryTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage -XX:-CompactStrings
 *                   StringConstructorMemoryTest
 */

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

public class StringConstructorMemoryTest {
    private static final com.sun.management.ThreadMXBean THREADS =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final int ROUNDS = 1_000;
    private static Object sink;

    public static void main(String[] args) throws Exception {
        Random random = new Random(21);
        for (String name : List.of("UTF-8", "US-ASCII", "ISO-8859-1", "UTF-16", "UTF-16LE",
                "UTF-32", "windows-1252", "IBM037", "Shift_JIS", "GB18030")) {
            for (int round = 0; round < 60; round++) {
                decoded(Charset.forName(name), bytes(random, round % 20, round % 5));
            }
        }
        for (int round = 0; round < 200; round++) {
            constructed(chars(random, round % 20, round % 5));
        }
        if (admissionEnabled()) {
            admitsOn(Thread.ofPlatform());
            admitsOn(Thread.ofVirtual());
        } else if (compact()) {
            onlyStringAndArray(StandardCharsets.UTF_8);
            onlyStringAndArray(StandardCharsets.US_ASCII);
            onlyStringAndArray(StandardCharsets.ISO_8859_1);
        }
    }

    /** Random bytes: only ASCII, some others, any, or the UTF-8 form of random code points. */
    private static byte[] bytes(Random random, int length, int kind) {
        if (kind >= 3) {
            int[] points = random.ints(length, 0, kind == 3 ? 0x100 : 0x20000).toArray();
            return new String(points, 0, length).getBytes(StandardCharsets.UTF_8);
        }
        byte[] bytes = new byte[length];
        random.nextBytes(bytes);
        for (int i = 0; i < length; i++) {
            if (kind == 0 || kind == 1 && random.nextInt(8) != 0) bytes[i] &= 0x7f;
        }
        return bytes;
    }

    /** Random units: ASCII, Latin-1, any, only surrogates, or surrogates between letters. */
    private static char[] chars(Random random, int length, int kind) {
        char[] chars = new char[length];
        for (int i = 0; i < length; i++) {
            chars[i] = (char) switch (kind) {
                case 0 -> random.nextInt(0x80);
                case 1 -> random.nextInt(0x100);
                case 2 -> random.nextInt(0x10000);
                case 3 -> 0xd800 + random.nextInt(0x800);
                default -> random.nextBoolean() ? 'x' : 0xd800 + random.nextInt(0x800);
            };
        }
        return chars;
    }

    private static void decoded(Charset charset, byte[] bytes) throws Exception {
        var units = charset.newDecoder().onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE).decode(ByteBuffer.wrap(bytes));
        char[] expected = new char[units.remaining()];
        units.get(expected);
        String what = charset + " of " + Arrays.toString(bytes);
        same(what, expected, new String(bytes, charset));
        same(what, expected, new String(bytes, charset.name()));
        byte[] wide = new byte[bytes.length + 7];
        Arrays.fill(wide, (byte) 0xe9);
        System.arraycopy(bytes, 0, wide, 3, bytes.length);
        same(what, expected, new String(wide, 3, bytes.length, charset));
    }

    @SuppressWarnings("deprecation")
    private static void constructed(char[] chars) {
        String text = new String(chars);
        same("chars", chars, text);
        same("String", chars, new String(text));
        same("builder", chars, new StringBuilder().append(chars).toString());
        same("deleted", chars, new StringBuilder("€").append(chars).delete(0, 1).toString());
        int[] points = text.codePoints().toArray();
        same("code points", chars, new String(points, 0, points.length));
        for (int high : new int[] {0, 0xd8}) {
            byte[] low = new byte[chars.length];
            char[] expected = new char[chars.length];
            for (int i = 0; i < low.length; i++) {
                low[i] = (byte) chars[i];
                expected[i] = (char) (high << 8 | low[i] & 0xff);
            }
            same("high byte " + high, expected, new String(low, high));
        }
    }

    private static void same(String what, char[] expected, String actual) {
        boolean equal = actual.length() == expected.length
                && Arrays.equals(expected, actual.toCharArray())
                && actual.equals(String.valueOf(expected));
        int hash = 0;
        for (int i = 0; equal && i < expected.length; i++) {
            equal = actual.charAt(i) == expected[i];
            hash = 31 * hash + expected[i];
        }
        check(equal && actual.hashCode() == hash, what + ": " + Arrays.toString(expected)
                + " and not " + Arrays.toString(actual.toCharArray()));
    }

    /** The constructor with a high byte makes the String and its array, and nothing else. */
    @SuppressWarnings("deprecation")
    private static void onlyStringAndArray(Charset charset) throws Exception {
        for (int length : new int[] {1, 10, 1_000}) {
            byte[] bytes = new byte[length];
            Arrays.fill(bytes, (byte) 'a');
            long least = allocated(() -> new String(bytes, 0));
            long actual = allocated(() -> new String(bytes, charset));
            check(actual <= least, charset + ", " + length + " bytes: " + actual
                    + " bytes for each String instead of " + least);
        }
    }

    private static boolean compact() throws Exception {
        return allocated(() -> new String(new char[1_000])) < 4_000;
    }

    private static long allocated(Callable<Object> operation) throws Exception {
        for (int i = 0; i < 10; i++) sink = operation.call();
        long before = THREADS.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < ROUNDS; i++) sink = operation.call();
        return (THREADS.getCurrentThreadAllocatedBytes() - before) / ROUNDS;
    }

    private static boolean admissionEnabled() throws Exception {
        Method method = Class.forName("java.lang.M3String").getDeclaredMethod("admissionEnabled");
        method.setAccessible(true);
        return (boolean) method.invoke(null);
    }

    /** A thread admits each of its Strings and keeps the entry of the guard between them. */
    private static void admitsOn(Thread.Builder builder) throws Exception {
        Field storage = String.class.getDeclaredField("m3");
        storage.setAccessible(true);
        Field admitting = Class.forName("java.lang.M3String").getDeclaredField("ADMITTING");
        admitting.setAccessible(true);
        ThreadLocal<?> guard = (ThreadLocal<?>) admitting.get(null);
        FutureTask<String> task = new FutureTask<>(() -> {
            for (int i = 0; i < 100; i++) {
                String text = new String(new char[] {'a', (char) i});
                Object kept = guard.get();
                if (kept != Boolean.FALSE) return "guard entry " + kept;
                if (storage.get(text) == null) return "no M3 storage in String " + i;
            }
            return "";
        });
        builder.start(task);
        check(task.get().isEmpty(), builder + ": " + task.get());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
