/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The command line tools of jdk.m3.collections read their commands the same way in
 *          every default locale, also in Turkish, where the I of "LIST" lowercases to a
 *          dotless i
 * @library /test/lib
 * @modules jdk.m3.collections
 * @run main OpsCommandLocaleTest
 */

import java.util.ArrayList;
import java.util.List;

import jdk.test.lib.process.OutputAnalyzer;
import jdk.test.lib.process.ProcessTools;

public class OpsCommandLocaleTest {
    /** The classes of jdk.internal.m3.collections whose main reads a command word. */
    private static final List<String> TOOLS = List.of("CLIOps", "CollectorOps", "ConsoleOps",
            "ConvertOps", "ExceptionOps", "FormatOps", "LambdaOps", "Ops", "StreamOps",
            "ThreadOps", "ToolArgOps", "VarHandleOps");

    public static void main(String[] args) throws Exception {
        List<String> failed = new ArrayList<>();
        for (String tool : TOOLS) {
            OutputAnalyzer output = ProcessTools.executeTestJava(
                    "-Duser.language=tr", "-Duser.country=TR",
                    "-m", "jdk.m3.collections/jdk.internal.m3.collections." + tool, "LIST");
            int exit = output.getExitValue();
            boolean unknown = output.getOutput().contains("Unknown");
            System.out.println(tool + " LIST: exit " + exit + (unknown ? ", unknown" : ""));
            if (exit != 0 || unknown) {
                failed.add(tool);
            }
        }
        if (!failed.isEmpty()) {
            throw new AssertionError("LIST refused in a Turkish locale by " + failed);
        }
    }
}
