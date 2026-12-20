/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary removeIf of the array deque keeps its removal contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ArrayDequeRemoveIfContract.java ArrayDequeRemoveIfTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ArrayDequeRemoveIfTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Owning-module JUnit entry point for the standalone public-contract corpus. */
final class ArrayDequeRemoveIfTest {
    @Test void preservesRemovalContracts() throws Exception {
        ArrayDequeRemoveIfContract.run();
    }
}
