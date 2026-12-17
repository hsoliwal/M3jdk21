/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The semantic analysis starts: the module names the provider interface it looks up
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main/othervm SemanticProviderTest
 */

import jdk.internal.m3.paradigm.context.Semantic;
import jdk.internal.m3.paradigm.context.SemanticProvider;

public class SemanticProviderTest {
    public static void main(String[] args) {
        SemanticProvider provider = Semantic.provider();
        check(provider != null && provider == Semantic.reload(), "the built-in provider");
        check(Semantic.analyze("two words").tokens().size() == 2, "tokens");
        check(Semantic.distancePpm("same text", "same text") == 0, "same text");
        check(Semantic.distancePpm("red house", "blue sky") > 0, "other text");
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}
