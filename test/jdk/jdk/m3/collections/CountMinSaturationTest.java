/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A saturated Count-Min count is not taken for an empty one, and the public methods are
 *          unchanged
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          CountMinSaturationSelfTest.java CountMinSaturationTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.CountMinSaturationTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import jdk.m3.collections.sketch.LongCountMinSketch;

/** Source-local Count-Min saturation and unchanged public contract bridge. */
class CountMinSaturationTest {
    @Test
    void originalOrdinaryMatrixBehavior() {
        CountMinSaturationSelfTest.main(new String[] {"ordinary"});
    }

    @Test
    void saturatedCountIsNotAnEmptySentinel() {
        CountMinSaturationSelfTest.main(new String[] {"saturation"});
        LongCountMinSketch sketch = new LongCountMinSketch(1, 1);
        assertEquals(0L, sketch.estimate(7L));
        assertEquals(Long.MAX_VALUE, sketch.add(7L, Long.MAX_VALUE));
        assertEquals(Long.MAX_VALUE, sketch.estimate(7L));
        assertEquals(Long.MAX_VALUE, sketch.add(7L, 0L));
        sketch.clear();
        assertEquals(0L, sketch.estimate(7L));
        assertThrows(IllegalArgumentException.class, () -> sketch.add(7L, -1L));
    }

    @Test
    void exactlyTheExistingPublicMethodSurface() {
        var signatures = Arrays.stream(LongCountMinSketch.class.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers())
                        || Modifier.isProtected(m.getModifiers()))
                .map(m -> m.getName() + "/" + m.getParameterCount())
                .sorted().toList();
        assertEquals(java.util.List.of("add/1", "add/2", "clear/0", "depth/0",
                "estimate/1", "forError/2", "merge/1", "payloadBytes/0",
                "totalCount/0", "width/0"), signatures);
        assertEquals(1, LongCountMinSketch.class.getDeclaredConstructors().length);
        assertTrue(Modifier.isPublic(LongCountMinSketch.class
                .getDeclaredConstructors()[0].getModifiers()));
    }
}
