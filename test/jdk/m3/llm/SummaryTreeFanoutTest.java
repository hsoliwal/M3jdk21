/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A summary tree whose candidate texts do not fit into one prompt joins fewer of them at a
 *          time, instead of failing after all the leaf calls
 * @modules jdk.m3.llm/jdk.m3.llm.chrome
 *          jdk.m3.llm/jdk.m3.llm.chrome.aix
 * @run main SummaryTreeFanoutTest
 */

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jdk.m3.llm.chrome.ChromeMlRunner;
import jdk.m3.llm.chrome.ChromeMlRunnerResult;
import jdk.m3.llm.chrome.aix.AiXChromeMlMultipass;
import jdk.m3.llm.chrome.aix.AiXChromeMlMultipass.Candidate;
import jdk.m3.llm.chrome.aix.AiXChromeMlMultipass.Config;
import jdk.m3.llm.chrome.aix.AiXMechanicalPlan;
import jdk.m3.llm.chrome.aix.AiXSourceSnapshot;

public class SummaryTreeFanoutTest {
    public static void main(String[] args) throws Exception {
        Path source = Path.of("source.txt");
        AiXMechanicalPlan.Plan plan = plan(source, 17);

        // Short texts: all eight neighbours are joined, 17 -> 3 -> 1.
        equal(List.of(17, 3, 1), levels(plan, new Config(8, 256, 2048), 20));
        // Eight texts that just fit into one prompt of 16,384 characters are not divided.
        equal(List.of(17, 3, 1), levels(plan, new Config(8, 256, 2048), 1880));
        equal(List.of(8, 1), levels(plan(source, 8), new Config(8, 256, 2048), 1880));
        // The longest texts: seven fit into it, eight do not.
        equal(List.of(8, 2, 1), levels(plan(source, 8), new Config(8, 256, 2048), 2048));
        equal(List.of(17, 3, 1), levels(plan, new Config(8, 256, 2048), 2048));
        equal(List.of(17, 3, 1), levels(plan, Config.defaults(), 2048));
        equal(List.of(17, 9, 5, 3, 2, 1), levels(plan, new Config(2, 256, 2048), 2048));
    }

    private static AiXMechanicalPlan.Plan plan(Path source, int chunks) throws Exception {
        Files.writeString(source, "x".repeat(256 * chunks));
        return AiXMechanicalPlan.build(
                AiXSourceSnapshot.read(source), new AiXMechanicalPlan.Limits(256, 256));
    }

    private static List<Integer> levels(AiXMechanicalPlan.Plan plan, Config config, int chars)
            throws Exception {
        ChromeMlRunner runner = (request, sink) ->
                new ChromeMlRunnerResult("s".repeat(chars), 1, "", "");
        AiXChromeMlMultipass.Result result = AiXChromeMlMultipass.run(plan, runner, config);
        Set<String> children = new HashSet<>();
        for (Candidate candidate : result.candidates()) {
            if (candidate.childIds().size() > config.fanout()) {
                throw new AssertionError("too many children: " + candidate.childIds().size());
            }
            for (String child : candidate.childIds()) {
                if (!children.add(child)) throw new AssertionError("joined twice: " + child);
            }
        }
        equal(result.candidates().size() - 1, children.size());
        int depth = result.candidates().getLast().level();
        return java.util.stream.IntStream.rangeClosed(0, depth).mapToObj(level ->
                (int) result.candidates().stream().filter(c -> c.level() == level).count())
                .toList();
    }

    private static void equal(Object wanted, Object got) {
        if (!wanted.equals(got)) throw new AssertionError("wanted " + wanted + ", got " + got);
    }
}
