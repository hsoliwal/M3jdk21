// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Command line: {@code transpile <in.pyast.json> <out.java> [--package p] [--report r.tsv]},
 * {@code program <out-dir> [--package p] <a.pyast.json>...} (modules transpiled together; one class and one
 * report per module), {@code rules} (catalogue TSV on stdout).
 */
public final class Py2JavaCli {
    private Py2JavaCli() { }

    /** Entry point. */
    public static void main(String[] args) throws IOException {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        if (args.length == 1 && args[0].equals("libm")) {
            out.println(jdk.m3.tooling.py2java.rt.Libm.platform().profile());
            return;
        }
        if (args.length == 1 && args[0].equals("rules")) {
            out.print(rulesTsv());
            return;
        }
        if (args.length >= 3 && args[0].equals("transpile")) {
            String pkg = "jdk.m3.tooling.py2java.generated";
            String report = null;
            for (int i = 3; i + 1 < args.length; i += 2) {
                if (args[i].equals("--package")) {
                    pkg = args[i + 1];
                } else if (args[i].equals("--report")) {
                    report = args[i + 1];
                }
            }
            String ast = Files.readString(Path.of(args[1]), StandardCharsets.UTF_8);
            Py2Java.Result r = Py2Java.transpile(ast, pkg);
            Files.write(Path.of(args[2]), r.java().getBytes(StandardCharsets.UTF_8));
            if (report != null) {
                Files.write(Path.of(report), reportTsv(r).getBytes(StandardCharsets.UTF_8));
            }
            out.println("class=" + r.className() + " passes=" + r.passes() + " rule_hits=" + r.report().totalHits()
                    + " distinct_rules=" + r.report().hits().size() + " residue=" + r.report().residues().size()
                    + " java_lines=" + r.java().split("\n", -1).length);
            return;
        }
        if (args.length >= 3 && args[0].equals("program")) {
            String pkg = "jdk.m3.tooling.py2java.generated";
            Path outDir = Path.of(args[1]);
            List<Path> asts = new ArrayList<>();
            for (int i = 2; i < args.length; i++) {
                if (args[i].equals("--package")) {
                    pkg = args[++i];
                } else {
                    asts.add(Path.of(args[i]));
                }
            }
            List<String> texts = new ArrayList<>();
            for (Path a : asts) {
                texts.add(Files.readString(a, StandardCharsets.UTF_8));
            }
            List<Py2Java.Result> rs = Py2Java.transpileProgram(texts, pkg);
            Files.createDirectories(outDir);
            for (Py2Java.Result r : rs) {
                Files.write(outDir.resolve(r.className() + ".java"), r.java().getBytes(StandardCharsets.UTF_8));
                Files.write(outDir.resolve(r.className() + ".report.tsv"), reportTsv(r).getBytes(StandardCharsets.UTF_8));
                out.println("class=" + r.className() + " passes=" + r.passes() + " rule_hits=" + r.report().totalHits()
                        + " distinct_rules=" + r.report().hits().size() + " residue=" + r.report().residues().size()
                        + " java_lines=" + r.java().split("\n", -1).length);
            }
            return;
        }
        System.err.println("usage: transpile <in.pyast.json> <out.java> [--package p] [--report r.tsv] | "
                + "program <out-dir> [--package p] <a.pyast.json>... | rules");
        System.exit(2);
    }

    /** @return the rule catalogue as TSV */
    static String rulesTsv() {
        StringBuilder b = new StringBuilder("rule_id\tpython_pattern\tjava_template\thelper\tcaveat\n");
        for (Rule r : Rule.values()) {
            b.append(String.join("\t", List.of(r.id(), r.python, r.java, r.helper, r.caveat))).append('\n');
        }
        return b.toString();
    }

    /** @return hits and residue rows as TSV */
    static String reportTsv(Py2Java.Result r) {
        List<String> rows = new ArrayList<>();
        rows.add("row\tid\tcount_or_line\tconstruct\tdetail");
        for (Map.Entry<String, Integer> e : r.report().hits().entrySet()) {
            rows.add("HIT\t" + e.getKey() + "\t" + e.getValue() + "\t-\t-");
        }
        for (Report.Residue x : r.report().residues()) {
            rows.add("RESIDUE\t" + x.kind() + "\t" + x.line() + ":" + x.col() + "\t" + x.construct() + "\t"
                    + x.detail().replace('\t', ' '));
        }
        return String.join("\n", rows) + "\n";
    }
}
