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
 * @test TestVitalsNowConcurrent
 * @summary "VM.vitals now" from several threads at once: every value that is set in a
 *          single report is set in each concurrent report
 * @library /test/lib
 * @requires os.family == "linux"
 * @modules java.base/jdk.internal.misc java.management
 * @run main/othervm -XX:+EnableVitals TestVitalsNowConcurrent
 */

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import jdk.test.lib.dcmd.JMXExecutor;

public class TestVitalsNowConcurrent {

    static final int THREADS = 8;
    static final long SECONDS = 20;

    // The value row of the "Now:" block: it follows the headers and starts with the date.
    static String[] nowValues(String report) {
        String[] lines = report.split("\n");
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].equals("Now:")) {
                for (int j = i + 1; j < lines.length; j++) {
                    if (lines[j].matches("^\\d{4}-\\d\\d-\\d\\d .*")) {
                        return lines[j].trim().split("\\s+");
                    }
                }
            }
        }
        throw new RuntimeException("no \"Now:\" values in:\n" + report);
    }

    public static void main(String[] args) throws Exception {
        String[] expected = nowValues(new JMXExecutor().execute("VM.vitals now raw").getStdout());
        System.out.println("single report: " + String.join(" ", expected));
        long end = System.nanoTime() + SECONDS * 1_000_000_000L;
        AtomicInteger reports = new AtomicInteger();
        AtomicReference<String> failure = new AtomicReference<>();
        Thread[] threads = new Thread[THREADS];
        for (int t = 0; t < THREADS; t++) {
            threads[t] = new Thread(() -> {
                JMXExecutor executor = new JMXExecutor();
                while (System.nanoTime() < end && failure.get() == null) {
                    String[] values;
                    try {
                        values = nowValues(executor.execute("VM.vitals now raw").getStdout());
                    } catch (RuntimeException e) {
                        failure.compareAndSet(null, e.toString());
                        return;
                    }
                    reports.incrementAndGet();
                    boolean bad = values.length != expected.length;
                    for (int i = 0; !bad && i < values.length; i++) {
                        bad = values[i].equals("?") && !expected[i].equals("?");
                    }
                    if (bad) {
                        failure.compareAndSet(null, String.join(" ", values));
                    }
                }
            });
            threads[t].start();
        }
        for (Thread t : threads) {
            t.join();
        }
        System.out.println(reports.get() + " concurrent reports");
        if (failure.get() != null) {
            throw new RuntimeException("a concurrent report lacks values: " + failure.get());
        }
    }
}
