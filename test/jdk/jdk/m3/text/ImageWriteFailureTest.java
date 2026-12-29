/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test id=interrupt
 * @summary An interrupted write of a shared lexicon image leaves no file, so the image can be
 *          written later, and a complete image is still never overwritten
 * @modules java.base/jdk.m3.precompute java.base/jdk.m3.text
 * @run main/othervm ImageWriteFailureTest interrupt
 */

/*
 * @test id=file-size
 * @summary A CPU tool image, a corpus manifest or a shared lexicon image whose write fails
 *          with EFBIG leaves no file, so it can be written later, and a complete file is still
 *          never overwritten
 * @comment Files.write cannot be interrupted, so a child process writes with a file size
 *          limit of 0, which HotSpot turns from SIGXFSZ into a failed write
 * @requires os.family != "windows"
 * @modules java.base/jdk.m3.precompute java.base/jdk.m3.text
 * @run main/othervm ImageWriteFailureTest file-size
 */

import java.io.IOException;
import java.net.URI;
import java.nio.channels.ClosedByInterruptException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;

import jdk.m3.precompute.CpuToolImage;
import jdk.m3.precompute.CpuToolImageCompiler;
import jdk.m3.text.M3CorpusSourceReceipt;
import jdk.m3.text.M3LanguageCorpusManifest;
import jdk.m3.text.SharedLexiconImage;

public class ImageWriteFailureTest {
    private static final String TSV = CpuToolImageCompiler.HEADER + "\n"
            + "M3_CPU_TOOL_DAG_V1\tmatch\tmatch\tsearch.literal\t\t"
            + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("aba".getBytes(StandardCharsets.UTF_8)) + "\n";
    private static final List<String> WORDS = List.of("alpha", "beta", "gamma");

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "interrupt" -> interrupt();
            case "file-size" -> fileSize();
            case "write" -> write(Arrays.copyOfRange(args, 1, args.length));
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    /** SharedLexiconImage.create writes through a FileChannel, which an interrupt closes. */
    private static void interrupt() throws Exception {
        Path directory = Files.createTempDirectory(Path.of("").toRealPath(), "lexicon");
        Path image = directory.resolve("words.m3lex");
        Thread.currentThread().interrupt();
        try {
            SharedLexiconImage.create(image, WORDS);
            throw new AssertionError("wrote a shared lexicon image while interrupted");
        } catch (ClosedByInterruptException expected) {
            check(Thread.interrupted(), "the interrupt is kept");
        }
        names(directory, List.of(), "after an interrupted shared lexicon image");
        lexiconWritten(image);
    }

    private static void fileSize() throws Exception {
        Path root = Files.createTempDirectory(Path.of("").toRealPath(), "write");

        Path tool = Files.createDirectory(root.resolve("tool"));
        Path plan = Files.writeString(root.resolve("plan.tsv"), TSV);
        Path image = tool.resolve("tool.m3cpu");
        limited("tool", plan.toString(), image.toString());
        names(tool, List.of(), "after a failed CPU tool image");
        cpuToolWritten(plan, image);

        Path corpus = Files.createDirectory(root.resolve("corpus"));
        limited("corpus", corpus.toString());
        names(corpus, List.of(), "after a failed corpus manifest");
        corpusWritten(corpus);

        Path lexicon = Files.createDirectory(root.resolve("lexicon"));
        limited("lexicon", lexicon.resolve("words.m3lex").toString());
        names(lexicon, List.of(), "after a failed shared lexicon image");
        lexiconWritten(lexicon.resolve("words.m3lex"));
    }

