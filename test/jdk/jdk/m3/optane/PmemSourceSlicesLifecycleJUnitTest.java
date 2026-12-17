// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary An empty read also needs an open region
 * @requires (os.family == "linux") & (os.arch == "amd64" | os.arch == "x86_64")
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.io/jdk.m3.optane:+open
 * @compile --patch-module jdk.m3.io=${test.src} --add-reads jdk.m3.io=ALL-UNNAMED
 *          PmemSourceSlicesLifecycleJUnitTest.java
 * @run junit/othervm --patch-module jdk.m3.io=${test.classes} --add-reads jdk.m3.io=ALL-UNNAMED
 *          jdk.m3.optane.PmemSourceSlicesLifecycleJUnitTest
 */

package jdk.m3.optane;

import jdk.m3.optane.*;
import java.nio.file.*;
import java.security.MessageDigest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

//FLLDCIM: RELOCATE - donor https://github.com/hsoliwal/com.synexia/blob/5ecfe052562cdd1a7a6570068654c7f813fd0f47/m3-pmem-sdk/src/junit/java/test/PmemSourceSlicesLifecycleJUnitTest.java blob 6e1f6c5f9d4f; recipe m3/optane/recipe/pmem-source-image-20261106/relocate.py v3
final class PmemSourceSlicesLifecycleJUnitTest {
    @TempDir Path temporary;
    @Test void emptyReadStillRequiresAnOpenRegionLease() throws Exception {
        Path file = temporary.resolve("empty-image");
        Files.write(file, new byte[] {0});
        PmemRegion region = PmemSdk.open(file, 0, 1, PmemAccess.READ_ONLY, PmemBackend.POSIX);
        try {
            PmemSourceSlices sources = new PmemSourceSlices(region, new long[] {0}, new int[] {0},
                    MessageDigest.getInstance("SHA-256").digest(new byte[0]));
            assertArrayEquals(new byte[0], sources.readSealed(0));
            region.close();
            assertThrows(IllegalStateException.class, () -> sources.readSealed(0));
        } finally { region.close(); }
    }
}
