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
 * @test TestVitalsOffOutput
 * @summary With -XX:-EnableVitals, VM.info and the hs_err file have no Vitals section
 * @library /test/lib
 * @modules java.base/jdk.internal.misc java.management
 * @run driver TestVitalsOffOutput
 */

import java.nio.file.Path;

import jdk.test.lib.dcmd.CommandExecutor;
import jdk.test.lib.dcmd.JMXExecutor;
import jdk.test.lib.process.OutputAnalyzer;
import jdk.test.lib.process.ProcessTools;

public class TestVitalsOffOutput {

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            if (args[0].equals("crash")) {
                Object[] tooLarge = new Object[Integer.MAX_VALUE];
                throw new Error("no OutOfMemoryError for " + tooLarge.length + " elements");
            }
            CommandExecutor executor = new JMXExecutor();
            System.out.println(executor.execute("VM.info").getStdout());
            return;
        }
        check(false);
        check(true);
    }

    private static void check(boolean vitals) throws Exception {
        String flag = vitals ? "-XX:+EnableVitals" : "-XX:-EnableVitals";
        OutputAnalyzer info = new OutputAnalyzer(ProcessTools.createLimitedTestJavaProcessBuilder(
                flag, "-Xmx128m", TestVitalsOffOutput.class.getName(), "info").start());
        info.shouldHaveExitValue(0);
        info.shouldContain("S Y S T E M");
        expectVitals(info, vitals);

        Path errorFile = Path.of("hs_err_vitals_" + vitals + ".log").toAbsolutePath();
        OutputAnalyzer crash = new OutputAnalyzer(ProcessTools.createLimitedTestJavaProcessBuilder(
                flag, "-Xmx128m", "-XX:+CrashOnOutOfMemoryError", "-XX:-CreateCoredumpOnCrash",
                "-XX:ErrorFile=" + errorFile, TestVitalsOffOutput.class.getName(), "crash")
                .start());
        crash.shouldNotHaveExitValue(0);
        crash.shouldContain("Aborting due to java.lang.OutOfMemoryError");
        OutputAnalyzer report = new OutputAnalyzer(errorFile);
        report.shouldContain("S Y S T E M");
        expectVitals(report, vitals);
    }

    // A whole line, because the class path in both reports contains ".../runtime/Vitals:".
    private static final String VITALS_HEADING = "^Vitals:$";

    private static void expectVitals(OutputAnalyzer output, boolean vitals) {
        if (vitals) {
            output.shouldMatch(VITALS_HEADING);
        } else {
            output.shouldNotMatch(VITALS_HEADING);
        }
    }
}
