// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The jar entry point: {@code java -jar m3-mop-cpu-tools.jar <tool> <args>...} with tool one of {@code bllse},
 * {@code census}, {@code evaluate}, {@code chain}, {@code atoms}, {@code deps}. Each tool's arguments are documented
 * on its class.
 */
public final class MopCpuTools {
    private static final Map<String, Consumer<String[]>> TOOLS = Map.of(
            "bllse", BuildLogExtractor::main,
            "census", PatternCensus::main,
            "evaluate", CandidateEvaluation::main,
            "chain", ContextChainLedger::main,
            "atoms", ShardedAtomCensus::main,
            "deps", JavaDependencyCatalogue::main);

    private MopCpuTools() {
    }

    /**
     * Dispatches to one tool.
     *
     * @param args the tool name followed by its arguments
     */
    public static void main(String[] args) {
        Consumer<String[]> tool = args.length == 0 ? null : TOOLS.get(args[0]);
        if (tool == null) {
            System.err.println("usage: <tool> <args>...; tools: " + String.join(", ", TOOLS.keySet().stream()
                    .sorted().toList()));
            System.exit(2);
        }
        tool.accept(Arrays.copyOfRange(args, 1, args.length));
    }
}
