// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_flldcim_tree.py (ACTION_RE ... TOKEN_RE, _norm_derived, _tokens, _facets);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.tree;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.PyStrSet;
import jdk.m3.tooling.cpullm.next.summary.PyRegex;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/** Lexical facets of FLLDCIM capsules, with Python {@code re} (Unicode, str) semantics. */
public final class Facets {
    private static final String B = PyRegex.B;
    private static final String WS = PyRegex.WS;
    private static final String D = PyRegex.D;
    static final Pattern ACTION = PyRegex.compileIgnoreCase(B + "(?:add|build|check|close|collect|create|deploy|emit"
            + "|enable|encode|execute|extract|fix|generate|index|measure|parse|persist|process|publish|read|record"
            + "|register|remove|render|route|run|save|send|store|summarize|update|verify|validate)" + B);
    static final Pattern URL = PyRegex.compileIgnoreCase(B + "https?://[^" + WS + "<>()]+");
    static final Pattern PATH = PyRegex.compile("(?<!" + PyRegex.W + ")(?:[A-Za-z]:[\\\\/][^" + WS + "<>\"']+|/(?:[^/"
            + WS + "]+/)*[^/" + WS + "]+)");
    static final Pattern HASH = PyRegex.compile(B + "[a-fA-F0-9]{32,128}" + B);
    static final Pattern NUMBER = PyRegex.compileIgnoreCase("(?<![" + PyRegex.WORD + ".])[-+]?" + D + "+(?:," + D
            + "{3})*(?:\\." + D + "+)?(?:%|ms|s|m|h|d|KB|MB|GB|TB|x)?" + B);
    static final Pattern TIME = PyRegex.compile(B + "(?:" + D + "{4}-" + D + "{2}-" + D + "{2}|" + D + "{1,2}:" + D
            + "{2}(?::" + D + "{2})?)" + B);
    static final Pattern CAPS = PyRegex.compile(B + "[A-Z][A-Z0-9_-]{2,}" + B);
    static final Pattern MANDATORY = PyRegex.compileIgnoreCase(B + "(?:MUST(?:" + PyRegex.S + "+NOT)?|SHALL(?:"
            + PyRegex.S + "+NOT)?|REQUIRED|ERROR|FAILED?|FATAL|REJECTED?|INVALID|CORRUPT(?:ED|ION)?|MISMATCH"
            + "|EXCEPT(?:ION)?|UNLESS|CORRECTION|SUPERSEDED?)" + B);
    static final Pattern NODE_TAG = PyRegex.compile("\\[N:([0-9a-f]{12})\\](?:\\[M\\])?" + PyRegex.S + "*");
    static final Pattern TOKEN = PyRegex.compile("[A-Za-z0-9_./:-]{2,}");
    private static final Pattern SPACES = PyRegex.compile(PyRegex.S + "+");
    private static final Pattern MUST_PRESERVE = PyRegex.compileIgnoreCase("^MUST" + PyRegex.S + "+preserve:"
            + PyRegex.S + "*");

    private Facets() { }

    /** {@code _norm_derived(text)}. */
    public static String normDerived(String text) {
        String t = text == null ? "" : text;
        if (t.indexOf('\r') >= 0) {
            t = t.replace("\r\n", "\n").replace("\r", "\n");
        }
        return PyStr.strip(SPACES.matcher(t).replaceAll(" "));
    }

    /** {@code _tokens(text)} in CPython set-comprehension insertion order (dedup applied by callers). */
    public static List<String> tokenList(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = TOKEN.matcher(text == null ? "" : text);
        while (m.find()) {
            out.add(PyText.lower(m.group()));
        }
        return out;
    }

    /** {@code _tokens(text)} as a set. */
    public static Set<String> tokens(String text) {
        return new LinkedHashSet<>(tokenList(text));
    }

    static List<String> findAll(Pattern p, String text) {
        List<String> out = new ArrayList<>();
        Matcher m = p.matcher(text);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    /** @return {@code sorted(set(items))} by code point */
    static List<Object> sortedSet(List<String> items) {
        TreeSet<String> set = new TreeSet<>(PyText.CODE_POINT_ORDER);
        set.addAll(items);
        return new ArrayList<>(set);
    }

    /** @return {@code sorted(set(items), key=str.lower)}: stable over CPython seed-0 set order */
    public static List<Object> sortedByLower(List<String> items) {
        List<String> order = PyStrSet.order(items);
        List<String> sorted = new ArrayList<>(order);
        sorted.sort((a, b) -> PyText.compareCodePoints(PyText.lower(a), PyText.lower(b)));
        return new ArrayList<>(sorted);
    }

    /** {@code _facets(text)}. */
    public static Map<String, Object> facets(String text) {
        String value = text == null ? "" : text;
        List<String> actions = new ArrayList<>();
        for (String a : findAll(ACTION, value)) {
            actions.add(PyText.lower(a));
        }
        List<String> anchors = new ArrayList<>(findAll(URL, value));
        anchors.addAll(findAll(PATH, value));
        anchors.addAll(findAll(HASH, value));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("actions", sortedSet(actions));
        out.put("anchors", sortedSet(anchors));
        out.put("numbers", sortedSet(findAll(NUMBER, value)));
        out.put("timestamps", sortedSet(findAll(TIME, value)));
        out.put("entities", sortedSet(findAll(CAPS, value)));
        out.put("mandatory_cues", sortedByLower(findAll(MANDATORY, value)));
        return out;
    }

    /** {@code _strip_node_tags(text)}. */
    public static String stripNodeTags(String text) {
        List<String> lines = new ArrayList<>();
        for (String line : PyStr.splitlines(text == null ? "" : text)) {
            String value = PyStr.strip(NODE_TAG.matcher(line).replaceAll(""));
            value = MUST_PRESERVE.matcher(value).replaceFirst("");
            if (!value.isEmpty()) {
                lines.add(value);
            }
        }
        return String.join("\n", lines);
    }
}
