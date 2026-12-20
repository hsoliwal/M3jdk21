// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary Lazy DFA and syntax tree lanes whose int length would wrap are refused: the first DFA
 *          lane and a syntax tree lane with OutOfMemoryError, a DFA state whose lane does not fit
 *          as a full cache; lanes below the limits grow as before
 * @modules java.base/jdk.m3.regexcursor:+open
 * @run main/othervm -Xmx256m CursorLaneLengthTest
 */

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jdk.m3.regexcursor.CharSequenceCursor;
import jdk.m3.regexcursor.CursorMatcher;
import jdk.m3.regexcursor.CursorRegex;

/**
 * The wrapping lengths need lanes of gigabytes, so the class count of a DFA and the sizes of a
 * syntax tree are set by reflection on small objects, and the private growth methods are called
 * directly.
 */
public class CursorLaneLengthTest {
    private static final String PACKAGE = "jdk.m3.regexcursor.";
    private static final int FULL = -2;
    private static int checks;
    private static int failed;

    public static void main(String[] args) throws Exception {
        // CursorDfa constructor, 16 * stride: negative from 2^27 classes, 0 at 2^28
        for (int stride : new int[] {1 << 27, 3 << 26, 1 << 28}) firstLane(stride);
        // CursorDfa.growStates, capacity * stride for 32 states: 0 at 2^27, negative at 3 * 2^25
        for (int stride : new int[] {1 << 27, 3 << 25}) grownLane(stride);
        // RegexAst.grow, size * 2
        astNodes();
        // RegexAst.store, rangeSize + pairs.length
        astRanges();

        // Below the limits: a DFA of more than 16 states, a tree of more than 16 nodes, 8 classes
        // and 32 range ints, with the stock results
        dfaGrows("(?:a|b)*a[ab]{6}");
        StringBuilder classes = new StringBuilder();
        for (int i = 0; i < 30; i++) {
            if (i > 0) classes.append('|');
            char low = (char) ('a' + i % 25);
            classes.append('[').append(low).append('-').append((char) (low + 1)).append("]x");
        }
        sameAsStock(classes.toString());
        sameAsStock("(?:a|b)*a[ab]{6}");

        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("CursorLaneLengthTest PASS checks=" + checks);
    }

    private static void firstLane(int stride) throws Exception {
        String what = "first DFA lane of " + stride + " classes";
        Object ast = parse("a");
        Object classes = classes(ast);
        set(classes, "count", stride);
        try {
            Object dfa = dfa(forward(ast), classes);
            check(false, what + ": built, lane of " + ((int[]) get(dfa, "trans")).length);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            check(cause instanceof OutOfMemoryError
                    && "Required array length too large".equals(cause.getMessage()),
                    what + ": " + cause);
        }
    }

    private static void grownLane(int stride) throws Exception {
        String what = "DFA lane of 32 states and " + stride + " classes";
        Object ast = parse("a");
        Object dfa = dfa(forward(ast), classes(ast));
        int[] trans = (int[]) get(dfa, "trans");
        set(dfa, "stride", stride);
        set(dfa, "stateCount", 16);
        try {
            Object id = call(dfa, "add", new Class<?>[] {int.class, int.class}, 0, 0);
            check((Integer) id == FULL && (Integer) get(dfa, "stateCount") == 16
                    && get(dfa, "trans") == trans && ((int[]) get(dfa, "stateStart")).length == 16,
                    what + ": add gave " + id + " and " + get(dfa, "stateCount") + " states");
        } catch (InvocationTargetException e) {
            check(false, what + ": " + e.getCause());
        }
    }

    private static void astNodes() throws Exception {
        String what = "syntax tree of Integer.MAX_VALUE nodes";
        Object ast = ast();
        Object op = get(ast, "op");
        set(ast, "size", Integer.MAX_VALUE);
        try {
            call(ast, "grow", new Class<?>[0]);
            check(false, what + ": grew to " + ((int[]) get(ast, "op")).length);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            check(cause instanceof OutOfMemoryError && get(ast, "op") == op, what + ": " + cause);
        }
    }

