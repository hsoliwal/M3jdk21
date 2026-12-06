// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Python exception raised by translated code: {@link #type()} is the Python class name, {@link #mro()}
 * its class chain (user classes declare their bases at the raise site), {@link #str()} is {@code str(e)}.
 * {@link #matches} implements {@code except T:} including the builtin hierarchy.
 */
public final class PyError extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private static final Map<String, String> BUILTIN_BASES = Map.ofEntries(
            Map.entry("Exception", "BaseException"), Map.entry("SystemExit", "BaseException"),
            Map.entry("KeyboardInterrupt", "BaseException"), Map.entry("ArithmeticError", "Exception"),
            Map.entry("ZeroDivisionError", "ArithmeticError"), Map.entry("OverflowError", "ArithmeticError"),
            Map.entry("LookupError", "Exception"), Map.entry("KeyError", "LookupError"),
            Map.entry("IndexError", "LookupError"), Map.entry("ValueError", "Exception"),
            Map.entry("UnicodeError", "ValueError"), Map.entry("UnicodeEncodeError", "UnicodeError"),
            Map.entry("UnicodeDecodeError", "UnicodeError"), Map.entry("TypeError", "Exception"),
            Map.entry("AttributeError", "Exception"), Map.entry("RuntimeError", "Exception"),
            Map.entry("NotImplementedError", "RuntimeError"), Map.entry("RecursionError", "RuntimeError"),
            Map.entry("StopIteration", "Exception"), Map.entry("AssertionError", "Exception"),
            Map.entry("OSError", "Exception"), Map.entry("FileNotFoundError", "OSError"),
            Map.entry("JSONDecodeError", "ValueError"), Map.entry("re.error", "Exception"),
            Map.entry("struct.error", "Exception"));
    private final String type;
    private final transient List<String> mro;
    private final String str;

    private PyError(String type, String str, List<String> mro) {
        super(type + ": " + str);
        this.type = type;
        this.str = str;
        this.mro = mro;
    }

    /** @return a new error of builtin Python type {@code type} with {@code str(e) == message} */
    public static PyError of(String type, String message) {
        return new PyError(type, message, chain(type, List.of()));
    }

    /** @return a new error of user class {@code type} whose direct bases chain is {@code bases} */
    public static PyError of(String type, String message, String... bases) {
        return new PyError(type, message, chain(type, List.of(bases)));
    }

    private static List<String> chain(String type, List<String> bases) {
        List<String> out = new ArrayList<>();
        out.add(type);
        out.addAll(bases);
        String last = out.get(out.size() - 1);
        while (BUILTIN_BASES.containsKey(last)) {
            last = BUILTIN_BASES.get(last);
            out.add(last);
        }
        if (!out.contains("BaseException")) {
            out.add("Exception");
            out.add("BaseException");
        }
        return List.copyOf(out);
    }

    /** @return the Python exception class name ({@code type(e).__name__}) */
    public String type() {
        return type;
    }

    /** @return the class chain, most derived first */
    public List<String> mro() {
        return mro;
    }

    /** @return {@code str(e)} */
    public String str() {
        return str;
    }

    /** @return whether {@code except <type>:} catches {@code t} (Java runtime failures count as Exception) */
    public static boolean matches(Throwable t, String type) {
        if (t instanceof PyError e) {
            return e.mro.contains(type);
        }
        return "Exception".equals(type) || "BaseException".equals(type);
    }

    /** @return {@code t} as a Python exception value (Java runtime failures become RuntimeError) */
    public static PyError wrap(Throwable t) {
        if (t instanceof PyError e) {
            return e;
        }
        if (t instanceof ArithmeticException) {
            return of("OverflowError", String.valueOf(t.getMessage()));
        }
        return of("RuntimeError", t.toString());
    }

    /**
     * Top level of a translated {@code __main__}: {@code SystemExit} exits with its code (a non-int message is
     * printed to stderr with status 1); any other exception prints {@code Type: str} to stderr, status 1.
     */
    public static void uncaught(Throwable t) {
        if (System.getProperty("jdk.m3.tooling.py2java.trace") != null) {
            t.printStackTrace();
        }
        PyError e = wrap(t);
        if ("SystemExit".equals(e.type)) {
            System.out.flush();
            if (e.str.matches("-?\\d+")) {
                System.exit(Integer.parseInt(e.str));
            }
            if (!e.str.isEmpty() && !"None".equals(e.str)) {
                System.err.println(e.str);
            }
            System.exit(e.str.isEmpty() || "None".equals(e.str) ? 0 : 1);
        }
        System.out.flush();
        System.err.println("Traceback (most recent call last):");
        System.err.println(e.type + (e.str.isEmpty() ? "" : ": " + e.str));
        System.exit(1);
    }
}
