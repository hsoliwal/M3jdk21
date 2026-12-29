// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Direct index mask position pages agree with a bit oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexMaskPositionPageProof.java IndexMaskPositionPageTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexMaskPositionPageTest
 */

package jdk.m3.collections;
import org.junit.jupiter.api.Test;
/** Real product JUnit invocation of deterministic independent Java oracle. */
public final class IndexMaskPositionPageTest {
    @Test void directPositionPageMatchesBitOracle() throws Exception {
        IndexMaskPositionPageProof.main(new String[0]);
    }
}
