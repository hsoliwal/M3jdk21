/*******************************************************************************
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Apache License, Version 2.0, or (at your option) the Eclipse
 * Public License 2.0, which are available at
 * https://www.apache.org/licenses/LICENSE-2.0 and
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 *
 * Contributors:
 *     Hitesh Soliwal (Synexia) - initial API and implementation
 *******************************************************************************/

/*
 * @test
 * @summary The long Patricia trie keeps every installed public signature and refuses without
 *          mutation
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongPatriciaTrieCompatibilityTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.LongPatriciaTrieCompatibilityTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.*;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;

/** Checks the installed scaffold source signatures and unchanged refusal boundary. */
final class LongPatriciaTrieCompatibilityTest {
    @Test void installedScaffoldMethodsRemainSourceCompatibleAndRefuseWithoutMutation() {
        LongPatriciaTrie trie = new LongPatriciaTrie();
        assertTrue(trie.putKey(7L, 11L));
        assertThrows(NotYetReceived.class, () -> { long value = trie.put(7L, 99L); });
        assertThrows(NotYetReceived.class, () -> { long value = trie.remove(7L); });
        assertThrows(NotYetReceived.class, () -> { long value = trie.selectKey(7L); });
        assertEquals(11L, trie.getOrDefault(7L, -1L));
        assertEquals(1, trie.size());
        assertFalse(trie.putKey(7L, 19L));
        assertEquals(19L, trie.getOrDefault(7L, -1L));
        assertTrue(trie.removeKey(7L));
        assertFalse(trie.removeKey(7L));
        assertTrue(trie.isEmpty());
    }

    @Test void everyInstalledPublicSignatureAndHistoricalMetadataIsRetained() throws Exception {
        signature("scaffoldDescriptor", String.class);
        signature("put", long.class, long.class, long.class);
        signature("remove", long.class, long.class);
        signature("selectKey", long.class, long.class);
        signature("getOrDefault", long.class, long.class, long.class);
        signature("containsKey", boolean.class, long.class);
        signature("prefixCount", int.class, long.class, int.class);
        signature("firstKey", long.class);
        signature("lastKey", long.class);
        signature("size", int.class);
        signature("isEmpty", boolean.class);
        signature("clear", void.class);
        signature("putKey", boolean.class, long.class, long.class);
        signature("removeKey", boolean.class, long.class);
        assertNotNull(LongPatriciaTrie.class.getConstructor());
        assertEquals("M3LongPatriciaTrie|LONG_PATRICIA_TRIE|LONG|OCCUPIED,DELETED,LEAF|long[] keyLane;long[] valueLane;int[] bitIndexLane;int[] leftLane;int[] rightLane",
                LongPatriciaTrie.scaffoldDescriptor());
        assertEquals(1L, LongPatriciaTrie.STATE_OCCUPIED);
        assertEquals(2L, LongPatriciaTrie.STATE_DELETED);
        assertEquals(4L, LongPatriciaTrie.STATE_LEAF);
    }

    private static void signature(String name, Class<?> result, Class<?>... parameters) throws Exception {
        Method method = LongPatriciaTrie.class.getMethod(name, parameters);
        assertEquals(result, method.getReturnType(), name);
    }
}
