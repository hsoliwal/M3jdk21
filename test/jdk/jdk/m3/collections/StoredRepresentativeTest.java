/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Stored representatives and bulk comparator aliases keep their contracts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          StoredRepresentativeContract.java StoredRepresentativeTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.StoredRepresentativeTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;

final class StoredRepresentativeTest {
    @Test
    void storedRepresentativeAndBulkComparatorAliases() {
        StoredRepresentativeContract.main(new String[0]);
    }
}
