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
 * @summary Text that is not a number costs one exception, not two
 * @modules jdk.management
 * @run main/othervm RejectedTextCost
 */

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.function.Function;

public class RejectedTextCost {

    private static final int ROUNDS = 2_000;
    private static final ThreadMXBean THREADS =
            (ThreadMXBean) ManagementFactory.getThreadMXBean();

    // keeps every exception reachable, so that the compiler cannot remove it
    static volatile NumberFormatException kept;

    public static void main(String[] args) {
        // not "-" or "1e": there the original converter reads past the end, which costs more
        String[] rejected = {"", "  ", "Nan", "Infinit", "abc", "12x", "1.2.3", "--1", "0x1p"};
        for (String text : rejected) {
            check("Double.parseDouble", text, Double::parseDouble);
            check("Float.parseFloat", text, Float::parseFloat);
        }
    }

    private static void check(String name, String text, Function<String, ?> parser) {
        // the report that the caller has to get anyway: one exception with its message
        Function<String, ?> report = s -> {
            throw new NumberFormatException("For input string: \"" + s + "\"");
        };
        allocated(text, report);
        allocated(text, parser);
        long one = allocated(text, report);
        long found = allocated(text, parser);
        System.out.println(name + " \"" + text + "\": " + found + " bytes, one exception: " + one);
        if (found > one + one / 2) {
            throw new AssertionError(name + " of \"" + text + "\" allocated " + found
                    + " bytes, one exception takes " + one);
        }
    }

    private static long allocated(String text, Function<String, ?> parser) {
        long before = THREADS.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < ROUNDS; i++) {
            try {
                throw new AssertionError("\"" + text + "\" was accepted as " + parser.apply(text));
            } catch (NumberFormatException expected) {
                kept = expected;
            }
        }
        return (THREADS.getCurrentThreadAllocatedBytes() - before) / ROUNDS;
    }
}