    /** rangeSize is set past the lane: a real tree gets there only with 2^31 - 2 range ints. */
    private static void astRanges() throws Exception {
        String what = "class pairs after Integer.MAX_VALUE - 1 range ints";
        Object ast = ast();
        Object ranges = get(ast, "ranges");
        set(ast, "rangeSize", Integer.MAX_VALUE - 1);
        try {
            call(ast, "store", new Class<?>[] {int[].class}, (Object) new int[] {7, 7});
            check(false, what + ": stored");
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            check(cause instanceof OutOfMemoryError && get(ast, "ranges") == ranges
                    && (Integer) get(ast, "classCount") == 0, what + ": " + cause);
        }
    }

    private static void dfaGrows(String regex) throws Exception {
        Object ast = parse(regex);
        Object dfa = dfa(forward(ast), classes(ast));
        Random random = new Random(97);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 4000; i++) text.append(random.nextBoolean() ? 'a' : 'b');
        Method scan = method(dfa.getClass(), "scanForward",
                Class.forName(PACKAGE + "ChunkCursor"), int.class, int.class);
        for (int from = 0; from < 200; from++) {
            scan.invoke(dfa, CharSequenceCursor.whole(text), from, text.length());
        }
        int states = (Integer) call(dfa, "stateCount", new Class<?>[0]);
        check(states > 16, regex + ": " + states + " DFA states");
    }

    private static void sameAsStock(String regex) {
        Random random = new Random(regex.length());
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 3000; i++) text.append((char) ('a' + random.nextInt(27)));
        Matcher stock = Pattern.compile(regex).matcher(text);
        CursorMatcher cursor = CursorRegex.compile(regex).matcher(CharSequenceCursor.whole(text));
        StringBuilder expected = new StringBuilder();
        while (stock.find()) expected.append(stock.start() + "-" + stock.end() + " ");
        StringBuilder actual = new StringBuilder();
        while (cursor.find()) actual.append(cursor.start() + "-" + cursor.end() + " ");
        String name = regex.length() > 30 ? regex.substring(0, 30) + "..." : regex;
        check(expected.toString().contentEquals(actual), name + ": matches as java.util.regex");
    }

    private static Class<?> type(String name) throws Exception {
        return Class.forName(PACKAGE + name);
    }

    private static Object parse(String regex) throws Exception {
        return method(type("RegexSubsetParser"), "parse", String.class, int.class)
                .invoke(null, regex, 0);
    }

    private static Object forward(Object ast) throws Exception {
        return method(type("CursorNfa"), "forward", ast.getClass(), boolean.class)
                .invoke(null, ast, true);
    }

    private static Object classes(Object ast) throws Exception {
        return method(type("UnitClasses"), "of", ast.getClass(), int.class, int.class)
                .invoke(null, ast, Character.MIN_SURROGATE, Character.MAX_SURROGATE);
    }

    private static Object dfa(Object nfa, Object classes) throws Exception {
        Constructor<?> create = type("CursorDfa").getDeclaredConstructor(
                nfa.getClass(), classes.getClass(), boolean.class, int.class);
        create.setAccessible(true);
        return create.newInstance(nfa, classes, true, 4096);
    }

    private static Object ast() throws Exception {
        Constructor<?> create = type("RegexAst").getDeclaredConstructor(int.class);
        create.setAccessible(true);
        return create.newInstance(0xFFFF);
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameters)
            throws Exception {
        Method method = owner.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private static Object call(Object target, String name, Class<?>[] parameters,
            Object... arguments) throws Exception {
        return method(target.getClass(), name, parameters).invoke(target, arguments);
    }

    private static Object get(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void set(Object target, String name, int value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setInt(target, value);
    }

    private static void check(boolean result, String what) {
        checks++;
        if (!result) {
            failed++;
            System.out.println("failed: " + what);
        } else {
            System.out.println("ok: " + what);
        }
    }
}
