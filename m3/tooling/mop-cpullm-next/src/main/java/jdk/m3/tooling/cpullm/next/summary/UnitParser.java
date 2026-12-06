// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (parse_units); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import static jdk.m3.tooling.cpullm.next.summary.PyRegex.D;
import static jdk.m3.tooling.cpullm.next.summary.PyRegex.NS;
import static jdk.m3.tooling.cpullm.next.summary.PyRegex.S;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Exact-span structural parser of {@code cpu_summarizer_final.parse_units}. */
public final class UnitParser {
    static final Pattern ATX_HEADING_RE = PyRegex.compile("^" + S + "{0,3}(#{1,6})" + S + "+(.+?)" + S + "*#*" + S
            + "*$");
    static final Pattern NUMBERED_HEADING_RE = PyRegex.compile("^" + S + "*(?<marker>(?:" + D + "+\\.)+" + D + "*|"
            + D + "+\\))" + S + "+(?<title>.+?)" + S + "*$");
    static final Pattern LIST_RE = PyRegex.compile("^" + S + "*(?<marker>[-+*]|" + D + "+[.)]|[A-Za-z][.)])" + S
            + "+(?<body>" + NS + ".*)$");
    static final Pattern TAG_RE = PyRegex.compile("^" + S + "*\\[(?<tag>[^\\]\\r\\n]+)\\]" + S + "*(?:[-:]" + S
            + "*)?(?<body>.*)$");
    static final Pattern FENCE_RE = PyRegex.compile("^" + S + "*(```|~~~)");
    static final Pattern TABLE_RE = PyRegex.compile("^" + S + "*\\|?.*\\|.*\\|?" + S + "*$");
    static final Pattern TABLE_RULE_RE = PyRegex.compile("^" + S + "*\\|?" + S + "*:?-{3,}:?" + S + "*(?:\\|" + S
            + "*:?-{3,}:?" + S + "*)+\\|?" + S + "*$");
    static final Pattern RULE_RE = PyRegex.compile("^" + S + "*[-=]{3,}" + S + "*$");
    static final Pattern SENTENCE_END_RE = PyRegex.compile("[.!?](?=(?:[\"')\\]}\u00bb\u201d\u2019]*)(?:" + S
            + "+|$))");

    private final String text;
    private final int[] cpIndex;
    private final List<int[]> lines = new ArrayList<>();
    private final List<String> lineText = new ArrayList<>();
    private final String[] section = {"", "", "", "", "", ""};
    private final List<Unit> units = new ArrayList<>();

    private UnitParser(String text) {
        this.text = text;
        this.cpIndex = codePointIndex(text);
        int start = 0;
        for (String line : PyText.splitlines(text, true)) {
            int contentEnd = start + PyText.rstrip(line, "\r\n").length();
            lines.add(new int[] {start, contentEnd});
            lineText.add(text.substring(start, contentEnd));
            start += line.length();
        }
    }

    /** @return {@code _canonicalize(text)}: universal newlines then NFC */
    public static String canonicalize(String text) {
        String s = text == null ? "" : text;
        return Normalizer.normalize(s.replace("\r\n", "\n").replace('\r', '\n'), Normalizer.Form.NFC);
    }

    /** @return {@code parse_units(source)} */
    public static List<Unit> parse(String source) {
        UnitParser parser = new UnitParser(canonicalize(source));
        parser.run();
        return List.copyOf(parser.units);
    }

    private static int[] codePointIndex(String s) {
        boolean surrogates = s.chars().anyMatch(c -> Character.isSurrogate((char) c));
        if (!surrogates) {
            return new int[0];
        }
        int[] index = new int[s.length() + 1];
        int cp = 0;
        for (int i = 0; i < s.length(); i++) {
            index[i] = cp;
            boolean pairStart = Character.isHighSurrogate(s.charAt(i)) && i + 1 < s.length()
                    && Character.isLowSurrogate(s.charAt(i + 1));
            if (!pairStart) {
                cp++;
            }
        }
        index[s.length()] = cp;
        return index;
    }

    private int cp(int utf16) {
        return cpIndex.length == 0 ? utf16 : cpIndex[utf16];
    }

    private List<String> currentPath() {
        return Arrays.stream(section).filter(v -> !v.isEmpty()).toList();
    }

    private void add(int start, int end, String kind, String marker, List<String> path) {
        while (start < end && PyText.isSpace(text.charAt(start))) {
            start++;
        }
        while (end > start && PyText.isSpace(text.charAt(end - 1))) {
            end--;
        }
        if (end <= start) {
            return;
        }
        String payload = text.substring(start, end);
        units.add(Unit.of(units.size(), cp(start), cp(end), kind, path, payload, marker,
                Lexicon.flags(kind, payload), Lexicon.anchors(payload), Lexicon.tokenize(payload)));
    }

    private void setSection(int depth, String title) {
        section[depth - 1] = title;
        for (int child = depth; child < 6; child++) {
            section[child] = "";
        }
    }

