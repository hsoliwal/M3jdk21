/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Frozen corpus manifest: the inventory written once, re-read by every benchmark run so that runs with
 * different thread counts index the same files and the same byte prefix of each (lanes keep writing
 * while the benchmark runs).
 */
final class Manifest {
    static final String HEADER = "status\tcorpus\tlane\tpath\tfile\tkind\text\tbytes\tmtime\n";

    private Manifest() {
    }

    static void write(Path out, List<SourceFile> files) throws IOException {
        String rows = files.stream().map(f -> String.join("\t", f.status(), f.corpus(), f.lane(), f.path(),
                f.file().toString().replace('\\', '/'), f.kind(), f.ext(), Long.toString(f.bytes()),
                Long.toString(f.mtime()))).collect(Collectors.joining("\n", "", "\n"));
        Files.writeString(out, HEADER + rows, StandardCharsets.UTF_8);
    }

    static List<SourceFile> read(Path in) throws IOException {
        return Files.readAllLines(in, StandardCharsets.UTF_8).stream().skip(1).filter(l -> !l.isBlank())
                .map(l -> l.split("\t", -1)).map(c -> new SourceFile(c[1], c[2], c[3], Path.of(c[4]), c[6], c[5],
                        Long.parseLong(c[7]), Long.parseLong(c[8]), c[0])).toList();
    }
}
