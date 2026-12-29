// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Residency state masks keep their Java index contract
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ResidencyStateMaskProof.java ResidencyStateMaskTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ResidencyStateMaskTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Existing M3JDK 21 JUnit contract lane; native parity has its own real JNI CI job. */
final class ResidencyStateMaskTest {
    @Test void deterministicJavaStateMaskAndIndexContract() {
        ResidencyStateMaskProof.main(new String[0]);
    }
}
