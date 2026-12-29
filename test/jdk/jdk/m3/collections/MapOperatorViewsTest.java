// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Map operator views keep an explicit collision policy and live default methods
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          MapOperatorViewsSelfTest.java MapOperatorViewsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.MapOperatorViewsTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

final class MapOperatorViewsTest {
    @Test void explicitMapCollisionPolicyAndLiveDefaultMethod() {
        MapOperatorViewsSelfTest.main(new String[0]);
    }
}
