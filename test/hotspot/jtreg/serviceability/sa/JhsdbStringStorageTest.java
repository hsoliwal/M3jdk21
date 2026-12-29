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

import java.nio.charset.StandardCharsets;
import java.util.concurrent.locks.LockSupport;

import jdk.test.lib.JDKToolLauncher;
import jdk.test.lib.SA.SATestUtils;
import jdk.test.lib.Utils;
import jdk.test.lib.apps.LingeredApp;
import jdk.test.lib.process.OutputAnalyzer;

/*
 * @test
 * @summary jhsdb reads short, identifier, long and UTF-16 strings of a VM
 *          that runs with M3 string storage
 * @requires vm.hasSA
 * @library /test/lib
 * @run driver JhsdbStringStorageTest
 */
public class JhsdbStringStorageTest {

    private static final String[] NAMES = {
        "wk-1", "worker_01", "abcdefghijklmnopqrstuvwxyzabcd",
        "caf\u00e9-1", "worker_01-\u0416\u4e2d"
    };

    public static class Target extends LingeredApp {
        public static void main(String[] args) {
            for (String name : NAMES) {
                Thread thread = new Thread(() -> {
                    while (true) {
                        LockSupport.park();
                    }
                }, new String(name.toCharArray()));
                thread.setDaemon(true);
                thread.start();
            }
            LingeredApp.main(args);
        }
    }

    public static void main(String[] args) throws Exception {
        SATestUtils.skipIfCannotAttach(); // throws SkippedException if attach not expected to work.
        LingeredApp app = new Target();
        try {
            LingeredApp.startApp(app, "-XX:+UnlockExperimentalVMOptions",
                    "-XX:+UseM3StringStorage");
            JDKToolLauncher jhsdb = JDKToolLauncher.createUsingTestJDK("jhsdb");
            jhsdb.addVMArgs(Utils.getFilteredTestJavaOpts("-showversion"));
            jhsdb.addVMArg("-Dstdout.encoding=UTF-8");
            jhsdb.addToolArg("jstack");
            jhsdb.addToolArg("--pid");
            jhsdb.addToolArg(Long.toString(app.getPid()));
            Process process = SATestUtils.createProcessBuilder(jhsdb).start();
            OutputAnalyzer out = new OutputAnalyzer(process, StandardCharsets.UTF_8);
            out.shouldHaveExitValue(0);
            out.shouldNotContain("<unknown>");
            for (String name : NAMES) {
                out.shouldContain("\"" + name + "\" #");
            }
        } finally {
            LingeredApp.stopApp(app);
        }
    }
}
