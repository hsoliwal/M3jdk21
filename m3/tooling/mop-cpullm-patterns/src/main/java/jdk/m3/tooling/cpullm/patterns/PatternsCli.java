// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Command line.
 * <pre>
 * run &lt;job.json&gt;                                      one job, output bytes to stdout
 * self-test                                           the template compiler's __main__ self-test
 * parity &lt;manifest.tsv&gt; &lt;py-out&gt; &lt;java-out&gt; &lt;PARITY.tsv&gt; [threads]
 * </pre>
 */
public final class PatternsCli {
    private PatternsCli() { }

    /**
     * Entry point.
     *
     * @param args arguments
     * @throws IOException on I/O failure
     * @throws InterruptedException when interrupted
     */
    public static void main(String[] args) throws IOException, InterruptedException {
        PrintStream out = System.out;
        switch (args.length == 0 ? "" : args[0]) {
            case "run" -> {
                String text = new String(Files.readAllBytes(Path.of(args[1])), StandardCharsets.UTF_8);
                byte[] raw = PyValue.utf8SurrogatePass(JobRunner.run(PyJsonLoads.loads(text)));
                out.write(raw, 0, raw.length);
                out.flush();
            }
            case "self-test" -> {
                byte[] raw = (TemplateSelfTest.run() + System.lineSeparator()).getBytes(StandardCharsets.UTF_8);
                out.write(raw, 0, raw.length);
                out.flush();
            }
            case "parity" -> {
                int threads = args.length > 5 ? Integer.parseInt(args[5]) : Runtime.getRuntime().availableProcessors();
                int bad = ParityBatch.run(Path.of(args[1]), Path.of(args[2]), Path.of(args[3]), Path.of(args[4]), threads);
                System.exit(bad == 0 ? 0 : 1);
            }
            default -> {
                System.err.println("usage: run <job.json> | self-test | parity <manifest> <py-out> <java-out> "
                        + "<PARITY.tsv> [threads]");
                System.exit(2);
            }
        }
    }
}
