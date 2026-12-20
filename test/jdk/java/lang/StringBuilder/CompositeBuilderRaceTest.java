// SPDX-License-Identifier: Apache-2.0
// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
/*
 * @test
 * @summary A thread that only reads a builder must not change the text that the thread which
 *          edits it gets, a String of such a reader must agree with its own units, and a read at
 *          an index that a racing edit has made invalid must not leave the array
 * @modules java.base/java.lang:+open
 * @run main CompositeBuilderRaceTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *                   CompositeBuilderRaceTest
 * @run main/othervm -Xbatch -XX:-TieredCompilation CompositeBuilderRaceTest read
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

public class CompositeBuilderRaceTest {
    private static final int MAX_ROUNDS = 3000;
    private static final long MAX_NANOS = 10_000_000_000L;
    private static final byte UTF16 = 1;

    private static volatile StringBuilder shared;
    private static volatile boolean done;

    public static void main(String[] args) throws Exception {
        checkedRead();
        if (args.length == 0) {
            racingReader();
        }
    }

    /** Compiled code reads a UTF-16 unit without a check of its own, so the caller must check. */
    private static void checkedRead() throws Exception {
        Method read = Class.forName("java.lang.M3StringBuilderLane")
                .getDeclaredMethod("flatCharAt", byte[].class, byte.class, int.class);
        read.setAccessible(true);
        byte[] flat = new byte[4];
        for (int i = 0; i < 50_000; i++) {
            check((char) read.invoke(null, flat, UTF16, i & 1) == 0, "unit " + (i & 1));
        }
        for (int index : new int[] {-1, 2}) {
            try {
                Object unit = read.invoke(null, flat, UTF16, index);
                throw new AssertionError("index " + index + " of 2 units gave "
                        + (int) (char) unit);
            } catch (InvocationTargetException e) {
                check(e.getCause() instanceof IndexOutOfBoundsException, "index " + index);
            }
        }
    }

    /** This thread alone edits each builder; the other one calls toString() all the time. */
    private static void racingReader() throws Exception {
        String[] pieces = {text(1), text(5), text(9)};
        AtomicReference<String> fault = new AtomicReference<>();
        Thread reader = new Thread(() -> readAll(fault));
        reader.start();
        try {
            long start = System.nanoTime();
            for (int round = 0; round < MAX_ROUNDS && System.nanoTime() - start < MAX_NANOS
                    && fault.get() == null; round++) {
                edit(pieces, round % 2 == 0);
            }
        } finally {
            done = true;
            reader.join();
        }
        check(fault.get() == null, fault.get());
    }

    private static void edit(String[] pieces, boolean cut) {
        StringBuilder subject = new StringBuilder();
        StringBuilder stock = new StringBuilder();
        shared = subject;
        for (int i = 0; i < 60; i++) {
            String piece = pieces[i % 3];
            subject.append(piece).append('x').append(i);
            stock.append(piece.toCharArray()).append('x').append(i); // arrays are always copied
            if (cut && i % 4 == 3) {
                int length = stock.length() - 150;
                subject.setLength(length);
                stock.setLength(length);
            }
        }
        String expected = stock.toString();
        for (int i = 0; i < 2; i++) {
            String actual = subject.toString();
            check(actual.length() == expected.length() && actual.equals(expected),
                    "the editing thread got " + actual.length() + " units for "
                            + expected.length() + ", cut " + cut + ", call " + i);
        }
    }

    private static void readAll(AtomicReference<String> fault) {
        while (!done) {
            StringBuilder builder = shared;
            if (builder == null) {
                continue;
            }
            String text;
            try {
                text = builder.toString();
            } catch (RuntimeException e) {
                continue; // a torn view of the builder
            }
            String copy = new String(text.toCharArray());
            if (!text.equals(copy) || text.hashCode() != copy.hashCode()) {
                fault.compareAndSet(null, "a String of " + text.length()
                        + " units differs from the String of its units");
            }
        }
    }

    /** A String made at run time, so that it is admitted when M3 storage is on. */
    private static String text(int seed) {
        char[] chars = new char[100];
        for (int i = 0; i < chars.length; i++) {
            chars[i] = (char) ('a' + (i * 7 + seed) % 26);
        }
        return new String(chars);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
