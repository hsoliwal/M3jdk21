// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors
package jdk.m3.regexcursor;

import java.util.Arrays;

/**
 * Thompson NFA in int lanes, built from {@link M3RegexAst} by continuation passing.
 *
 * <p>Lanes: {@code op}, {@code out}, {@code out2} (second split target), {@code arg} (class id,
 * capture slot or assertion kind). SPLIT prefers {@code out}: greedy repeats prefer the body,
 * lazy repeats prefer the exit, alternation prefers the left branch. The unanchored form adds
 * the lazy any-symbol prefix loop at the lowest priority (regex-automata's unanchored start).
 * The reverse form reverses every concatenation and drops capture slots.</p>
 */
final class CursorNfa {
    static final int CLASS = 1;
    static final int SPLIT = 2;
    static final int SAVE = 4;
    static final int MATCH = 5;
    static final int ASSERT = 6;
    static final int MAX_STATES = 50_000;

    final RegexAst ast;
    final boolean reverse;
    int[] op = new int[32];
    int[] out = new int[32];
    int[] out2 = new int[32];
    int[] arg = new int[32];
    int size;
    int start;

    private CursorNfa(RegexAst ast, boolean reverse) {
        this.ast = ast;
        this.reverse = reverse;
    }

    /** Forward NFA with capture slots; {@code unanchored} adds the lazy prefix loop. */
    static CursorNfa forward(RegexAst ast, boolean unanchored) {
        CursorNfa nfa = new CursorNfa(ast, false);
        int match = nfa.state(MATCH, -1, -1, 0);
        int body = nfa.state(SAVE, nfa.compile(ast.root, nfa.state(SAVE, match, -1, 1)), -1, 0);
        nfa.start = unanchored ? nfa.prefixLoop(body) : body;
        return nfa;
    }

    /** Reverse anchored NFA without capture slots. */
    static CursorNfa reverse(RegexAst ast) {
        CursorNfa nfa = new CursorNfa(ast, true);
        nfa.start = nfa.compile(ast.root, nfa.state(MATCH, -1, -1, 0));
        return nfa;
    }

    private int prefixLoop(int body) {
        int loop = state(SPLIT, body, -1, 0);
        int any = state(CLASS, loop, -1, ast.anyClass);
        out2[loop] = any;
        return loop;
    }

    private int state(int kind, int target, int target2, int argument) {
        if (size >= MAX_STATES) throw new RegexRefusal("nfa size");
        if (size == op.length) {
            int capacity = size * 2;
            op = Arrays.copyOf(op, capacity);
            out = Arrays.copyOf(out, capacity);
            out2 = Arrays.copyOf(out2, capacity);
            arg = Arrays.copyOf(arg, capacity);
        }
        op[size] = kind;
        out[size] = target;
        out2[size] = target2;
        arg[size] = argument;
        return size++;
    }

    private int compile(int node, int next) {
        switch (ast.op[node]) {
            case RegexAst.CLASS:
                return state(CLASS, next, -1, ast.a[node]);
            case RegexAst.CONCAT:
                return reverse ? concatReverse(ast.a[node], next) : concatForward(ast.a[node], next);
            case RegexAst.ALT:
                return alternation(ast.a[node], next);
            case RegexAst.REPEAT:
                return repeat(node, next);
            case RegexAst.GROUP:
                return group(node, next);
            case RegexAst.ASSERT:
                return state(ASSERT, next, -1, ast.a[node]);
            default:
                return next;
        }
    }

    private int concatForward(int first, int next) {
        int[] children = children(first);
        int current = next;
        for (int i = children.length - 1; i >= 0; i--) {
            current = compile(children[i], current);
        }
        return current;
    }

    /** The sibling list from {@code first}, so that long lists need no recursion. */
    private int[] children(int first) {
        int count = 0;
        for (int child = first; child >= 0; child = ast.next[child]) count++;
        int[] children = new int[count];
        int index = 0;
        for (int child = first; child >= 0; child = ast.next[child]) children[index++] = child;
        return children;
    }

    private int concatReverse(int first, int next) {
        int current = next;
        for (int child = first; child >= 0; child = ast.next[child]) {
            current = compile(child, current);
        }
        return current;
    }

    private int alternation(int first, int next) {
        int[] children = children(first);
        int current = compile(children[children.length - 1], next);
        for (int i = children.length - 2; i >= 0; i--) {
            current = state(SPLIT, compile(children[i], next), current, 0);
        }
        return current;
    }

    private int group(int node, int next) {
        if (reverse) return compile(ast.a[node], next);
        int index = ast.min[node];
        int close = state(SAVE, next, -1, 2 * index + 1);
        return state(SAVE, compile(ast.a[node], close), -1, 2 * index);
    }

    private int repeat(int node, int next) {
        int child = ast.a[node];
        int lower = ast.min[node];
        int upper = ast.max[node];
        boolean greedy = ast.greedy[node];
        int tail = upper < 0 ? loop(child, next, greedy) : optional(child, upper - lower, next, greedy);
        for (int copy = 0; copy < lower; copy++) {
            tail = compile(child, tail);
        }
        return tail;
    }

    private int loop(int child, int next, boolean greedy) {
        int split = state(SPLIT, -1, -1, 0);
        int body = compile(child, split);
        out[split] = greedy ? body : next;
        out2[split] = greedy ? next : body;
        return split;
    }

    private int optional(int child, int count, int next, boolean greedy) {
        int current = next;
        for (int copy = 0; copy < count; copy++) {
            int body = compile(child, current);
            current = greedy ? state(SPLIT, body, next, 0) : state(SPLIT, next, body, 0);
        }
        return current;
    }

    /** Whether class {@code id} admits {@code unit}. */
    boolean admits(int id, int unit) {
        return ast.contains(id, unit);
    }
}
