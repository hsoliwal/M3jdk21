// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A snapshot is not written into or read from a directory through a symbolic link
 *          or a Windows junction
 * @modules jdk.m3.llm
 * @run main SnapshotCodecLinkTest
 */

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

import jdk.m3.llm.projection.CellKey;
import jdk.m3.llm.projection.InventorySnapshot;
import jdk.m3.llm.projection.SnapshotCodec;
import jdk.m3.llm.projection.TextInventoryCell;

public class SnapshotCodecLinkTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory(Path.of("").toAbsolutePath(), "snapshot")
                .toRealPath();
        Path real = Files.createDirectory(root.resolve("real"));
        InventorySnapshot snapshot = new InventorySnapshot(List.of(new TextInventoryCell(
                new CellKey("space", "row", "family", "qualifier", 1), "some text")));
        Path link = link(root.resolve("linked"), real);
        try {
            refused(() -> SnapshotCodec.write(link, snapshot));
            try (Stream<Path> files = Files.list(real)) {
                if (files.findAny().isPresent()) {
                    throw new AssertionError("a snapshot was written through " + link);
                }
            }
            Path written = SnapshotCodec.write(real, snapshot);
            if (!SnapshotCodec.read(written).root().equals(snapshot.root())) {
                throw new AssertionError("plain path not read back: " + written);
            }
            refused(() -> SnapshotCodec.read(link.resolve(written.getFileName())));
        } finally {
            Files.delete(link);
        }
    }

    private static void refused(Callable<?> call) throws Exception {
        try {
            throw new AssertionError("accepted: " + call.call());
        } catch (IOException expected) {
            if (!"SYMLINK_REJECTED".equals(expected.getMessage())) {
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
