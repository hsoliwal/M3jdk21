/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Two steps of an expanded graph never share one id
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main DagStepNamesTest
 */

import java.util.List;
import java.util.Set;

import jdk.internal.m3.paradigm.context.ContextSkillInventory;
import jdk.internal.m3.paradigm.context.ContextSkillInventory.Skill;
import jdk.internal.m3.paradigm.context.HierarchicalContextDag;
import jdk.internal.m3.paradigm.context.HierarchicalContextDag.Dag;
import jdk.internal.m3.paradigm.context.HierarchicalContextDag.Node;
import jdk.internal.m3.paradigm.context.HierarchicalContextDag.Plan;
import jdk.internal.m3.paradigm.context.HierarchicalContextDag.Step;

public class DagStepNamesTest {
    public static void main(String[] args) {
        Plan plan = expand(Node.dag("a", "left", Set.of()), Node.skill("c", "run", Set.of("a")));
        equal(List.of("top.a.b.c", "top.c"), plan.steps().stream().map(Step::id).toList());

        try {
            // "a" + "b.c" and "a.b" + "c"
            plan = expand(Node.dag("a", "left", Set.of()), Node.dag("a.b", "right", Set.of()));
            throw new AssertionError("one id for two steps: " + plan.steps());
        } catch (IllegalArgumentException expected) {
            equal("DAG_DUPLICATE_STEP:top.a.b.c", expected.getMessage());
        }
    }

    private static Plan expand(Node... nodes) {
        Skill run = new Skill("run", "run", "direct:run", Set.of("run"), 10_000, 1, 1,
                0, 1_000_000, 1024, 10_000, 1, true, true);
        return new HierarchicalContextDag(new ContextSkillInventory(List.of(run)), List.of(
                new Dag("left", Set.of(), List.of(Node.skill("b.c", "run", Set.of()))),
                new Dag("right", Set.of(), List.of(Node.skill("c", "run", Set.of()))),
                new Dag("top", Set.of(), List.of(nodes)))).expand("top", 8, 8);
    }

    private static void equal(Object wanted, Object got) {
        if (!wanted.equals(got)) throw new AssertionError("wanted " + wanted + ", got " + got);
    }
}
