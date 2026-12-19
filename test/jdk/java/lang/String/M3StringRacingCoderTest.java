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
 * @summary A String made while another thread writes its source never throws, and at each
 *          index holds a unit that the source held there, when the writer moves units across
 *          0xff (0x7f for ISO-8859-1 bytes; UTF-8 bytes stay ASCII): StringBuilder.toString,
 *          new String(StringBuilder), decoding ISO-8859-1 and UTF-8, String.m3JoinCharRanges
 *          and the composition of a builder with a piece. Its hash is the hash of its chars;
 *          with M3 String storage (argument m3) it has storage, its value is the stored text,
 *          and each atom it reaches has the fingerprint of the units the atom stores.
 * @modules java.base/java.lang:+open
 * @run main/othervm M3StringRacingCoderTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3StringRacingCoderTest m3
 */

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class M3StringRacingCoderTest {
    private static final int UNITS = 1024;
    private static final int ROUNDS = 1000;
    private static final VarHandle UNIT =
            MethodHandles.byteArrayViewVarHandle(char[].class, ByteOrder.nativeOrder());

    private static volatile boolean stop;
    private static boolean m3Run;
    private static Field value;
    private static Field m3;
    private static Field owner;
    private static Field ownerLength;
    private static Field ownerCoder;
    private static Field fingerprint;
    private static Field lane;
    private static Field left;
    private static Field right;
    private static Method materialize;
    private static Method atomChars;
    private static Method joinCharRanges;
    private static Method compose;
    private static Constructor<String> fromStorage;
    private static Class<?> atomClass;
    private static Class<?> tupleClass;
    private static int checks;
    private static int stored;
    private static int atoms;

    public static void main(String[] args) throws Exception {
        m3Run = args.length > 0 && args[0].equals("m3");
        bind();
        // narrow[i] is at most 0xff; wide[i] is above 0xff and differs from narrow[i] only in
        // its high byte, so a unit read while it is written is one of the two
        char[] narrow = new char[UNITS];
        char[] wide = new char[UNITS];
        for (int i = 0; i < UNITS; i++) {
            narrow[i] = (char) ('a' + i % 26);
            wide[i] = (char) (0x100 | narrow[i]);
        }
        builder(narrow, wide);
        decoders();
        joinCharRanges(narrow, wide);
        composition(narrow, wide);
        System.out.println("Strings checked " + checks + ", with M3 storage " + stored
                + ", atom fingerprints " + atoms);
    }

    private static void bind() throws ReflectiveOperationException {
        Class<?> m3String = Class.forName("java.lang.M3String");
        Class<?> ownerClass = Class.forName("java.lang.M3StringOwner");
        atomClass = Class.forName("java.lang.M3StringAtom");
        tupleClass = Class.forName("java.lang.M3StringTuple");
        value = String.class.getDeclaredField("value");
        m3 = String.class.getDeclaredField("m3");
        owner = m3String.getDeclaredField("owner");
        ownerLength = ownerClass.getDeclaredField("length");
        ownerCoder = ownerClass.getDeclaredField("coder");
        fingerprint = ownerClass.getDeclaredField("structuralHash64");
        lane = Class.forName("java.lang.AbstractStringBuilder").getDeclaredField("m3Lane");
        left = tupleClass.getDeclaredField("left");
        right = tupleClass.getDeclaredField("right");
        materialize = m3String.getDeclaredMethod("materialize");
        atomChars = atomClass.getDeclaredMethod("getChars",
                int.class, int.class, char[].class, int.class);
        joinCharRanges = String.class.getDeclaredMethod("m3JoinCharRanges",
                char[][].class, int[].class, int[].class);
        compose = Class.forName("java.lang.M3StringBuilderLane").getDeclaredMethod("compose",
                byte[].class, byte.class, int.class);
        fromStorage = String.class.getDeclaredConstructor(m3String);
        for (AccessibleObject member : new AccessibleObject[] {value, m3, owner, ownerLength,
                ownerCoder, fingerprint, lane, left, right, materialize, atomChars, joinCharRanges,
                compose, fromStorage}) {
            member.setAccessible(true);
        }
    }

    /** The flat path of String(AbstractStringBuilder, Void): toString and new String(builder). */
    private static void builder(char[] narrow, char[] wide) throws Exception {
        StringBuilder builder = new StringBuilder(UNITS);
        builder.append(narrow);
        builder.setCharAt(0, wide[0]); // the value is UTF-16 from here on
        builder.setCharAt(0, narrow[0]);
        race(() -> {
            for (int i = 0; i < UNITS; i++) {
                builder.setCharAt(i, wide[i]);
                builder.setCharAt(i, narrow[i]);
            }
        }, () -> {
            for (int round = 0; round < ROUNDS; round++) {
                check("StringBuilder.toString", builder.toString(), narrow, wide);
                check("new String(StringBuilder)", new String(builder), narrow, wide);
            }
        });
    }

    /** String(byte[], Charset): ISO-8859-1 bytes across 0x7f, UTF-8 bytes within ASCII. */
    private static void decoders() throws Exception {
        char[] upper = new char[UNITS];
        char[] high = new char[UNITS];
        char[] lower = new char[UNITS];
        byte[] bytes = new byte[UNITS];
        for (int i = 0; i < UNITS; i++) {
            upper[i] = (char) ('A' + i % 26);
            high[i] = (char) (upper[i] | 0x80);
            lower[i] = (char) (upper[i] | 0x20);
            bytes[i] = (byte) upper[i];
        }
        race(() -> {
            for (int i = 0; i < UNITS; i++) {
                bytes[i] = (byte) high[i];
                bytes[i] = (byte) upper[i];
            }
        }, () -> {
            for (int round = 0; round < ROUNDS; round++) {
                check("ISO-8859-1", new String(bytes, StandardCharsets.ISO_8859_1), upper, high);
            }
        });
        race(() -> {
            for (int i = 0; i < UNITS; i++) {
                bytes[i] = (byte) lower[i];
                bytes[i] = (byte) upper[i];
            }
        }, () -> {
            for (int round = 0; round < ROUNDS; round++) {
                check("UTF-8", new String(bytes, StandardCharsets.UTF_8), upper, lower);
            }
        });
    }

    /** String.m3JoinCharRanges over two ranges of one char[]; it declines without M3 storage. */
    private static void joinCharRanges(char[] narrow, char[] wide) throws Exception {
        char[] units = narrow.clone();
        char[][] sources = {units, units};
        int[] starts = {0, UNITS / 2};
        int[] lengths = {UNITS / 2, UNITS - UNITS / 2};
        race(() -> {
            for (int i = 0; i < UNITS; i++) {
                units[i] = wide[i];
                units[i] = narrow[i];
            }
        }, () -> {
            for (int round = 0; round < ROUNDS; round++) {
                String joined = (String) invoke(joinCharRanges, null, sources, starts, lengths);
                if (joined == null) return;
                check("String.m3JoinCharRanges", joined, narrow, wide);
            }
        });
    }

    /**
     * M3StringBuilderLane.compose, which admits the flat units of a builder with pieces. Through
     * the public methods the flat units of such a builder change in place only while it becomes
     * flat again, too short a time to meet, so the units are a UTF-16 array of the test that the
     * writer changes, laid out as the builder's: 400 flat units, the piece, 400 flat units.
     */
    private static void composition(char[] narrow, char[] wide) throws Exception {
        int before = 400;
        int after = 400;
        char[] pieceUnits = new char[128];
        Arrays.fill(pieceUnits, 'p');
        String piece = new String(pieceUnits);
        Object[] made = new Object[1];
        // Another thread makes the builder, so that compose keeps no composition for this one
        Thread maker = new Thread(() -> {
            StringBuilder builder = new StringBuilder();
            builder.append(narrow, 0, before).append(piece).append(narrow, before, after);
            made[0] = builder;
        });
        maker.start();
        maker.join();
        Object pieces = lane.get(made[0]);
        if (pieces == null) return; // the piece was copied: no M3 String storage
        int flatCount = before + after;
        byte[] flat = new byte[flatCount << 1];
        for (int i = 0; i < flatCount; i++) UNIT.set(flat, i << 1, narrow[i]);
        int length = flatCount + pieceUnits.length;
        char[] low = new char[length];
        char[] highs = new char[length];
        for (int i = 0, k = 0; i < length; i++) {
            boolean inPiece = i >= before && i < before + pieceUnits.length;
            low[i] = inPiece ? 'p' : narrow[k];
            highs[i] = inPiece ? 'p' : wide[k];
            if (!inPiece) k++;
        }
        race(() -> {
            for (int i = 0; i < flatCount; i++) {
                UNIT.set(flat, i << 1, wide[i]);
                UNIT.set(flat, i << 1, narrow[i]);
            }
        }, () -> {
            for (int round = 0; round < ROUNDS; round++) {
                Object composed = invoke(compose, pieces, flat, (byte) 1, flatCount);
                if (composed == null) return;
                check("M3StringBuilderLane.compose", fromStorage.newInstance(composed), low,
                        highs);
            }
        });
    }

    /**
     * Checks a String made from a source whose unit i was {@code low[i]} or {@code high[i]}:
     * its length; each char is low[i] or high[i]; hashCode is the hash of its chars; in the m3
     * run it has M3 storage, the stored text is the bytes of its value, and each atom that
     * holds a part of it has the pool fingerprint of all the units it stores.
     */
    private static void check(String route, String text, char[] low, char[] high)
            throws Exception {
        checks++;
        if (text.length() != low.length) fail(route, "length " + text.length());
        int hash = 0;
        for (int i = 0; i < low.length; i++) {
            char unit = text.charAt(i);
            if (unit != low[i] && unit != high[i]) {
                fail(route, "unit " + Integer.toHexString(unit) + " at " + i
                        + ", the source held " + Integer.toHexString(low[i]) + " or "
                        + Integer.toHexString(high[i]));
            }
            hash = 31 * hash + unit;
        }
        if (text.hashCode() != hash) fail(route, "hashCode is not the hash of its chars");
        Object storage = m3.get(text);
        if (storage == null) {
            if (m3Run) fail(route, "no M3 storage");
            return;
        }
        stored++;
        if (!Arrays.equals((byte[]) value.get(text), (byte[]) materialize.invoke(storage))) {
            fail(route, "the value is not the stored text");
        }
        checkAtoms(route, storage);
    }

    /** Checks each atom that {@code storage} reaches, through the two parts of each tuple. */
    private static void checkAtoms(String route, Object storage) throws Exception {
        Object atom = owner.get(storage);
        if (tupleClass.isInstance(atom)) {
            checkAtoms(route, left.get(atom));
            checkAtoms(route, right.get(atom));
            return;
        }
        if (!atomClass.isInstance(atom)) return;
        int length = ownerLength.getInt(atom);
        atoms++;
        char[] units = new char[length];
        atomChars.invoke(atom, 0, length, units, 0);
        byte coder = ownerCoder.getByte(atom);
        long expected = mix64(0x9e3779b97f4a7c15L ^ coder
                ^ Integer.toUnsignedLong(length << coder));
        for (char unit : units) expected = mix64(expected ^ unit);
        if (fingerprint.getLong(atom) != expected) {
            fail(route, "the atom's fingerprint is not the one of the units it stores");
        }
    }

    private static long mix64(long input) {
        long mixed = input;
        mixed ^= mixed >>> 30;
        mixed *= 0xbf58476d1ce4e5b9L;
        mixed ^= mixed >>> 27;
        mixed *= 0x94d049bb133111ebL;
        return mixed ^ (mixed >>> 31);
    }

    /** A method's own exception is thrown as it is, so that it fails the test by its name. */
    private static Object invoke(Method method, Object target, Object... args) throws Exception {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof Exception cause) throw cause;
            throw e;
        }
    }

    private static void fail(String route, String what) {
        throw new AssertionError(route + ": " + what + " (String " + checks + ")");
    }

    private interface Reads {
        void run() throws Exception;
    }

    /** Runs {@code step} again and again in another thread while {@code reads} runs. */
    private static void race(Runnable step, Reads reads) throws Exception {
        stop = false;
        Thread writer = new Thread(() -> {
            while (!stop) step.run();
        });
        writer.setDaemon(true);
        writer.start();
        try {
            reads.run();
        } finally {
            stop = true;
            writer.join();
        }
    }
}
