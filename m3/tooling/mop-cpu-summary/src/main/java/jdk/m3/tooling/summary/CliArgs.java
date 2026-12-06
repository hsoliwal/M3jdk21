// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.summary;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Minimal {@code argparse} counterpart: one optional positional input, long options with unique-prefix
 * abbreviation and {@code --name=value}, short aliases ({@code -n 5}, {@code -n5}) and flags.
 */
final class CliArgs {
    /** Thrown for argparse-style usage errors (exit status 2). */
    static final class UsageError extends Exception {
        private static final long serialVersionUID = 1L;

        UsageError(String message) {
            super(message);
        }
    }

    private record Spec(String dest, boolean flag) { }

    private final Map<String, Spec> longNames = new LinkedHashMap<>();
    private final Map<String, Spec> shortNames = new HashMap<>();
    private final Map<String, String> values = new HashMap<>();
    private Optional<String> input = Optional.empty();

    CliArgs option(String dest, String... names) {
        return add(new Spec(dest, false), names);
    }

    CliArgs flag(String dest, String... names) {
        return add(new Spec(dest, true), names);
    }

    private CliArgs add(Spec spec, String... names) {
        for (String name : names) {
            (name.startsWith("--") ? longNames : shortNames).put(name, spec);
        }
        return this;
    }

    CliArgs parse(String[] args, int from) throws UsageError {
        List<String> rest = new ArrayList<>();
        boolean positionalOnly = false;
        for (int i = from; i < args.length; i++) {
            String a = args[i];
            if (positionalOnly || "-".equals(a) || !a.startsWith("-")) {
                rest.add(a);
            } else if ("--".equals(a)) {
                positionalOnly = true;
            } else {
                i = consume(args, i);
            }
        }
        if (rest.size() > 1) {
            throw new UsageError("unrecognized arguments: " + String.join(" ", rest.subList(1, rest.size())));
        }
        input = rest.stream().findFirst();
        return this;
    }

    private int consume(String[] args, int i) throws UsageError {
        String a = args[i];
        String name = a;
        String inline = null;
        if (a.startsWith("--") && a.contains("=")) {
            name = a.substring(0, a.indexOf('='));
            inline = a.substring(a.indexOf('=') + 1);
        } else if (!a.startsWith("--") && a.length() > 2) {
            name = a.substring(0, 2);
            inline = a.substring(2);
        }
        Spec spec = resolve(name);
        if (spec.flag()) {
            if (inline != null) {
                throw new UsageError("argument " + name + ": ignored explicit argument '" + inline + "'");
            }
            values.put(spec.dest(), "true");
            return i;
        }
        if (inline != null) {
            values.put(spec.dest(), inline);
            return i;
        }
        if (i + 1 >= args.length) {
            throw new UsageError("argument " + name + ": expected one argument");
        }
        values.put(spec.dest(), args[i + 1]);
        return i + 1;
    }

    private Spec resolve(String name) throws UsageError {
        Spec exact = name.startsWith("--") ? longNames.get(name) : shortNames.get(name);
        if (exact != null) {
            return exact;
        }
        if (name.startsWith("--")) {
            List<String> hits = longNames.keySet().stream().filter(n -> n.startsWith(name)).toList();
            if (hits.size() == 1) {
                return longNames.get(hits.get(0));
            }
            if (hits.size() > 1) {
                throw new UsageError("ambiguous option: " + name + " could match " + String.join(", ", hits));
            }
        }
        throw new UsageError("unrecognized arguments: " + name);
    }

    Optional<String> input() {
        return input;
    }

    boolean flag(String dest) {
        return values.containsKey(dest);
    }

    Optional<String> string(String dest) {
        return Optional.ofNullable(values.get(dest));
    }

    Optional<Integer> integer(String dest) throws UsageError {
        String v = values.get(dest);
        if (v == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Integer.parseInt(PyText.strip(v).replace("_", "")));
        } catch (NumberFormatException e) {
            throw new UsageError("argument --" + dest + ": invalid int value: '" + v + "'");
        }
    }

    Optional<Double> real(String dest) throws UsageError {
        String v = values.get(dest);
        if (v == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Double.parseDouble(PyText.strip(v)));
        } catch (NumberFormatException e) {
            throw new UsageError("argument --" + dest + ": invalid float value: '" + v + "'");
        }
    }
}