    /** Runs one write in a child process whose file size limit is 0; the write must fail. */
    private static void limited(String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of("sh", "-c", "ulimit -f 0 && exec \"$@\"",
                "sh", Path.of(System.getProperty("java.home"), "bin", "java").toString()));
        for (String property : List.of("test.vm.opts", "test.java.opts")) {
            String options = System.getProperty(property, "").trim();
            if (!options.isEmpty()) command.addAll(List.of(options.split("\\s+")));
        }
        command.addAll(List.of("-XX:-UsePerfData",
                "--add-exports", "java.base/jdk.m3.precompute=ALL-UNNAMED",
                "--add-exports", "java.base/jdk.m3.text=ALL-UNNAMED",
                "-cp", System.getProperty("java.class.path"),
                "ImageWriteFailureTest", "write"));
        command.addAll(List.of(args));
        Process child = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(child.getInputStream().readAllBytes());
        int exit = child.waitFor();
        System.out.print(output);
        check(exit == 0 && output.contains("write failed: "),
                "the " + args[0] + " write failed in the child, which exited with " + exit);
    }

    /** In the child: one write, which the file size limit makes fail. */
    private static void write(String[] args) throws Exception {
        try {
            switch (args[0]) {
                case "tool" -> CpuToolImageCompiler.main(new String[] {args[1], args[2]});
                case "corpus" -> manifest().writeNew(Path.of(args[1]));
                case "lexicon" -> SharedLexiconImage.create(Path.of(args[1]), WORDS);
                default -> throw new IllegalArgumentException(args[0]);
            }
        } catch (IOException expected) {
            System.out.println("write failed: " + expected);
            return;
        }
        throw new AssertionError("wrote " + args[0] + " beyond the file size limit");
    }

    private static void cpuToolWritten(Path plan, Path image) throws Exception {
        String[] args = {plan.toString(), image.toString()};
        CpuToolImageCompiler.main(args);
        names(image.getParent(), List.of("tool.m3cpu"), "after a CPU tool image");
        byte[] bytes = Files.readAllBytes(image);
        equal(CpuToolImageCompiler.compileTsv(TSV).sha256(), CpuToolImage.decode(bytes).sha256(),
                "the plan of the CPU tool image");
        refusedAgain("a CPU tool image", () -> CpuToolImageCompiler.main(args));
        check(Arrays.equals(bytes, Files.readAllBytes(image)), "the CPU tool image is kept");
        names(image.getParent(), List.of("tool.m3cpu"), "after a refused CPU tool image");
    }

    private static void corpusWritten(Path directory) throws Exception {
        M3LanguageCorpusManifest manifest = manifest();
        String name = "corpus-" + manifest.root() + ".m3corpus";
        Path written = manifest.writeNew(directory);
        equal(directory.resolve(name), written, "the corpus manifest path");
        equal(manifest.root(), M3LanguageCorpusManifest.read(written).root(),
                "the root of the corpus manifest");
        equal(written, manifest.writeNew(directory), "the path of the same manifest again");
        names(directory, List.of(name), "after a corpus manifest");
    }

    private static void lexiconWritten(Path image) throws Exception {
        SharedLexiconImage.create(image, WORDS);
        names(image.getParent(), List.of("words.m3lex"), "after a shared lexicon image");
        byte[] bytes = Files.readAllBytes(image);
        SharedLexiconImage opened = SharedLexiconImage.open(image);
        equal(WORDS.size(), opened.size(), "the records of the shared lexicon image");
        for (int i = 0; i < WORDS.size(); i++) {
            check(opened.recordEquals(i, WORDS.get(i)), "record " + i + " is " + WORDS.get(i));
        }
        refusedAgain("a shared lexicon image",
                () -> SharedLexiconImage.create(image, List.of("other")));
        check(Arrays.equals(bytes, Files.readAllBytes(image)),
                "the shared lexicon image is kept");
        names(image.getParent(), List.of("words.m3lex"), "after a refused shared lexicon image");
    }

    private static M3LanguageCorpusManifest manifest() {
        String hash = "0".repeat(64);
        return M3LanguageCorpusManifest.of(List.of(
                new M3LanguageCorpusManifest.Artifact(M3LanguageCorpusManifest.Plane.TRANSLATION,
                        "en", "corpus", "kind", "tokens", "normal", 0, 0, hash, hash,
                        new M3CorpusSourceReceipt("provider",
                                URI.create("https://example.org/corpus"), "r", "licence", hash),
                        "attribution", URI.create("https://example.org/rights"), 0, null)));
    }

    private interface Write {
        void run() throws Exception;
    }

    private static void refusedAgain(String what, Write write) throws Exception {
        try {
            write.run();
            throw new AssertionError("overwrote " + what);
        } catch (FileAlreadyExistsException expected) {
            System.out.println("refused to overwrite " + what + ": " + expected.getMessage());
        }
    }

    private static void names(Path directory, List<String> wanted, String when)
            throws Exception {
        try (Stream<Path> files = Files.list(directory)) {
            equal(wanted, files.map(file -> file.getFileName().toString()).sorted().toList(),
                    "the files " + when);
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
