/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test id=interrupt
 * @summary An interrupted write of a pool image leaves no file, so the pool can be written
 *          later, and a complete pool image is still never overwritten
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 *          jdk.m3.collections/jdk.internal.m3.collections.mat
 * @run main/othervm PoolAndSortWriteFailureTest interrupt
 */

/*
 * @test id=file-size
 * @summary An external sort whose completion manifest fails to write with EFBIG leaves no
 *          manifest, so the sort can be resumed later
 * @comment Files.writeString cannot be interrupted, so a child process resumes the sort with a
 *          file size limit of 0, which HotSpot turns from SIGXFSZ into a failed write
 * @requires os.family != "windows"
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 *          jdk.m3.collections/jdk.internal.m3.collections.mat
 * @run main/othervm PoolAndSortWriteFailureTest file-size
 */

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedByInterruptException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import jdk.internal.m3.collections.ExternalLongPairSort;
import jdk.internal.m3.collections.ExternalSortOptions;
import jdk.internal.m3.collections.mat.Codecs;
import jdk.internal.m3.collections.mat.Limits;
import jdk.internal.m3.collections.mat.Pool;
import jdk.internal.m3.collections.mat.PoolImage;

public class PoolAndSortWriteFailureTest {
    private static final ExternalSortOptions OPTIONS = new ExternalSortOptions(2, 2, 256, 1000,
            1 << 20, 1 << 20, false, ExternalSortOptions.Selector.HEAP);

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "interrupt" -> interrupt();
            case "file-size" -> fileSize();
            case "resume" -> resume(Path.of(args[1]), Path.of(args[2]));
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    /** PoolImage.writeNew writes through a FileChannel, which an interrupt closes. */
    private static void interrupt() throws Exception {
        Path directory = Files.createTempDirectory(Path.of("").toRealPath(), "pool");
        Pool<Integer> pool = Pool.builder(Codecs.INT).add(3).add(1).add(2).build();
        Path image = directory.resolve("ints.pool");
        Thread.currentThread().interrupt();
        try {
            PoolImage.writeNew(image, pool);
            throw new AssertionError("wrote a pool image while interrupted");
        } catch (ClosedByInterruptException expected) {
            check(Thread.interrupted(), "the interrupt is kept");
        }
        equal(List.of(), names(directory), "the files after an interrupted pool image");

        PoolImage.writeNew(image, pool);
        equal(List.of("ints.pool"), names(directory), "the files after a pool image");
        byte[] bytes = Files.readAllBytes(image);
        Pool<Integer> read = PoolImage.read(image, Codecs.INT, Limits.DEFAULT);
        equal(pool.size(), read.size(), "the values of the pool image");
        for (int id = 0; id < pool.size(); id++) {
            equal(pool.value(id), read.value(id), "value " + id + " of the pool image");
        }
        try {
            PoolImage.writeNew(image, Pool.builder(Codecs.INT).add(7).build());
            throw new AssertionError("overwrote a pool image");
        } catch (FileAlreadyExistsException expected) {
            System.out.println("refused to overwrite a pool image: " + expected.getMessage());
        }
        check(Arrays.equals(bytes, Files.readAllBytes(image)), "the pool image is kept");
        equal(List.of("ints.pool"), names(directory), "the files after a refused pool image");
    }

    private static void fileSize() throws Exception {
        Path root = Files.createTempDirectory(Path.of("").toRealPath(), "sort");
        long[] keys = {5, 3, 9, 3, 1};
        ByteBuffer pairs = ByteBuffer.allocate(keys.length * 16);
        for (int i = 0; i < keys.length; i++) pairs.putLong(keys[i]).putLong(i);
        Path input = Files.write(root.resolve("pairs.bin"), pairs.array());

        // The last cancellation check comes just before COMPLETED is written.
        long[] checks = new long[1];
        ExternalLongPairSort.Result reference = ExternalLongPairSort.sort(input,
                root.resolve("reference"), OPTIONS, () -> ++checks[0] < 0);
        long last = checks[0];
        Path workspace = root.resolve("cut");
        long[] seen = new long[1];
        try {
            ExternalLongPairSort.sort(input, workspace, OPTIONS, () -> ++seen[0] == last);
            throw new AssertionError("a cancelled sort completed");
        } catch (InterruptedIOException expected) {
            System.out.println("cancelled before COMPLETED: " + expected.getMessage());
        }
        check(!names(workspace).contains("COMPLETED"), "the cancelled sort has no COMPLETED");

        limited(input, workspace);
        List<String> left = names(workspace);
        check(!left.contains("COMPLETED"), "no partial COMPLETED is left: " + left);
        check(left.stream().noneMatch(name -> name.endsWith(".part")), "no part file: " + left);

        ExternalLongPairSort.Result resumed = ExternalLongPairSort.resume(input, workspace,
                OPTIONS, () -> false);
        equal(workspace, resumed.run().getParent(), "the workspace of the resumed sort");
        equal(List.of(reference.records(), reference.sha256(), reference.runBytes(),
                        reference.mergeRounds()),
                List.of(resumed.records(), resumed.sha256(), resumed.runBytes(),
                        resumed.mergeRounds()),
                "the resumed sort");
        List<String> sorted = new ArrayList<>();
        ExternalLongPairSort.visit(resumed, false,
                (key, payload) -> sorted.add(key + ":" + payload));
        equal(List.of("1:4", "3:1", "3:3", "5:0", "9:2"), sorted, "the sorted pairs");
        equal(resumed, ExternalLongPairSort.resume(input, workspace, OPTIONS, () -> false),
                "a second resume");
    }

    /** Resumes the sort in a child process whose file size limit is 0; it must fail. */
    private static void limited(Path input, Path workspace) throws Exception {
        List<String> command = new ArrayList<>(List.of("sh", "-c", "ulimit -f 0 && exec \"$@\"",
                "sh", Path.of(System.getProperty("java.home"), "bin", "java").toString()));
        for (String property : List.of("test.vm.opts", "test.java.opts")) {
            String options = System.getProperty(property, "").trim();
            if (!options.isEmpty()) command.addAll(List.of(options.split("\\s+")));
        }
        command.addAll(List.of("-XX:-UsePerfData",
                "--add-exports", "jdk.m3.collections/jdk.internal.m3.collections=ALL-UNNAMED",
                "--add-exports", "jdk.m3.collections/jdk.internal.m3.collections.mat=ALL-UNNAMED",
                "-cp", System.getProperty("java.class.path"),
                "PoolAndSortWriteFailureTest", "resume", input.toString(), workspace.toString()));
        Process child = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(child.getInputStream().readAllBytes());
        int exit = child.waitFor();
        System.out.print(output);
        check(exit == 0 && output.contains("resume failed: "),
                "the resume failed in the child, which exited with " + exit);
    }

    /** In the child: the resume, whose only write is COMPLETED, which the limit makes fail. */
    private static void resume(Path input, Path workspace) throws Exception {
        try {
            ExternalLongPairSort.resume(input, workspace, OPTIONS, () -> false);
        } catch (IOException expected) {
            System.out.println("resume failed: " + expected);
            return;
        }
        throw new AssertionError("wrote COMPLETED beyond the file size limit");
    }

    private static List<String> names(Path directory) throws Exception {
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    private static void equal(Object wanted, Object got, String what) {
        if (!wanted.equals(got)) {
            throw new AssertionError(what + ": wanted " + wanted + ", got " + got);
        }
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError("failed: " + what);
    }
}
