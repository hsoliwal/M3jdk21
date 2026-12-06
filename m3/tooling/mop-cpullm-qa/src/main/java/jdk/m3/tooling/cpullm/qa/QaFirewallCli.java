// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Command line: {@code java --enable-preview -jar m3-cpullm-qa.jar <ledger|gate|rag|corpus|parity> ...}.
 *
 * <ul>
 * <li>{@code ledger [--self-test]}: {@code python cpu_claim_ledger.py} (JSON chunk list on stdin,
 *     one JSON claim per line).</li>
 * <li>{@code gate [--self-test] [--threshold X] [--min-coverage Y]}: {@code python cpu_answerability_gate.py}
 *     (JSON {@code {query, answer, evidence}} on stdin); the two options mirror the keyword
 *     arguments of {@code gate()}, which the Python command line does not expose.</li>
 * <li>{@code rag [--min-score X] [--conflict-tol Y]}: {@code synthesize(json.loads(stdin), ...)} printed as
 *     {@code json.dumps(result, ensure_ascii=False, sort_keys=True)} (the Python module has no command line;
 *     {@link ParityRunner#RAG_DRIVER} is its oracle driver).</li>
 * <li>{@code corpus} and {@code parity}: {@link ParityCorpus} and {@link ParityRunner}.</li>
 * </ul>
 * Output lines end with the platform line separator, as CPython's text-mode stdout writes them.
 * Exit status: 0 ok, 1 runtime error (CPython's uncaught exception), 2 usage error.
 */
public final class QaFirewallCli {
    private static final String USAGE = "usage: m3-cpullm-qa {ledger|gate|rag|corpus|parity} [options]";

    private QaFirewallCli() { }

    /**
     * Result of one in-process run.
     *
     * @param stdout bytes written to standard output
     * @param exitCode process exit status
     * @param error exception text, or empty
     */
    public record Result(byte[] stdout, int exitCode, String error) { }

    /**
     * Runs a subcommand and exits with its status.
     *
     * @param args subcommand and options
     * @throws IOException if standard input or the parity files cannot be read or written
     */
    public static void main(String[] args) throws IOException {
        if (args.length > 0 && ("corpus".equals(args[0]) || "parity".equals(args[0]))) {
            System.exit("corpus".equals(args[0]) ? ParityCorpus.main(args) : ParityRunner.main(args));
        }
        Result r = run(args, System.in.readAllBytes(), System.lineSeparator());
        System.out.write(r.stdout());
        System.out.flush();
        if (!r.error().isEmpty()) {
            PyIO.print(System.err, r.error());
        }
        System.exit(r.exitCode());
    }

    /**
     * Runs one tool in-process.
     *
     * @param args tool name and options
     * @param stdin standard input bytes
     * @param lineSeparator what {@code print} writes for {@code \n}
     * @return output, status and error text
     */
    public static Result run(String[] args, byte[] stdin, String lineSeparator) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            if (args.length == 0) {
                return new Result(new byte[0], 2, USAGE);
            }
            List<String> rest = Arrays.asList(args).subList(1, args.length);
            switch (args[0]) {
                case "ledger" -> ledger(rest, stdin, out, lineSeparator);
                case "gate" -> gate(rest, stdin, out, lineSeparator);
                case "rag" -> rag(rest, stdin, out, lineSeparator);
                default -> {
                    return new Result(new byte[0], 2, USAGE + "\nunknown command " + args[0]);
                }
            }
            return new Result(out.toByteArray(), 0, "");
        } catch (UsageError e) {
            return new Result(out.toByteArray(), 2, USAGE + "\n" + e.getMessage());
        } catch (RuntimeException | AssertionError e) {
            return new Result(out.toByteArray(), 1, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private static void ledger(List<String> args, byte[] stdin, ByteArrayOutputStream out, String sep) {
        if (args.contains("--self-test")) {
            print(out, ClaimLedger.selfTest(), sep);
            return;
        }
        Object data = PyJsonDecoder.loads(PyIO.stdinText(stdin));
        for (Map<String, Object> claim : ClaimLedger.extractClaims(PyObjects.iterate(data))) {
            print(out, PyJson.SORTED_UNICODE.dumps(claim), sep);
        }
    }

    private static void gate(List<String> args, byte[] stdin, ByteArrayOutputStream out, String sep) {
        if (args.contains("--self-test")) {
            print(out, AnswerabilityGate.selfTest(), sep);
            return;
        }
        double threshold = option(args, "--threshold", AnswerabilityGate.THRESHOLD);
        double minCoverage = option(args, "--min-coverage", AnswerabilityGate.MIN_COVERAGE);
        Object p = PyJsonDecoder.loads(PyIO.stdinText(stdin));
        Object query = PyObjects.item(p, "query");
        Object answer = PyObjects.item(p, "answer");
        Object evidence = PyObjects.item(p, "evidence");
        Map<String, Object> res = AnswerabilityGate.gate(PyObjects.asStr(query), PyObjects.asStr(answer),
                PyObjects.asStr(evidence), threshold, minCoverage);
        print(out, PyJson.SORTED_UNICODE.dumps(res), sep);
    }

    private static void rag(List<String> args, byte[] stdin, ByteArrayOutputStream out, String sep) {
        double minScore = option(args, "--min-score", MultidocSynthesizer.MIN_SCORE);
        double conflictTol = option(args, "--conflict-tol", MultidocSynthesizer.CONFLICT_TOL);
        Object spans = PyJsonDecoder.loads(PyIO.stdinText(stdin));
        Map<String, Object> res = MultidocSynthesizer.synthesize(PyObjects.iterate(spans), minScore, conflictTol);
        print(out, PyJson.SORTED_UNICODE.dumps(res), sep);
    }

    private static double option(List<String> args, String name, double fallback) {
        int at = args.indexOf(name);
        if (at < 0) {
            return fallback;
        }
        if (at + 1 >= args.size()) {
            throw new UsageError("option " + name + " needs a value");
        }
        try {
            return Double.parseDouble(args.get(at + 1));
        } catch (NumberFormatException e) {
            throw new UsageError("option " + name + ": not a number: " + args.get(at + 1));
        }
    }

    private static void print(ByteArrayOutputStream out, String line, String sep) {
        out.writeBytes(PyIO.printBytes(line, sep));
    }

    /** A command line error (exit status 2). */
    private static final class UsageError extends RuntimeException {
        private static final long serialVersionUID = 1L;

        UsageError(String message) {
            super(message);
        }
    }
}
