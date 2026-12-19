/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Names are found and reported the same way under every default locale
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 *          jdk.m3.paradigm/jdk.internal.m3.paradigm.contract
 * @run main/othervm -Duser.language=tr -Duser.country=TR DefaultLocaleNamesTest
 * @run main/othervm -Duser.language=en DefaultLocaleNamesTest
 */

import java.util.List;

import jdk.internal.m3.paradigm.context.ContextSkillInventory;
import jdk.internal.m3.paradigm.context.HierarchicalContextDag;
import jdk.internal.m3.paradigm.contract.IIOPParadigm;
import jdk.internal.m3.paradigm.contract.IOP_GENERATION_LAW;

public class DefaultLocaleNamesTest {
    public static void main(String[] args) {
        check(IIOPParadigm.byName("iop") instanceof IIOPParadigm.IOP, "iop");
        check(IIOPParadigm.byName("iap") == null, "iap");

        for (IOP_GENERATION_LAW.LLMForbidden forbidden
                : IOP_GENERATION_LAW.LLMForbidden.values()) {
            String operation = "please " + words(forbidden.name()) + " now";
            check(!IOP_GENERATION_LAW.isLLMOperationLegal(operation), operation);
        }
        check(IOP_GENERATION_LAW.isLLMOperationLegal("sing a song"), "sing a song");
        for (IOP_GENERATION_LAW.TemplateScope scope : IOP_GENERATION_LAW.TemplateScope.values()) {
            check(IOP_GENERATION_LAW.shouldUseTemplate(words(scope.name())), scope.name());
        }

        try {
            new HierarchicalContextDag(new ContextSkillInventory(List.of()), List.of())
                    .expand(" ", 1, 1);
            throw new AssertionError("a blank id was accepted");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().equals("DAG_DAGID_INVALID"), expected.getMessage());
        }
    }

    private static String words(String name) {
        return name.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
    }

    private static void check(boolean right, String what) {
        if (!right) throw new AssertionError(what);
    }
}
