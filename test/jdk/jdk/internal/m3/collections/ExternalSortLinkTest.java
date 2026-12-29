/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary An external sort refuses an input or a workspace through a symbolic link or a
 *          Windows junction
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @run main ExternalSortLinkTest
 */

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import jdk.internal.m3.collections.ExternalLongPairSort;
import jdk.internal.m3.collections.ExternalSortOptions;

public class ExternalSortLinkTest {
    private static final ExternalSortOptions OPTIONS = new ExternalSortOptions(16, 2, 4096,
            1000, 1 << 20, 1 << 20, false, ExternalSortOptions.Selector.HEAP);

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory(Path.of("").toAbsolutePath(), "sort").toRealPath();
        Path real = Files.createDirectory(root.resolve("real"));
        Path input = real.resolve("pairs.bin");
        try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(input))) {
            for (long key : new long[] {3, 1, 2}) {
                out.writeLong(key);
                out.writeLong(-key);
            }
        }
        var sorted = ExternalLongPairSort.sort(input, root.resolve("plain"), OPTIONS, () -> false);
        if (sorted.records() != 3) {
            throw new AssertionError("plain path not sorted: " + sorted);
        }
        Path link = link(root.resolve("linked"), real);
        try {
            refused(link.resolve("pairs.bin"), root.resolve("work-a"));
            refused(input, link.resolve("work-b"));
            if (Files.exists(real.resolve("work-b"))) {
                throw new AssertionError("a workspace was made through " + link);
            }
        } finally {
            Files.delete(link);
        }
    }

    private static void refused(Path input, Path workspace) throws Exception {
        try {
            ExternalLongPairSort.sort(input, workspace, OPTIONS, () -> false);
            throw new AssertionError("sorted " + input + " into " + workspace);
        } catch (IOException expected) {
            if (!"symlink path refused".equals(expected.getMessage())) {
                throw expected;
            }
        }
    }

    /** A junction on Windows, which is no symbolic link, and a symbolic link elsewhere. */
    static Path link(Path link, Path target) throws Exception {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            return Files.createSymbolicLink(link, target);
        }
        Process mklink = new ProcessBuilder("cmd", "/c", "mklink", "/J",
                link.toString(), target.toString()).redirectErrorStream(true).start();
        String output = new String(mklink.getInputStream().readAllBytes());
        if (mklink.waitFor() != 0 || !Files.isDirectory(link) || Files.isSymbolicLink(link)) {
            throw new AssertionError("no junction: " + output);
        }
        return link;
    }
}
