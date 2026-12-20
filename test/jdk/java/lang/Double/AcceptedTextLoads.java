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
 * @bug 8234913
 * @summary Parsing well formed numbers loads no NumberFormatException and makes no byte array view
 * @library /test/lib
 * @modules jdk.management
 * @run driver AcceptedTextLoads
 * @run driver AcceptedTextLoads -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 * @run driver AcceptedTextLoads -Xint -XX:+UnlockExperimentalVMOptions
 *      -XX:+UseM3StringStorage
 */

import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import javax.management.ObjectName;
import jdk.test.lib.process.OutputAnalyzer;
import jdk.test.lib.process.ProcessTools;

public class AcceptedTextLoads {

    private static final String LOADED = "[class,load] ";
    private static final String MADE = "byte array views made: ";

    public static void main(String[] args) throws Exception {
        List<String> failures = new ArrayList<>();

        // the first parses in a new VM, with every class load shown
        String loads = run(args, "-Xlog:class+load", "loads");
        boolean parsing = false;
        int marks = 0;
        for (String line : loads.split("\\R")) {
            int at = line.indexOf(LOADED);
            if (at < 0) {
                continue;
            }
            String name = line.substring(at + LOADED.length()).split(" ")[0];
            if (name.equals(Start.class.getName()) || name.equals(End.class.getName())) {
                parsing = name.equals(Start.class.getName());
                marks++;
            } else if (name.equals("java.lang.NumberFormatException")) {
                // JDK 21 may load other exception classes here, for example
                // NoSuchMethodException for the lambdas of the regular expression of hex text
                failures.add("loaded " + name + (parsing ? " while parsing" : ""));
            }
        }
        if (marks != 2) {
            throw new RuntimeException("the parses did not run:\n" + loads);
        }

        // the same parses in another new VM, counting the byte array views that they make
        String handles = run(args, null, "handles");
        int at = handles.indexOf(MADE);
        if (at < 0) {
            throw new RuntimeException("the count did not run:\n" + handles);
        }
        long made = Long.parseLong(handles.substring(at + MADE.length()).split("\\R")[0].trim());
        if (made != 0) {
            failures.add("made " + made + " byte array views while parsing");
        }

        if (!failures.isEmpty()) {
            throw new RuntimeException("Parsing well formed numbers " + failures);
        }
        System.out.println("no NumberFormatException loaded and no byte array view made");
    }

    private static String run(String[] options, String log, String mode) throws Exception {
        List<String> command = new ArrayList<>(List.of(options));
        if (log != null) {
            command.add(log);
        }
        command.add(Parses.class.getName());
        command.add(mode);
        OutputAnalyzer out = new OutputAnalyzer(ProcessTools
                .createLimitedTestJavaProcessBuilder(command.toArray(new String[0])).start());
        out.shouldHaveExitValue(0);
        return out.getStdout();
    }

    // loaded just before and just after the parses, so that the log shows where they are
    static class Start {
        static void mark() {
        }
    }

    static class End {
        static void mark() {
        }
    }

    // no catch clause, string concatenation or lambda here: each could load classes early
    static class Parses {
        static volatile Object kept;

        public static void main(String[] args) throws Exception {
            String[] numbers = {"325.25", "-6.02e23", "1".repeat(28).concat(".25"),
                    "0x1.999999999999ap-4"};
            String integer = "7".repeat(450); // from 400 digits the fast parsers take it
            String decimal = integer.concat(".25");
            boolean count = args[0].equals("handles");
            long before = 0;
            if (count) {
                handles(); // its first use makes objects of its own
                before = handles();
            }
            Start.mark();
            for (String number : numbers) {
                kept = Double.parseDouble(number);
                kept = Float.parseFloat(number);
            }
            kept = new BigInteger("12345");
            kept = new BigDecimal("12.345");
            kept = new BigInteger(integer);
            kept = new BigDecimal(decimal);
            End.mark();
            if (count) {
                long after = handles();
                System.out.print(MADE);
                System.out.println(after - before);
            }
        }

        // the views of byte arrays as VarHandles in the heap, reachable or not; other
        // VarHandles may come from the lambdas of a regular expression that JDK 21 compiles
        private static long handles() throws Exception {
            Object histogram = ManagementFactory.getPlatformMBeanServer().invoke(
                    new ObjectName("com.sun.management:type=DiagnosticCommand"),
                    "gcClassHistogram", new Object[] {new String[] {"-all"}},
                    new String[] {String[].class.getName()});
            long count = 0;
            for (String line : ((String) histogram).split("\\R")) {
                String[] cells = line.trim().split("\\s+");
                if (cells.length > 3
                        && cells[3].startsWith("java.lang.invoke.VarHandleByteArrayAs")) {
                    count += Long.parseLong(cells[1]);
                }
            }
            return count;
        }
    }
}
