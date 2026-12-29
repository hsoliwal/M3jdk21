// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Immutable offset views support the overridable named plus operator
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          M3ArrayOperatorDefaultsSelfTest.java M3ArrayOperatorDefaultsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.M3ArrayOperatorDefaultsTest
 */

package jdk.m3.arrays;

import org.junit.jupiter.api.Test;

final class M3ArrayOperatorDefaultsTest {
    @Test void immutableOffsetViewsSupportOverridableNamedPlus() {
        M3ArrayOperatorDefaultsSelfTest.main(new String[0]);
    }
}
