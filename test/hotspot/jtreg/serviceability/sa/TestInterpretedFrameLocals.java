/*
 * Copyright (c) 2026, Oracle and/or its affiliates. All rights reserved.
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

import java.util.Arrays;
import java.util.function.IntSupplier;

import sun.jvm.hotspot.HotSpotAgent;
import sun.jvm.hotspot.debugger.OopHandle;
import sun.jvm.hotspot.oops.Oop;
import sun.jvm.hotspot.oops.OopUtilities;
import sun.jvm.hotspot.runtime.BasicType;
import sun.jvm.hotspot.runtime.JavaThread;
import sun.jvm.hotspot.runtime.JavaVFrame;
import sun.jvm.hotspot.runtime.StackValueCollection;
import sun.jvm.hotspot.runtime.Threads;
import sun.jvm.hotspot.runtime.VM;

import jdk.test.lib.SA.SATestUtils;
import jdk.test.lib.apps.LingeredApp;
import jdk.test.lib.process.OutputAnalyzer;
import jdk.test.lib.process.ProcessTools;

/**
 * @test
 * @summary The serviceability agent reads the String locals of an interpreted frame whose
 *          method uses invokedynamic, in every String storage layout
 * @library /test/lib
 * @requires vm.hasSA
 * @modules java.base/jdk.internal.misc
 *          jdk.hotspot.agent/sun.jvm.hotspot
 *          jdk.hotspot.agent/sun.jvm.hotspot.debugger
 *          jdk.hotspot.agent/sun.jvm.hotspot.oops
 *          jdk.hotspot.agent/sun.jvm.hotspot.runtime
 * @run driver TestInterpretedFrameLocals app -Xint
 * @run driver TestInterpretedFrameLocals app -Xint -XX:+UnlockExperimentalVMOptions
 *             -XX:+UseM3StringStorage
 */

public class TestInterpretedFrameLocals {

    private static final String[] TEXTS = {
        "q", "short 7", "name_of10$", "Z9", "\u00e9t\u00e9", "\u20ac 12",
        "a text that is longer than ten units", "a text that is longer than ten units, joined"
    };

    static class StringLocalsApp extends LingeredApp {
        public static void main(String[] args) {
            holdStrings(args);
        }

        private static void holdStrings(String[] args) {
            String s0 = copy(0);
            String s1 = copy(1);
            String s2 = copy(2);
            String s3 = copy(3);
            String s4 = copy(4);
            String s5 = copy(5);
            String s6 = copy(6);
            String s7 = s6.concat(", joined");
            IntSupplier total = () -> s0.length() + s1.length() + s2.length() + s3.length();
            LingeredApp.main(args);
            System.out.println(total.getAsInt() + s4 + s5 + s7);
        }

        private static String copy(int index) {
            return new String(TEXTS[index].toCharArray());
        }
    }

    private static void printLocals(String pid) throws Exception {
        HotSpotAgent agent = new HotSpotAgent();
        agent.attach(Integer.parseInt(pid));
        try {
            Threads threads = VM.getVM().getThreads();
            for (int i = 0; i < threads.getNumberOfThreads(); i++) {
                JavaThread thread = threads.getJavaThreadAt(i);
                JavaVFrame frame = thread.isJavaThread() ? thread.getLastJavaVFrameDbg() : null;
                for (; frame != null; frame = frame.javaSender()) {
                    if (frame.getMethod().getName().equals("holdStrings")) {
                        printStrings(frame.getLocals());
                    }
                }
            }
        } finally {
            agent.detach();
        }
    }

    private static void printStrings(StackValueCollection locals) {
        for (int i = 0; i < locals.size(); i++) {
            if (locals.get(i).getType() != BasicType.getTObject()) continue;
            OopHandle handle = locals.oopHandleAt(i);
            Oop oop = VM.getVM().getObjectHeap().newOop(handle);
            if (oop != null && oop.getKlass().getName().equals("java/lang/String")) {
                String text = OopUtilities.stringOopToString(oop);
                System.out.println("found text " + Arrays.asList(TEXTS).indexOf(text));
            }
        }
    }

    private static void runAgent(long pid) throws Exception {
        ProcessBuilder builder = ProcessTools.createLimitedTestJavaProcessBuilder(
            "--add-modules=jdk.hotspot.agent",
            "--add-exports=jdk.hotspot.agent/sun.jvm.hotspot=ALL-UNNAMED",
            "--add-exports=jdk.hotspot.agent/sun.jvm.hotspot.debugger=ALL-UNNAMED",
            "--add-exports=jdk.hotspot.agent/sun.jvm.hotspot.oops=ALL-UNNAMED",
            "--add-exports=jdk.hotspot.agent/sun.jvm.hotspot.runtime=ALL-UNNAMED",
            "TestInterpretedFrameLocals", "agent", Long.toString(pid));
        SATestUtils.addPrivilegesIfNeeded(builder);
        OutputAnalyzer output = ProcessTools.executeProcess(builder);
        System.out.println(output.getOutput());
        output.shouldHaveExitValue(0);
        for (int i = 0; i < TEXTS.length; i++) {
            output.shouldContain("found text " + i);
        }
    }

    public static void main(String... args) throws Exception {
        if (args[0].equals("agent")) {
            printLocals(args[1]);
            return;
        }
        SATestUtils.skipIfCannotAttach(); // throws SkippedException if attach not expected to work.
        String[] options = new String[args.length - 1];
        System.arraycopy(args, 1, options, 0, options.length);
        LingeredApp app = new StringLocalsApp();
        try {
            LingeredApp.startApp(app, options);
            runAgent(app.getPid());
        } finally {
            LingeredApp.stopApp(app);
        }
    }
}