    private void run() {
        int i = 0;
        while (i < lines.size()) {
            i = step(i);
        }
    }

    private int step(int i) {
        int start = lines.get(i)[0];
        int end = lines.get(i)[1];
        String line = lineText.get(i);
        if (PyText.isBlank(line)) {
            return i + 1;
        }
        Matcher heading = ATX_HEADING_RE.matcher(line);
        if (heading.lookingAt()) {
            setSection(heading.group(1).length(), PyText.strip(heading.group(2)));
            add(start, end, "heading", heading.group(1), currentPath());
            return i + 1;
        }
        Matcher numbered = NUMBERED_HEADING_RE.matcher(line);
        if (numbered.lookingAt()) {
            int next = numberedHeading(i, numbered.group("marker"), PyText.strip(numbered.group("title")));
            if (next >= 0) {
                return next;
            }
        }
        if (PyRegex.match(RULE_RE, line)) {
            return i + 1;
        }
        Matcher tag = TAG_RE.matcher(line);
        if (tag.lookingAt()) {
            String marker = "[" + PyText.strip(tag.group("tag")) + "]";
            List<String> path = new ArrayList<>(currentPath());
            path.add(marker);
            add(start, end, "tag", marker, path);
            return i + 1;
        }
        return blockOrProse(i);
    }

    private int numberedHeading(int i, String marker, String title) {
        boolean underlined = i + 1 < lines.size() && PyRegex.match(RULE_RE, lineText.get(i + 1));
        boolean hierarchical = marker.contains(".") && !marker.endsWith(".");
        boolean explicitTitle = PyText.upper(title).equals(title) && PyText.anyAlpha(title);
        if (!(hierarchical || underlined || explicitTitle)) {
            return -1;
        }
        String bare = PyText.rstrip(marker, ".)");
        int depth = Math.min(6, (int) bare.chars().filter(c -> c == '.').count() + 1);
        setSection(depth, marker + " " + title);
        add(lines.get(i)[0], lines.get(i)[1], "heading", marker, currentPath());
        return i + (underlined ? 2 : 1);
    }

    private int blockOrProse(int i) {
        String line = lineText.get(i);
        Matcher fence = FENCE_RE.matcher(line);
        if (fence.lookingAt()) {
            return fenced(i, fence.group(1));
        }
        if (isTableStart(i)) {
            int blockStart = lines.get(i)[0];
            int blockEnd = lines.get(i + 1)[1];
            int j = i + 2;
            while (j < lines.size() && PyRegex.match(TABLE_RE, lineText.get(j)) && !PyText.isBlank(lineText.get(j))) {
                blockEnd = lines.get(j)[1];
                j++;
            }
            add(blockStart, blockEnd, "table", "", currentPath());
            return j;
        }
        Matcher list = LIST_RE.matcher(line);
        if (list.lookingAt()) {
            add(lines.get(i)[0], lines.get(i)[1], "bullet", list.group("marker"), currentPath());
            return i + 1;
        }
        return prose(i);
    }

    private boolean isTableStart(int i) {
        return PyRegex.match(TABLE_RE, lineText.get(i)) && i + 1 < lines.size()
                && PyRegex.match(TABLE_RULE_RE, lineText.get(i + 1));
    }

    private int fenced(int i, String fenceMark) {
        int blockStart = lines.get(i)[0];
        int blockEnd = lines.get(i)[1];
        int j = i + 1;
        while (j < lines.size()) {
            blockEnd = lines.get(j)[1];
            if (PyText.lstrip(lineText.get(j)).startsWith(fenceMark)) {
                j++;
                break;
            }
            j++;
        }
        add(blockStart, blockEnd, "code", fenceMark, currentPath());
        return j;
    }

    private int prose(int i) {
        int runStart = lines.get(i)[0];
        int runEnd = lines.get(i)[1];
        int j = i + 1;
        while (j < lines.size()) {
            String candidate = lineText.get(j);
            if (PyText.isBlank(candidate) || startsStructure(candidate) || isTableStart(j)) {
                break;
            }
            runEnd = lines.get(j)[1];
            j++;
        }
        List<String> path = currentPath();
        for (int[] span : sentenceSpans(runStart, runEnd)) {
            add(span[0], span[1], "prose", "", path);
        }
        return j;
    }

    private static boolean startsStructure(String candidate) {
        return PyRegex.match(ATX_HEADING_RE, candidate) || PyRegex.match(NUMBERED_HEADING_RE, candidate)
                || PyRegex.match(TAG_RE, candidate) || PyRegex.match(FENCE_RE, candidate)
                || PyRegex.match(LIST_RE, candidate);
    }

    private List<int[]> sentenceSpans(int start, int end) {
        String segment = text.substring(start, end);
        List<int[]> spans = new ArrayList<>();
        int cursor = 0;
        Matcher m = SENTENCE_END_RE.matcher(segment);
        while (m.find()) {
            spans.add(new int[] {start + cursor, start + m.end()});
            cursor = m.end();
        }
        spans.add(new int[] {start + cursor, end});
        return spans;
    }
}
