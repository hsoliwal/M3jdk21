/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License
 * version 2 along with this work; if not, see https://www.gnu.org/licenses/.
 */
// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: GPL-2.0-only

/*
 * @test
 * @summary StringBuffer.compareTo locks only its own buffer, as on a stock JDK, also when a
 *          buffer holds M3 pieces: two threads comparing the same two buffers must not deadlock
 * @modules java.base/java.lang:+open
 *          java.management
 * @run main/othervm CompareToLockTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *                   CompareToLockTest pieces
 */

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.lang.reflect.Field;
import java.util.Arrays;

public class CompareToLockTest {
    /** How long each thread compares. */
    private static final long COMPARE_NANOS = 3_000_000_000L;
    /** How long the test waits for both threads: well inside the default jtreg timeout. */
    private static final long WAIT_NANOS = 30_000_000_000L;
    private static volatile Throwable failure;

    public static void main(String[] args) throws Exception {
        char[] chars = new char[100];
        Arrays.fill(chars, 'a');
        // A String made at run time becomes a piece of the buffer when M3 storage is on.
        StringBuffer x = new StringBuffer().append(new String(chars));
        StringBuffer y = new StringBuffer().append(chars);
        if (args.length > 0 && args[0].equals("pieces") && !hasPieces(x)) {
            throw new AssertionError("x holds no M3 pieces, so this run would test nothing");
        }
        Thread first = compare("x.compareTo(y)", x, y);
        Thread second = compare("y.compareTo(x)", y, x);
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        long limit = System.nanoTime() + WAIT_NANOS;
        while (first.isAlive() || second.isAlive()) {
            long[] stuck = threads.findDeadlockedThreads();
            if (stuck != null) {
                StringBuilder report = new StringBuilder("deadlock:");
                for (ThreadInfo info : threads.getThreadInfo(stuck)) {
                    report.append(' ').append(info.getThreadName())
                          .append(" waits for ").append(info.getLockName()).append(';');
                }
                throw new AssertionError(report.toString());
            }
            if (System.nanoTime() - limit > 0) {
                throw new AssertionError("the compareTo threads did not finish");
            }
            Thread.sleep(20);
        }
        if (failure != null) {
            throw new AssertionError("a compareTo thread failed", failure);
        }
        if (x.compareTo(y) != 0 || y.compareTo(x) != 0) {
            throw new AssertionError("buffers with the same text do not compare equal");
        }
        System.out.println("no deadlock; pieces in x: " + hasPieces(x));
    }

    private static Thread compare(String name, StringBuffer a, StringBuffer b) {
        Thread thread = new Thread(() -> {
            try {
                long end = System.nanoTime() + COMPARE_NANOS;
                while (System.nanoTime() - end < 0) {
                    if (a.compareTo(b) != 0) {
                        throw new AssertionError(name + " of the same text is not 0");
                    }
                }
            } catch (Throwable t) {
                failure = t;
            }
        }, name);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    /** Whether the buffer holds M3 pieces; the field exists in M3 builds only. */
    private static boolean hasPieces(StringBuffer buffer) throws ReflectiveOperationException {
        Field lane;
        try {
            lane = Class.forName("java.lang.AbstractStringBuilder").getDeclaredField("m3Lane");
        } catch (NoSuchFieldException e) {
            return false;
        }
        lane.setAccessible(true);
        return lane.get(buffer) != null;
    }
}
