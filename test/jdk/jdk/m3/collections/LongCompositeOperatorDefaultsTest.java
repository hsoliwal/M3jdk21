// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Composite long collections check operator capabilities without changing their interfaces
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongCompositeOperatorDefaultsSelfTest.java LongCompositeOperatorDefaultsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.LongCompositeOperatorDefaultsTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Maven/JUnit entrypoint for the explicit collection-algebra contract oracle. */
final class LongCompositeOperatorDefaultsTest {
    @Test void checksOperatorCapabilitiesWithoutChangingCollectionInterfaces() {
        LongCompositeOperatorDefaultsSelfTest.main(new String[0]);
    }
}
