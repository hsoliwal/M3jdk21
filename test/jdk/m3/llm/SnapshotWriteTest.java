/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A snapshot write that is interrupted leaves no partial file, so the same snapshot can
 *          be written later
 * @modules jdk.m3.llm/jdk.m3.llm.projection
 * @run main SnapshotWriteTest
 */

import java.nio.channels.ClosedByInterruptException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import jdk.m3.llm.projection.CellKey;
import jdk.m3.llm.projection.InventorySnapshot;
import jdk.m3.llm.projection.SnapshotCodec;
import jdk.m3.llm.projection.TextInventoryCell;

public class SnapshotWriteTest {
    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory(Path.of("").toRealPath(), "snapshot");
        InventorySnapshot snapshot = new InventorySnapshot(List.of(new TextInventoryCell(
                new CellKey("space", "row", "family", "qualifier", 1), "some text")));

        Thread.currentThread().interrupt();
        try {
            SnapshotCodec.write(directory, snapshot);
            throw new AssertionError("wrote while interrupted");
        } catch (ClosedByInterruptException expected) {
            if (!Thread.interrupted()) throw new AssertionError("interrupt was lost");
        }
        equal(List.of(), names(directory));

        Path written = SnapshotCodec.write(directory, snapshot);
        equal(directory.resolve(snapshot.root() + ".sesi"), written);
        equal(snapshot.root(), SnapshotCodec.read(written).root());
        equal(written, SnapshotCodec.write(directory, snapshot));
        equal(List.of(written.getFileName().toString()), names(directory));
    }

    private static List<String> names(Path directory) throws Exception {
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).toList();
        }
    }

    private static void equal(Object wanted, Object got) {
        if (!wanted.equals(got)) throw new AssertionError("wanted " + wanted + ", got " + got);
    }
}
