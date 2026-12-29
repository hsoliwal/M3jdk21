/*
 * Copyright (c) 2026, Hitesh Soliwal and Contributors to the Synexia Project.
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
 * @summary A number that the fast parser accepts costs no heap object, not even a parser
 * @modules jdk.management
 * @run main/othervm AcceptedTextCost
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage AcceptedTextCost
 * @run main/othervm -Xint -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      AcceptedTextCost
 */

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;

public class AcceptedTextCost {

    private static final int ROUNDS = 2_000;
    // half the size of the smallest object, so that one object per parse cannot pass
    private static final long LIMIT = 8;
    private static final ThreadMXBean THREADS =
            (ThreadMXBean) ManagementFactory.getThreadMXBean();

    // keeps every result reachable, so that the compiler cannot remove a parse
    static volatile double kept;

    public static void main(String[] args) {
        String[] accepted = {"325.25", "-6.02e23", "1".repeat(28) + ".25",
                "0." + "1234567890".repeat(45)};
        for (String text : accepted) {
            doubles(text);
            check("Double.parseDouble", text, doubles(text));
            floats(text);
            check("Float.parseFloat", text, floats(text));
        }
    }

    private static void check(String name, String text, long found) {
        String shown = text.length() > 40 ? text.substring(0, 40) + "..." : text;
        System.out.println(name + " \"" + shown + "\": " + found + " bytes per parse");
        if (found >= LIMIT) {
            throw new AssertionError(name + " of \"" + shown + "\" allocated " + found
                    + " bytes per parse");
        }
    }

    /** The bytes that one Double.parseDouble of the text allocates, on average. */
    private static long doubles(String text) {
        double sum = 0;
        long before = THREADS.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < ROUNDS; i++) {
            sum += Double.parseDouble(text);
        }
        long bytes = THREADS.getCurrentThreadAllocatedBytes() - before;
        kept = sum;
        return bytes / ROUNDS;
    }

    /** The bytes that one Float.parseFloat of the text allocates, on average. */
    private static long floats(String text) {
        float sum = 0;
        long before = THREADS.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < ROUNDS; i++) {
            sum += Float.parseFloat(text);
        }
        long bytes = THREADS.getCurrentThreadAllocatedBytes() - before;
        kept = sum;
        return bytes / ROUNDS;
    }
}
