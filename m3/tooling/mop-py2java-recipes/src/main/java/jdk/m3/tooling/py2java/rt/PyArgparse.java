// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code argparse.ArgumentParser} for command lines of the translated tools: positionals ({@code nargs} None,
 * {@code ?}, {@code *}, {@code +}), optionals with long/short names, {@code --x=v}, {@code -nV}, unique long-option
 * prefixes (allow_abbrev), {@code --} separator, {@code store_true/store_false/store_const/append/count}, {@code type}
 * ({@code int}, {@code float}, {@code str}; string defaults are converted like argparse does), {@code choices},
 * {@code required}, {@code dest}. Usage errors print to stderr and exit with status 2 (argparse's contract);
 * {@code -h} prints a short usage and exits 0 (help text is not byte-exact with CPython).
 */
public final class PyArgparse {
    private final String prog;
    private final List<Arg> args = new ArrayList<>();

    private static final class Arg {
        final List<String> names;
        final Map<String, Object> opts;
        final String dest;
        final boolean positional;

        Arg(List<String> names, Map<String, Object> opts) {
            this.names = names;
            this.opts = opts;
            this.positional = !names.get(0).startsWith("-");
            String d = (String) opts.get("dest");
            if (d == null) {
                String best = names.get(0);
                for (String n : names) {
                    if (n.startsWith("--")) {
                        best = n;
                        break;
                    }
                }
                d = best.replaceFirst("^-+", "").replace('-', '_');
            }
            this.dest = d;
        }

        String action() {
            return (String) opts.getOrDefault("action", "store");
        }

        Object nargs() {
            return opts.get("nargs");
        }

        boolean takesValue() {
            return switch (action()) {
                case "store_true", "store_false", "store_const", "count", "help" -> false;
                default -> true;
            };
        }
    }

    /** The parse result: {@code args.<dest>}. */
    public static final class Namespace implements PyObject {
        private final Map<String, Object> values = new LinkedHashMap<>();

        /** @return {@code getattr(ns, dest)} */
        public Object get(String dest) {
            if (!values.containsKey(dest)) {
                throw PyError.of("AttributeError", "'Namespace' object has no attribute '" + dest + "'");
            }
            return values.get(dest);
        }

        @Override public String pyRepr() {
            StringBuilder b = new StringBuilder("Namespace(");
            String sep = "";
            for (Map.Entry<String, Object> e : values.entrySet()) {
                b.append(sep).append(e.getKey()).append('=').append(Py.repr(e.getValue()));
                sep = ", ";
            }
            return b.append(')').toString();
        }

        @Override public String pyTypeName() {
            return "Namespace";
        }
    }

    /** {@code argparse.ArgumentParser()} (prog = the script name, as argparse derives it from sys.argv[0]). */
    public PyArgparse() {
        String script = PySys.argv().get(0);
        this.prog = script.replaceAll(".*[/\\\\]", "");
    }

    /** {@code parser.add_argument(*names, **opts)}. */
    public void add(List<String> names, Map<String, Object> opts) {
        args.add(new Arg(names, opts));
    }

    private PyError fail(String message) {
        System.out.flush();
        System.err.println("usage: " + prog + " [-h] ...");
        System.err.println(prog + ": error: " + message);
        return PyError.of("SystemExit", "2");
    }

    private Object convert(Arg a, String raw) {
        Object type = a.opts.get("type");
        Object v;
        try {
            v = type == null || "str".equals(type) ? raw : "int".equals(type) ? (Object) PyNum.parseInt(raw)
                    : "float".equals(type) ? (Object) PyNum.parseFloat(raw) : "Path".equals(type) ? PyIO.path(raw) : raw;
        } catch (PyError e) {
            throw fail("argument " + String.join("/", a.names) + ": invalid " + type + " value: " + PyStr.repr(raw));
        }
        Object choices = a.opts.get("choices");
        if (choices instanceof List<?> cs && cs.stream().noneMatch(c -> Py.eq(c, v))) {
            throw fail("argument " + String.join("/", a.names) + ": invalid choice: " + Py.repr(v));
        }
        return v;
    }

    private Arg optional(String token) {
        for (Arg a : args) {
            if (!a.positional && a.names.contains(token)) {
                return a;
            }
        }
        if (token.startsWith("--")) {
            Arg found = null;
            for (Arg a : args) {
                for (String n : a.names) {
                    if (!a.positional && n.startsWith("--") && n.startsWith(token)) {
                        if (found != null && found != a) {
                            throw fail("ambiguous option: " + token);
                        }
                        found = a;
                    }
                }
            }
            return found;
        }
        return null;
    }

    private boolean looksLikeOption(String s) {
        return s.startsWith("-") && !s.equals("-") && !s.matches("-\\d+(\\.\\d*)?|-\\.\\d+");
    }

    /** @return {@code parser.parse_args(argv)} ({@code null}: {@code sys.argv[1:]}) */
    public Namespace parse(List<String> argv) {
        List<String> tokens = argv == null ? PySys.argv().subList(1, PySys.argv().size()) : argv;
        Namespace ns = new Namespace();
        for (Arg a : args) {
            Object dflt = a.opts.containsKey("default") ? a.opts.get("default")
                    : "store_true".equals(a.action()) ? Boolean.FALSE : "store_false".equals(a.action()) ? Boolean.TRUE
                    : null;
            if (dflt instanceof String s && a.takesValue() && a.opts.containsKey("type")) {
                dflt = convert(a, s);
            }
            ns.values.put(a.dest, dflt);
        }
        List<String> positionals = new ArrayList<>();
        boolean onlyPositional = false;
        java.util.Set<Arg> seen = new java.util.HashSet<>();
        for (int i = 0; i < tokens.size(); i++) {
            String t = tokens.get(i);
            if (onlyPositional || !looksLikeOption(t)) {
                positionals.add(t);
                continue;
            }
            if (t.equals("--")) {
                onlyPositional = true;
                continue;
            }
            if (t.equals("-h") || t.equals("--help")) {
                PySys.print("usage: " + prog + " [-h] ...");
                throw PyError.of("SystemExit", "0");
            }
            String name = t;
            String attached = null;
            int eq = t.indexOf('=');
            if (t.startsWith("--") && eq > 0) {
                name = t.substring(0, eq);
                attached = t.substring(eq + 1);
            }
            Arg a = optional(name);
            if (a == null && !t.startsWith("--") && t.length() > 2) {
                a = optional(t.substring(0, 2));
                attached = a == null ? null : t.substring(2);
            }
            if (a == null) {
                throw fail("unrecognized arguments: " + t);
            }
            seen.add(a);
            switch (a.action()) {
                case "store_true" -> ns.values.put(a.dest, Boolean.TRUE);
                case "store_false" -> ns.values.put(a.dest, Boolean.FALSE);
                case "store_const" -> ns.values.put(a.dest, a.opts.get("const"));
                case "count" -> ns.values.put(a.dest, (ns.values.get(a.dest) == null ? 0L : (Long) ns.values.get(a.dest)) + 1);
                default -> {
                    String raw = attached;
                    if (raw == null && "?".equals(a.nargs())) {
                        if (i + 1 < tokens.size() && !looksLikeOption(tokens.get(i + 1))) {
                            raw = tokens.get(++i);
                        } else {
                            ns.values.put(a.dest, a.opts.get("const"));
                            continue;
                        }
                    }
                    if (raw == null) {
                        if (i + 1 >= tokens.size() || looksLikeOption(tokens.get(i + 1))) {
                            throw fail("argument " + String.join("/", a.names) + ": expected one argument");
                        }
                        raw = tokens.get(++i);
                    }
                    Object v = convert(a, raw);
                    if ("append".equals(a.action())) {
                        Object cur = ns.values.get(a.dest);
                        List<Object> l = cur instanceof List<?> ? new ArrayList<>((List<?>) cur) : new ArrayList<>();
                        l.add(v);
                        ns.values.put(a.dest, l);
                    } else {
                        ns.values.put(a.dest, v);
                    }
                }
            }
        }
        int p = 0;
        for (Arg a : args) {
            if (!a.positional) {
                if (Boolean.TRUE.equals(a.opts.get("required")) && !seen.contains(a)) {
                    throw fail("the following arguments are required: " + String.join("/", a.names));
                }
                continue;
            }
            Object nargs = a.nargs();
            if ("?".equals(nargs)) {
                if (p < positionals.size()) {
                    ns.values.put(a.dest, convert(a, positionals.get(p++)));
                }
            } else if ("*".equals(nargs) || "+".equals(nargs)) {
                List<Object> rest = new ArrayList<>();
                while (p < positionals.size()) {
                    rest.add(convert(a, positionals.get(p++)));
                }
                if ("+".equals(nargs) && rest.isEmpty()) {
                    throw fail("the following arguments are required: " + a.dest);
                }
                ns.values.put(a.dest, rest);
            } else {
                if (p >= positionals.size()) {
                    throw fail("the following arguments are required: " + a.dest);
                }
                ns.values.put(a.dest, convert(a, positionals.get(p++)));
            }
        }
        if (p < positionals.size()) {
            throw fail("unrecognized arguments: " + String.join(" ", positionals.subList(p, positionals.size())));
        }
        return ns;
    }
}
