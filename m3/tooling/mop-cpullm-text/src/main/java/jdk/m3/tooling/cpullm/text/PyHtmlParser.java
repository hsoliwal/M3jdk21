// SPDX-License-Identifier: Apache-2.0
// Translated from CPython 3.15.2 Lib/html/parser.py (PSF-2.0 original); behaviour port, not a copy.
package jdk.m3.tooling.cpullm.text;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CPython 3.15 {@code html.parser.HTMLParser}: the same tokenizer, buffering ({@code feed}/{@code close}),
 * RAWTEXT ({@code script style xmp iframe noembed noframes}, and {@code noscript} when scripting),
 * RCDATA ({@code textarea title}) and PLAINTEXT content models, comment / bogus-comment / declaration /
 * processing-instruction / CDATA-section handling and attribute-value character-reference rules.
 * Subclasses override the {@code handle*} methods; every default is a no-op except
 * {@link #handleStartEndTag(String, List)}.
 *
 * <p>The tag and attribute scanners ({@code tagfind_tolerant}, {@code attrfind_tolerant},
 * {@code locatetagend}) are written as explicit scanners that follow the regular expressions' greedy,
 * first-alternative match exactly, including the backtracking of whitespace after {@code =} when a quoted
 * value is unterminated; this avoids recursion depth that {@link java.util.regex} needs for repeated
 * groups. Offsets are UTF-16 indices; every Python length rule that depends on code points
 * ({@code n-34} window, buffer thresholds, line offsets, 9-character prefixes) counts code points.
 */
public class PyHtmlParser {
    /** RAWTEXT elements ({@code CDATA_CONTENT_ELEMENTS}). */
    public static final Set<String> CDATA_CONTENT_ELEMENTS = Set.of("script", "style", "xmp", "iframe", "noembed",
            "noframes");
    /** RCDATA elements ({@code RCDATA_CONTENT_ELEMENTS}). */
    public static final Set<String> RCDATA_CONTENT_ELEMENTS = Set.of("textarea", "title");

    private static final Pattern INTERESTING_NORMAL = Pattern.compile("[&<]");
    private static final Pattern INCOMPLETE = Pattern.compile("&[a-zA-Z#]");
    private static final Pattern ENTITYREF = Pattern.compile("&([a-zA-Z][-.a-zA-Z0-9]*)([^a-zA-Z0-9])");
    private static final Pattern CHARREF = Pattern.compile("&#((?:[0-9]+|[xX][0-9a-fA-F]+))([^0-9a-fA-F])");
    private static final Pattern INCOMPLETE_CHARREF = Pattern.compile("&#(?:[0-9]|[xX][0-9a-fA-F])");
    private static final Pattern ATTR_CHARREF = Pattern.compile(
            "&(#[0-9]+|#[xX][0-9a-fA-F]+|[a-zA-Z][a-zA-Z0-9]*)[;=]?");
    private static final Pattern COMMENTCLOSE = Pattern.compile("--!?>");
    private static final Pattern COMMENTABRUPTCLOSE = Pattern.compile("-?>");

    private final boolean convertCharrefs;
    private final boolean scripting;
    private String rawdata;
    private String lasttag;
    private Pattern interesting;
    private boolean plaintext;
    private String cdataElem;
    private boolean supportCdata;
    private boolean escapable;
    private final List<String> pending = new ArrayList<>();
    private long pendingLen;
    private long parseThreshold;
    private int lineno;
    private int offset;
    private String starttagText;

    /** {@code HTMLParser()}: {@code convert_charrefs=True}, {@code scripting=False}. */
    public PyHtmlParser() {
        this(true, false);
    }

    /**
     * {@code HTMLParser(convert_charrefs=..., scripting=...)}.
     *
     * @param convertCharrefs convert character references in data automatically
     * @param scripting parse {@code noscript} content as raw text
     */
    public PyHtmlParser(boolean convertCharrefs, boolean scripting) {
        this.convertCharrefs = convertCharrefs;
        this.scripting = scripting;
        reset();
    }

    /** {@code reset()}: loses all unprocessed data. */
    public final void reset() {
        rawdata = "";
        lasttag = "???";
        interesting = INTERESTING_NORMAL;
        plaintext = false;
        cdataElem = null;
        supportCdata = true;
        escapable = true;
        pending.clear();
        pendingLen = 0;
        parseThreshold = 1;
        lineno = 1;
        offset = 0;
    }

    /**
     * {@code feed(data)}: accumulates and parses once enough has piled up.
     *
     * @param data more input
     */
    public final void feed(String data) {
        pendingLen += cpLen(data, 0, data.length());
        if (pendingLen < parseThreshold) {
            pending.add(data);
            return;
        }
        if (pending.isEmpty()) {
            rawdata += data;
        } else {
            pending.add(data);
            rawdata += String.join("", pending);
            pending.clear();
        }
        pendingLen = 0;
        long n = cpLen(rawdata, 0, rawdata.length());
        goahead(false);
        long after = cpLen(rawdata, 0, rawdata.length());
        parseThreshold = after < n ? 1 : after;
    }

    /** {@code close()}: handles any buffered data as if followed by end of input. */
    public final void close() {
        if (!pending.isEmpty()) {
            rawdata += String.join("", pending);
            pending.clear();
            pendingLen = 0;
        }
        goahead(true);
    }

    /**
     * {@code getpos()}.
     *
     * @return {@code {lineno, offset}}
     */
    public final int[] getpos() {
        return new int[] {lineno, offset};
    }

    /**
     * {@code get_starttag_text()}.
     *
     * @return full source of the last start tag, or {@code null}
     */
    public final String getStarttagText() {
        return starttagText;
    }

    /**
     * The {@code lasttag} attribute.
     *
     * @return the last start tag name
     */
    public final String lasttag() {
        return lasttag;
    }

    /**
     * {@code set_cdata_mode(elem, escapable=...)}.
     *
     * @param elem element name
     * @param escapableMode RCDATA (character references converted) rather than RAWTEXT
     */
    public final void setCdataMode(String elem, boolean escapableMode) {
        cdataElem = PyText.lower(elem);
        escapable = escapableMode;
        plaintext = cdataElem.equals("plaintext");
        if (plaintext) {
            interesting = null;
        } else if (escapableMode && !convertCharrefs) {
            interesting = Pattern.compile("&|</" + Pattern.quote(cdataElem) + "(?=[\\t\\n\\r\\f />])",
                    Pattern.CASE_INSENSITIVE);
        } else {
            interesting = Pattern.compile("</" + Pattern.quote(cdataElem) + "(?=[\\t\\n\\r\\f />])",
                    Pattern.CASE_INSENSITIVE);
        }
    }

    /** {@code clear_cdata_mode()}. */
    public final void clearCdataMode() {
        interesting = INTERESTING_NORMAL;
        plaintext = false;
        cdataElem = null;
        escapable = true;
    }

    /**
     * {@code _set_support_cdata(flag)}.
     *
     * @param flag whether {@code <![CDATA[} starts a CDATA section
     */
    public final void setSupportCdata(boolean flag) {
        supportCdata = flag;
    }

    private void goahead(boolean end) {
        String raw = rawdata;
        int i = 0;
        int n = raw.length();
        while (i < n) {
            int j;
            if (convertCharrefs && cdataElem == null) {
                j = raw.indexOf('<', i);
                if (j < 0) {
                    int amppos = raw.lastIndexOf('&');
                    int floor = Math.max(i, backCodePoints(raw, n, 34));
                    if (amppos >= floor && !hasRefTerminator(raw, amppos)) {
                        break;
                    }
                    j = n;
                }
            } else if (plaintext) {
                j = n;
            } else {
                Matcher m = interesting.matcher(raw);
                if (m.find(i)) {
                    j = m.start();
                } else {
                    if (cdataElem != null) {
                        break;
                    }
                    j = n;
                }
            }
            if (i < j) {
                handleData(convertCharrefs && escapable ? HtmlUnescape.unescape(raw.substring(i, j))
                        : raw.substring(i, j));
            }
            i = updatepos(raw, i, j);
            if (i == n) {
                break;
            }
            if (raw.startsWith("<", i)) {
                int k;
                if (starttagopen(raw, i)) {
                    k = parseStarttag(i);
                } else if (raw.startsWith("</", i)) {
                    k = parseEndtag(i);
                } else if (raw.startsWith("<!--", i)) {
                    k = parseComment(i);
                } else if (raw.startsWith("<?", i)) {
                    k = parsePi(i);
                } else if (raw.startsWith("<!", i)) {
                    k = parseHtmlDeclaration(i);
                } else if (i + 1 < n || end) {
                    handleData("<");
                    k = i + 1;
                } else {
                    break;
                }
                if (k < 0) {
                    if (!end) {
                        break;
                    }
                    unterminatedAtEnd(raw, i, n);
                    k = n;
                }
                i = updatepos(raw, i, k);
            } else if (raw.startsWith("&#", i)) {
                Matcher m = CHARREF.matcher(raw).region(i, n);
                if (m.lookingAt()) {
                    handleCharref(m.group(1));
                    i = updatepos(raw, i, m.group(2).equals(";") ? m.end() : m.start(2));
                    continue;
                }
                if (INCOMPLETE_CHARREF.matcher(raw).region(i, n).lookingAt()) {
                    if (end) {
                        handleCharref(raw.substring(i + 2));
                        i = updatepos(raw, i, n);
                    }
                    break;
                } else if (cpLen(raw, i, Math.min(n, i + 8)) > 3) {
                    handleData("&#");
                    i = updatepos(raw, i, i + 2);
                } else {
                    break;
                }
            } else if (raw.startsWith("&", i)) {
                Matcher m = ENTITYREF.matcher(raw).region(i, n);
                if (m.lookingAt()) {
                    handleEntityref(m.group(1));
                    i = updatepos(raw, i, m.group(2).equals(";") ? m.end() : m.start(2));
                    continue;
                }
                if (INCOMPLETE.matcher(raw).region(i, n).lookingAt()) {
                    if (end) {
                        handleEntityref(raw.substring(i + 1));
                        i = updatepos(raw, i, n);
                    }
                    break;
                } else if (i + 1 < n) {
                    handleData("&");
                    i = updatepos(raw, i, i + 1);
                } else {
                    break;
                }
            } else {
                throw new PyException("AssertionError", "interesting.search() lied");
            }
        }
        if (end && i < n) {
            handleData(convertCharrefs && escapable ? HtmlUnescape.unescape(raw.substring(i, n))
                    : raw.substring(i, n));
            i = updatepos(raw, i, n);
        }
        rawdata = raw.substring(i);
    }

    /** The {@code k < 0 and end} branch of {@code goahead}: report what an unterminated construct holds. */
    private void unterminatedAtEnd(String raw, int i, int n) {
        if (starttagopen(raw, i)) {
            return;
        }
        if (raw.startsWith("</", i)) {
            if (i + 2 == n) {
                handleData("</");
            } else if (!endtagopen(raw, i)) {
                handleComment(raw.substring(i + 2));
            }
        } else if (raw.startsWith("<!--", i)) {
            int j = n;
            for (String suffix : List.of("--!", "--", "-")) {
                if (endsWithFrom(raw, suffix, i + 4)) {
                    j -= suffix.length();
                    break;
                }
            }
            handleComment(raw.substring(i + 4, j));
        } else if (raw.startsWith("<![CDATA[", i) && supportCdata) {
            unknownDecl(raw.substring(i + 3));
        } else if (isDoctype(raw, i)) {
            handleDecl(raw.substring(i + 2));
        } else if (raw.startsWith("<!", i)) {
            handleComment(raw.substring(i + 2));
        } else if (raw.startsWith("<?", i)) {
            handlePi(raw.substring(i + 2));
        } else {
            throw new PyException("AssertionError", "we should not get here!");
        }
    }

    /** {@code rawdata[i:i+9].lower() == '<!doctype'} (nine code points). */
    private static boolean isDoctype(String s, int i) {
        String head = s.substring(i, Math.min(s.length(), i + 18));
        return PyText.lower(PyText.cpSlice(head, 0, 9)).equals("<!doctype");
    }

    /** {@code str.endswith(suffix, start)}: the suffix must lie entirely at or after {@code start}. */
    private static boolean endsWithFrom(String s, String suffix, int start) {
        return s.length() - start >= suffix.length() && s.endsWith(suffix);
    }

    private static boolean hasRefTerminator(String s, int from) {
        for (int k = from; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c == '\t' || c == '\n' || c == '\r' || c == '\f' || c == ' ' || c == ';') {
                return true;
            }
        }
        return false;
    }

    /** {@code parse_html_declaration(i)}. */
    private int parseHtmlDeclaration(int i) {
        String raw = rawdata;
        if (raw.startsWith("<!--", i)) {
            return parseComment(i);
        } else if (raw.startsWith("<![CDATA[", i) && supportCdata) {
            int j = raw.indexOf("]]>", i + 9);
            if (j < 0) {
                return -1;
            }
            unknownDecl(raw.substring(i + 3, j));
            return j + 3;
        } else if (isDoctype(raw, i)) {
            int gtpos = raw.indexOf('>', i + 9);
            if (gtpos == -1) {
                return -1;
            }
            handleDecl(raw.substring(i + 2, gtpos));
            return gtpos + 1;
        }
        return parseBogusComment(i);
    }

    /** {@code parse_comment(i)}: an empty comment closes at the first {@code >} or {@code ->}. */
    private int parseComment(int i) {
        String raw = rawdata;
        Matcher m = COMMENTABRUPTCLOSE.matcher(raw).region(i + 4, raw.length());
        if (!m.lookingAt()) {
            m = COMMENTCLOSE.matcher(raw);
            if (!m.find(i + 4)) {
                return -1;
            }
        }
        handleComment(raw.substring(i + 4, m.start()));
        return m.end();
    }

    /** {@code parse_bogus_comment(i)}. */
    private int parseBogusComment(int i) {
        String raw = rawdata;
        int pos = raw.indexOf('>', i + 2);
        if (pos == -1) {
            return -1;
        }
        handleComment(raw.substring(i + 2, pos));
        return pos + 1;
    }

    /** {@code parse_pi(i)}. */
    private int parsePi(int i) {
        String raw = rawdata;
        int j = raw.indexOf('>', i + 2);
        if (j < 0) {
            return -1;
        }
        handlePi(raw.substring(i + 2, j));
        return j + 1;
    }

    /** {@code parse_starttag(i)}. */
    private int parseStarttag(int i) {
        starttagText = null;
        int endpos = checkForWholeStartTag(i);
        if (endpos < 0) {
            return endpos;
        }
        String raw = rawdata;
        starttagText = raw.substring(i, endpos);
        List<String[]> attrs = new ArrayList<>();
        int nameEnd = tagNameEnd(raw, i + 1);
        int k = trailSlash(raw, nameEnd);
        String tag = PyText.lower(raw.substring(i + 1, nameEnd));
        lasttag = tag;
        while (k < endpos) {
            int[] m = attrfind(raw, k);
            if (m == null) {
                break;
            }
            String value = null;
            if (m[2] >= 0) {
                value = stripQuotes(raw.substring(m[2], m[3]));
                if (!value.isEmpty()) {
                    value = unescapeAttrvalue(value);
                }
            }
            attrs.add(new String[] {PyText.lower(raw.substring(k, m[1])), value});
            k = m[4];
        }
        String rest = PyText.strip(k < endpos ? raw.substring(k, endpos) : "");
        if (!rest.equals(">") && !rest.equals("/>")) {
            handleData(raw.substring(i, endpos));
            return endpos;
        }
        if (rest.endsWith("/>")) {
            handleStartEndTag(tag, attrs);
        } else {
            handleStartTag(tag, attrs);
            if (CDATA_CONTENT_ELEMENTS.contains(tag) || scripting && tag.equals("noscript")
                    || tag.equals("plaintext")) {
                setCdataMode(tag, false);
            } else if (RCDATA_CONTENT_ELEMENTS.contains(tag)) {
                setCdataMode(tag, true);
            }
        }
        return endpos;
    }

    /** {@code value[1:-1]} when the first and last characters are the same quote (Python slice rules). */
    private static String stripQuotes(String value) {
        if (value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        char last = value.charAt(value.length() - 1);
        if (first == last && (first == '\'' || first == '"')) {
            return value.length() < 2 ? "" : value.substring(1, value.length() - 1);
        }
        return value;
    }

    /** {@code check_for_whole_start_tag(i)}: end of a complete start tag, or -1. */
    private int checkForWholeStartTag(int i) {
        int j = locatetagend(rawdata, i + 1);
        return rawdata.charAt(j - 1) != '>' ? -1 : j;
    }

    /** {@code parse_endtag(i)}. */
    private int parseEndtag(int i) {
        String raw = rawdata;
        if (raw.indexOf('>', i + 2) < 0) {
            return -1;
        }
        if (!endtagopen(raw, i)) {
            if (raw.startsWith(">", i + 2)) {
                return i + 3;
            }
            return parseBogusComment(i);
        }
        int j = locatetagend(raw, i + 2);
        if (raw.charAt(j - 1) != '>') {
            return -1;
        }
        handleEndTag(PyText.lower(raw.substring(i + 2, tagNameEnd(raw, i + 2))));
        clearCdataMode();
        return j;
    }

    /** {@code _unescape_attrvalue}: numeric references always; named only on an exact match not before '='. */
    static String unescapeAttrvalue(String s) {
        Matcher m = ATTR_CHARREF.matcher(s);
        StringBuilder out = new StringBuilder(s.length());
        int last = 0;
        while (m.find()) {
            String ref = m.group();
            String rep = ref.startsWith("&#") || !ref.endsWith("=") && HtmlUnescape.HTML5.containsKey(ref.substring(1))
                    ? HtmlUnescape.unescape(ref) : ref;
            out.append(s, last, m.start()).append(rep);
            last = m.end();
        }
        return out.append(s, last, s.length()).toString();
    }

    // ---- scanners equivalent to tagfind_tolerant, attrfind_tolerant and locatetagend ----

    private static boolean ws5(char c) {
        return c == '\t' || c == '\n' || c == '\r' || c == '\f' || c == ' ';
    }

    private static boolean starttagopen(String s, int i) {
        return i + 1 < s.length() && s.charAt(i) == '<' && asciiLetter(s.charAt(i + 1));
    }

    private static boolean endtagopen(String s, int i) {
        return i + 2 < s.length() && s.startsWith("</", i) && asciiLetter(s.charAt(i + 2));
    }

    private static boolean asciiLetter(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    /** {@code [a-zA-Z][^\t\n\r\f />]*} from {@code p} (a letter): end index. */
    private static int tagNameEnd(String s, int p) {
        int q = p + 1;
        while (q < s.length() && !ws5(s.charAt(q)) && s.charAt(q) != '/' && s.charAt(q) != '>') {
            q++;
        }
        return q;
    }

    /** {@code (?:[\t\n\r\f ]|/(?!>))*}. */
    private static int trailSlash(String s, int k) {
        while (k < s.length()) {
            char c = s.charAt(k);
            if (ws5(c) || c == '/' && !(k + 1 < s.length() && s.charAt(k + 1) == '>')) {
                k++;
            } else {
                break;
            }
        }
        return k;
    }

    /** {@code [\t\n\r\f /]*}. */
    private static int skipWsSlash(String s, int k) {
        while (k < s.length() && (ws5(s.charAt(k)) || s.charAt(k) == '/')) {
            k++;
        }
        return k;
    }

    /**
     * Attribute name at {@code k} ({@code (?<=['"\t\n\r\f /])[^\t\n\r\f />][^\t\n\r\f /=>]*}).
     *
     * @return name end, or -1 when no attribute name starts at {@code k}
     */
    private static int attrNameEnd(String s, int k) {
        if (k >= s.length() || k == 0 || "'\"\t\n\r\f /".indexOf(s.charAt(k - 1)) < 0) {
            return -1;
        }
        char c = s.charAt(k);
        if (ws5(c) || c == '/' || c == '>') {
            return -1;
        }
        int q = k + 1;
        while (q < s.length() && !ws5(s.charAt(q)) && "/=>".indexOf(s.charAt(q)) < 0) {
            q++;
        }
        return q;
    }

    /**
     * Optional value group {@code [\t\n\r\f ]*=[\t\n\r\f ]*('[^']*'|"[^"]*"|(?!['"])[^>\t\n\r\f ]*)} at
     * {@code e}.
     *
     * @return {group end, value start, value end}, or {@code null} when the group does not match
     */
    private static int[] valueGroup(String s, int e) {
        int n = s.length();
        int w = e;
        while (w < n && ws5(s.charAt(w))) {
            w++;
        }
        if (w >= n || s.charAt(w) != '=') {
            return null;
        }
        int v0 = w + 1;
        int v = v0;
        while (v < n && ws5(s.charAt(v))) {
            v++;
        }
        int r = valueAt(s, v);
        if (r >= 0) {
            return new int[] {r, v, r};
        }
        if (v > v0) {
            return new int[] {v - 1, v - 1, v - 1};
        }
        return null;
    }

    private static int valueAt(String s, int v) {
        int n = s.length();
        if (v < n && (s.charAt(v) == '\'' || s.charAt(v) == '"')) {
            int close = s.indexOf(s.charAt(v), v + 1);
            return close < 0 ? -1 : close + 1;
        }
        int q = v;
        while (q < n && s.charAt(q) != '>' && !ws5(s.charAt(q))) {
            q++;
        }
        return q;
    }

    /**
     * {@code attrfind_tolerant.match(s, k)}.
     *
     * @return {name start, name end, value start or -1, value end, match end}, or {@code null}
     */
    private static int[] attrfind(String s, int k) {
        int nameEnd = attrNameEnd(s, k);
        if (nameEnd < 0) {
            return null;
        }
        int[] vg = valueGroup(s, nameEnd);
        int after = vg == null ? nameEnd : vg[0];
        return new int[] {k, nameEnd, vg == null ? -1 : vg[1], vg == null ? -1 : vg[2], trailSlash(s, after)};
    }

    /** {@code locatetagend.match(s, p)}: end of the (possibly incomplete) tag starting with a letter at p. */
    private static int locatetagend(String s, int p) {
        int q = skipWsSlash(s, tagNameEnd(s, p));
        while (true) {
            int nameEnd = attrNameEnd(s, q);
            if (nameEnd < 0) {
                break;
            }
            int[] vg = valueGroup(s, nameEnd);
            q = skipWsSlash(s, vg == null ? nameEnd : vg[0]);
        }
        return q < s.length() && s.charAt(q) == '>' ? q + 1 : q;
    }

    // ---- position bookkeeping (_markupbase.ParserBase.updatepos) ----

    private int updatepos(String raw, int i, int j) {
        if (i >= j) {
            return j;
        }
        int nl = raw.lastIndexOf('\n', j - 1);
        if (nl >= i) {
            int count = 0;
            for (int k = i; k < j; k++) {
                if (raw.charAt(k) == '\n') {
                    count++;
                }
            }
            lineno += count;
            offset = (int) cpLen(raw, nl + 1, j);
        } else {
            offset += (int) cpLen(raw, i, j);
        }
        return j;
    }

    private static long cpLen(String s, int from, int to) {
        return s.codePointCount(from, to);
    }

    /** @return the index {@code count} code points before {@code end}, or 0 */
    private static int backCodePoints(String s, int end, int count) {
        int k = end;
        for (int c = 0; c < count && k > 0; c++) {
            k = s.offsetByCodePoints(k, -1);
        }
        return k;
    }

    // ---- overridable handlers ----

    /**
     * {@code handle_startendtag(tag, attrs)}: an XHTML-style empty tag; by default start then end.
     *
     * @param tag lowercased tag name
     * @param attrs {name, value-or-null} pairs
     */
    protected void handleStartEndTag(String tag, List<String[]> attrs) {
        handleStartTag(tag, attrs);
        handleEndTag(tag);
    }

    /**
     * {@code handle_starttag(tag, attrs)}.
     *
     * @param tag lowercased tag name
     * @param attrs {name, value-or-null} pairs; names lowercased, values unescaped
     */
    protected void handleStartTag(String tag, List<String[]> attrs) { }

    /**
     * {@code handle_endtag(tag)}.
     *
     * @param tag lowercased tag name
     */
    protected void handleEndTag(String tag) { }

    /**
     * {@code handle_charref(name)} (only with {@code convert_charrefs=False}).
     *
     * @param name reference body
     */
    protected void handleCharref(String name) { }

    /**
     * {@code handle_entityref(name)} (only with {@code convert_charrefs=False}).
     *
     * @param name entity name
     */
    protected void handleEntityref(String name) { }

    /**
     * {@code handle_data(data)}.
     *
     * @param data text
     */
    protected void handleData(String data) { }

    /**
     * {@code handle_comment(data)}.
     *
     * @param data comment body
     */
    protected void handleComment(String data) { }

    /**
     * {@code handle_decl(decl)}.
     *
     * @param decl declaration body
     */
    protected void handleDecl(String decl) { }

    /**
     * {@code handle_pi(data)}.
     *
     * @param data processing-instruction body
     */
    protected void handlePi(String data) { }

    /**
     * {@code unknown_decl(data)}.
     *
     * @param data declaration body (CDATA sections: {@code CDATA[...})
     */
    protected void unknownDecl(String data) { }
}
