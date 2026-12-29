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
 * @test TestHiMemReportSmallMax
 * @summary HiMemReport alerts when rss+swap is more than 21 million times HiMemReportMax,
 *          where the percentage does not fit into an int
 * @library /test/lib
 * @requires os.family == "linux"
 * @run driver TestHiMemReportSmallMax
 */

import jdk.test.lib.process.OutputAnalyzer;
import jdk.test.lib.process.ProcessTools;

public class TestHiMemReportSmallMax {

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            // Give the reporter thread, which checks every two seconds, time to run.
            Thread.sleep(Integer.parseInt(args[0]) * 1000L);
            return;
        }
        // With a maximum of one byte, any rss of 22 MB or more gives a percentage above
        // Integer.MAX_VALUE.
        ProcessBuilder pb = ProcessTools.createTestJavaProcessBuilder(
                "-XX:+HiMemReport", "-XX:HiMemReportMax=1",
                "-Xmx128m", "-Xms128m", "-XX:+AlwaysPreTouch",
                TestHiMemReportSmallMax.class.getName(), "6");
        OutputAnalyzer output = new OutputAnalyzer(pb.start());
        output.shouldHaveExitValue(0);
        output.stderrShouldMatch(
                "HiMemoryReport: rss\\+swap=\\d+ K - alert level increased to 3 \\(>=90%\\)\\.");
        output.stderrShouldContain("# High Memory Report:");
    }
}
