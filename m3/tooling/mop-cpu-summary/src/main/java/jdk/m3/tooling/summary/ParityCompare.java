// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.summary;

import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Parity oracle comparison: {@code parity <kind> <python.out> <java.out> <input-id> <config>} prints one TSV row
 * {@code id, config, kind, verdict, python_sha256, java_sha256, python_selection, java_selection, first_diff}.
 *
 * <p>Verdict {@code EQUAL} means byte-identical output after CRLF to LF; {@code EQUAL_SELECTION} means the
 * selection (indices, order, text) is identical but another byte differs ({@code first_diff} names the first
 * differing JSON path and the numeric delta); {@code DIFF} means the selection differs (first differing unit).
 */
final class ParityCompare {
    private ParityCompare() { }

    static int run(String[] args, PrintStream out) throws IOException, CliArgs.UsageError {
        if (args.length != 6) {
            throw new CliArgs.UsageError("parity <kind> <python.out> <java.out> <input-id> <config>");
        }
        String kind = args[1];
        String py = normalized(Path.of(args[2]));
        String java = normalized(Path.of(args[3]));
        List<String> pySel = selection(kind, py);
        List<String> javaSel = selection(kind, java);
        String verdict;
        String firstDiff = "-";
        if (py.equals(java)) {
            verdict = "EQUAL";
        } else if (pySel.equals(javaSel)) {
            verdict = "EQUAL_SELECTION";
            firstDiff = firstJsonDiff(py, java);
        } else {
            verdict = "DIFF";
            firstDiff = firstUnitDiff(pySel, javaSel);
        }
        PyIO.print(out, String.join("\t", args[4], args[5], kind, verdict, PyJson.sha256Hex(py),
                PyJson.sha256Hex(java), summarize(pySel), summarize(javaSel), clean(firstDiff)));
        return 0;
    }

    private static String normalized(Path p) throws IOException {
        return new String(Files.readAllBytes(p), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    /** @return per-unit {@code index:sha256(text)} keys of the selection (or the whole text for text outputs) */
    static List<String> selection(String kind, String output) {
        List<String> keys = new ArrayList<>();
        if (!output.startsWith("{") && !output.startsWith("[")) {
            keys.add("text:" + PyJson.sha256Hex(output));
            return keys;
        }
        Object json;
        try {
            json = MiniJson.parse(output);
        } catch (RuntimeException e) {
            keys.add("unparsable:" + PyJson.sha256Hex(output));
            return keys;
        }
        switch (kind) {
            case "final", "mix" -> ((List<?>) ((Map<?, ?>) json).get("selected")).forEach(r -> {
                Map<?, ?> row = (Map<?, ?>) r;
                keys.add(row.get("ordinal") + ":" + PyJson.sha256Hex(String.valueOf(row.get("text"))));
            });
            case "fractal" -> {
                Map<?, ?> m = (Map<?, ?>) json;
                ((List<?>) m.get("leaves")).forEach(r -> keys.add("leaf" + ((Map<?, ?>) r).get("index") + ":"
                        + ((Map<?, ?>) r).get("hash")));
                keys.add("summary:" + PyJson.sha256Hex(String.valueOf(m.get("summary"))));
            }
            case "boundaries" -> {
                List<?> units = (List<?>) ((List<?>) json).get(0);
                for (int i = 0; i < units.size(); i++) {
                    keys.add(i + ":" + PyJson.sha256Hex(String.valueOf(units.get(i))));
                }
            }
            default -> keys.add("json:" + PyJson.sha256Hex(output));
        }
        return keys;
    }

    private static String summarize(List<String> keys) {
        List<String> shown = keys.stream().map(k -> k.substring(0, Math.min(k.length(), k.indexOf(':') + 9)))
                .toList();
        return keys.size() + "[" + String.join(",", shown.subList(0, Math.min(40, shown.size())))
                + (shown.size() > 40 ? ",..." : "") + "]";
    }

    private static String firstUnitDiff(List<String> py, List<String> java) {
        for (int i = 0; i < Math.max(py.size(), java.size()); i++) {
            String a = i < py.size() ? py.get(i) : "<none>";
            String b = i < java.size() ? java.get(i) : "<none>";
            if (!a.equals(b)) {
                return "position " + i + ": python=" + a + " java=" + b;
            }
        }
        return "-";
    }

    private static String firstJsonDiff(String py, String java) {
        try {
            String d = diff("$", MiniJson.parse(py), MiniJson.parse(java));
            return d.isEmpty() ? "formatting-only" : d;
        } catch (RuntimeException e) {
            return "text";
        }
    }

    private static String diff(String path, Object a, Object b) {
        if (a instanceof Map<?, ?> ma && b instanceof Map<?, ?> mb) {
            for (Object key : ma.keySet()) {
                String d = diff(path + "." + key, ma.get(key), mb.get(key));
                if (!d.isEmpty()) {
                    return d;
                }
            }
            return ma.keySet().equals(mb.keySet()) ? "" : path + " (keys)";
        }
        if (a instanceof List<?> la && b instanceof List<?> lb) {
            for (int i = 0; i < Math.min(la.size(), lb.size()); i++) {
                String d = diff(path + "[" + i + "]", la.get(i), lb.get(i));
                if (!d.isEmpty()) {
                    return d;
                }
            }
            return la.size() == lb.size() ? "" : path + " (length)";
        }
        if (a instanceof BigDecimal da && b instanceof BigDecimal db) {
            if (da.compareTo(db) == 0) {
                return "";
            }
            BigDecimal delta = da.subtract(db).abs().round(new MathContext(3));
            return path + " python=" + da + " java=" + db + " absdiff=" + delta;
        }
        return Objects.equals(a, b) ? "" : path;
    }

    private static String clean(String s) {
        return s.replace('\t', ' ').replace('\n', ' ');
    }
}
