// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Mutation through filtered list cursors keeps its contract
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ../../internal/m3/collections/FilteredListMutationProof.java
 *          FilteredListMutationTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.FilteredListMutationTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.FilteredListMutationProof;

//FLLDCIM: RELOCATE - donor blob e024c1606276 at d5ad5090d87e; recipe m3/collections/qualification/census2-c2-20261106/relocate.py v1
final class FilteredListMutationTest {
    @Test void cursorMutationContract() {
        FilteredListMutationProof.main(new String[0]);
    }
}
