// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Every mask selection and its defensive result are correct
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          MaskDenseSelectionProof.java MaskAllSelectionReceiverTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.MaskAllSelectionReceiverTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** The same exact primitive oracle runs under Maven/JUnit and standalone Java21. */
final class MaskAllSelectionReceiverTest {
    @Test void everyMaskAndDefensiveResultIsCorrect() {
        MaskDenseSelectionProof.main(new String[0]);
    }
}
