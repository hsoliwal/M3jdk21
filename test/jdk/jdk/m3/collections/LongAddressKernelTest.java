// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Direct and batch long address kernels agree and check allocation first
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongAddressKernelPreflightContract.java LongAddressKernelSelfTest.java
 *          LongAddressKernelTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongAddressKernelTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

final class LongAddressKernelTest {
    @Test
    void directAddressAndBatchParity() {
        LongAddressKernelSelfTest.run();
    }

    @Test
    void failClosedAllocationPreflight() {
        LongAddressKernelPreflightContract.main(new String[0]);
    }
}
