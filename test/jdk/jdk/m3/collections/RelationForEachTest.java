/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Relation traversal keeps its contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open java.management jdk.management
 * @comment The helper reads the allocated bytes of a thread through com.sun.management
 * @compile --patch-module jdk.m3.collections=${test.src}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED,java.management,jdk.management
 *          ../../internal/m3/collections/RelationForEachSelfTest.java RelationForEachTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED,java.management,jdk.management
 *          jdk.m3.collections.RelationForEachTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.RelationForEachSelfTest;

/** Maven/Jupiter entry point for the standalone relation traversal contract oracle. */
final class RelationForEachTest {
    @Test void preservesRelationTraversalContracts() {
        RelationForEachSelfTest.main(new String[] {"contracts"});
    }
}
