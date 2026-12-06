// SPDX-License-Identifier: Apache-2.0
// Translated from CPython 3.15.2 Lib/urllib/parse.py (PSF-2.0 original); behaviour port, not a copy.
package jdk.m3.tooling.cpullm.text;

import java.io.ByteArrayOutputStream;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The parts of CPython 3.15 {@code urllib.parse} used by the web-summary port: {@code urlsplit} (with its
 * WHATWG stripping, scheme rules, bracketed-host validation including the {@code ipaddress} checks, and the
 * NFKC netloc check), the {@code query} and {@code hostname} of {@code urlparse}, {@code parse_qs} with its
 * defaults, and {@code unquote} / {@code unquote_plus} with {@code encoding="utf-8", errors="replace"}.
 * Invalid input raises {@link PyException} {@code ValueError} with CPython's message.
 */
public final class PyUrl {
    private static final String SCHEME_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789+-.";
    private static final Pattern IPV_FUTURE = PyRegex.compile("[vV][a-fA-F0-9]+\\..+");
    private static final String HEX = "0123456789ABCDEFabcdef";

    /**
     * {@code urlsplit(url)} result with {@code missing_as_none=False} (absent parts are empty).
     *
     * @param scheme lowercased scheme
     * @param netloc network location
     * @param path path
     * @param query query
     * @param fragment fragment
     */
    public record SplitResult(String scheme, String netloc, String path, String query, String fragment) { }

    private PyUrl() { }

    /**
     * {@code urllib.parse.urlsplit(url)}.
     *
     * @param url URL text
     * @return the five components
     */
    public static SplitResult urlsplit(String url) {
        int lead = 0;
        while (lead < url.length() && url.charAt(lead) <= 0x20) {
            lead++;
        }
        String u = url.substring(lead).replace("\t", "").replace("\r", "").replace("\n", "");
        String scheme = "";
        String netloc = null;
        String query = "";
        String fragment = "";
        int i = u.indexOf(':');
        if (i > 0 && isAsciiAlpha(u.charAt(0)) && allSchemeChars(u, i)) {
            scheme = u.substring(0, i).toLowerCase(java.util.Locale.ROOT);
            u = u.substring(i + 1);
        }
        if (u.startsWith("//")) {
            int delim = u.length();
            for (char c : new char[] {'/', '?', '#'}) {
                int w = u.indexOf(c, 2);
                if (w >= 0) {
                    delim = Math.min(delim, w);
                }
            }
            netloc = u.substring(2, delim);
            u = u.substring(delim);
            boolean open = netloc.indexOf('[') >= 0;
            boolean close = netloc.indexOf(']') >= 0;
            if (open != close) {
                throw PyException.valueError("Invalid IPv6 URL");
            }
            if (open) {
                checkBracketedNetloc(netloc);
            }
        }
        int hash = u.indexOf('#');
        if (hash >= 0) {
            fragment = u.substring(hash + 1);
            u = u.substring(0, hash);
        }
        int q = u.indexOf('?');
        if (q >= 0) {
            query = u.substring(q + 1);
            u = u.substring(0, q);
        }
        checkNetloc(netloc);
        return new SplitResult(scheme, netloc == null ? "" : netloc, u, query, fragment);
    }

    /** @return {@code urlparse(url).query} */
    public static String query(String url) {
        return urlsplit(url).query();
    }

    /** @return {@code urlparse(url).hostname}, or {@code null} for Python's {@code None} */
    public static String hostname(String url) {
        String netloc = urlsplit(url).netloc();
        String hostinfo = netloc.substring(netloc.lastIndexOf('@') + 1);
        int br = hostinfo.indexOf('[');
        String host;
        if (br >= 0) {
            String bracketed = hostinfo.substring(br + 1);
            int end = bracketed.indexOf(']');
            host = end < 0 ? bracketed : bracketed.substring(0, end);
        } else {
            int colon = hostinfo.indexOf(':');
            host = colon < 0 ? hostinfo : hostinfo.substring(0, colon);
        }
        if (host.isEmpty()) {
            return null;
        }
        int pct = host.indexOf('%');
        return pct < 0 ? PyText.lower(host) : PyText.lower(host.substring(0, pct)) + host.substring(pct);
    }

    /**
     * {@code urllib.parse.parse_qs(qs)}: blank values dropped, non-strict, UTF-8 with replacement, {@code &}.
     *
     * @param qs query string
     * @return names in first-seen order, each with its values
     */
    public static Map<String, List<String>> parseQs(String qs) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (qs.isEmpty()) {
            return out;
        }
        for (String nameValue : PyText.split(qs, "&")) {
            if (nameValue.isEmpty()) {
                continue;
            }
            int eq = nameValue.indexOf('=');
            String name = eq < 0 ? nameValue : nameValue.substring(0, eq);
            String value = eq < 0 ? "" : nameValue.substring(eq + 1);
            if (!value.isEmpty()) {
                out.computeIfAbsent(unquotePlus(name), k -> new ArrayList<>()).add(unquotePlus(value));
            }
        }
        return out;
    }

    /** @return {@code unquote_plus(s)}: {@code +} becomes a space, then {@link #unquote(String)} */
    public static String unquotePlus(String s) {
        return unquote(s.replace('+', ' '));
    }

    /**
     * {@code urllib.parse.unquote(s)}: each run of ASCII characters is percent-decoded to bytes and decoded as
     * UTF-8 with replacement; non-ASCII characters pass through unchanged.
     *
     * @param s text
     * @return unquoted text
     */
    public static String unquote(String s) {
        if (s.indexOf('%') < 0) {
            return s;
        }
        StringBuilder out = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            int start = i;
            while (i < s.length() && s.charAt(i) >= 0x80) {
                i++;
            }
            out.append(s, start, i);
            start = i;
            while (i < s.length() && s.charAt(i) < 0x80) {
                i++;
            }
            if (i > start) {
                out.append(decodeReplace(unquoteBytes(s.substring(start, i))));
            }
        }
        return out.toString();
    }

    /** {@code _unquote_impl} for an ASCII string. */
    private static byte[] unquoteBytes(String ascii) {
        byte[] raw = ascii.getBytes(StandardCharsets.US_ASCII);
        List<String> bits = PyText.split(ascii, "%");
        if (bits.size() == 1) {
            return raw;
        }
        ByteArrayOutputStream res = new ByteArrayOutputStream(raw.length);
        res.writeBytes(bits.get(0).getBytes(StandardCharsets.US_ASCII));
        for (String item : bits.subList(1, bits.size())) {
            if (item.length() >= 2 && HEX.indexOf(item.charAt(0)) >= 0 && HEX.indexOf(item.charAt(1)) >= 0) {
                res.write(Integer.parseInt(item.substring(0, 2), 16));
                res.writeBytes(item.substring(2).getBytes(StandardCharsets.US_ASCII));
            } else {
                res.write('%');
                res.writeBytes(item.getBytes(StandardCharsets.US_ASCII));
            }
        }
        return res.toByteArray();
    }

    private static String decodeReplace(byte[] bytes) {
        try {
            return PyIO.decode(bytes, PyIO.Errors.REPLACE);
        } catch (CharacterCodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isAsciiAlpha(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    private static boolean allSchemeChars(String u, int end) {
        for (int k = 0; k < end; k++) {
            if (SCHEME_CHARS.indexOf(u.charAt(k)) < 0) {
                return false;
            }
        }
        return true;
    }

    /** {@code _checknetloc}: reject netlocs whose NFKC form introduces {@code / ? # @ :}. */
    private static void checkNetloc(String netloc) {
        if (netloc == null || netloc.isEmpty() || isAscii(netloc)) {
            return;
        }
        String n = netloc.replace("@", "").replace(":", "").replace("#", "").replace("?", "");
        String n2 = PyUnicode.nfkc(n);
        if (n.equals(n2)) {
            return;
        }
        for (char c : "/?#@:".toCharArray()) {
            if (n2.indexOf(c) >= 0) {
                throw PyException.valueError("netloc '" + netloc + "' contains invalid characters under NFKC"
                        + " normalization");
            }
        }
    }

    private static boolean isAscii(String s) {
        for (int k = 0; k < s.length(); k++) {
            if (s.charAt(k) >= 0x80) {
                return false;
            }
        }
        return true;
    }

    /** {@code _check_bracketed_netloc}. */
    private static void checkBracketedNetloc(String netloc) {
        String hostPort = netloc.substring(netloc.lastIndexOf('@') + 1);
        int br = hostPort.indexOf('[');
        String host;
        if (br >= 0) {
            if (br > 0) {
                throw PyException.valueError("Invalid IPv6 URL");
            }
            String bracketed = hostPort.substring(br + 1);
            int end = bracketed.indexOf(']');
            host = end < 0 ? bracketed : bracketed.substring(0, end);
            String port = end < 0 ? "" : bracketed.substring(end + 1);
            if (!port.isEmpty() && !port.startsWith(":")) {
                throw PyException.valueError("Invalid IPv6 URL");
            }
        } else {
            int colon = hostPort.indexOf(':');
            host = colon < 0 ? hostPort : hostPort.substring(0, colon);
        }
        checkBracketedHost(host);
    }

    /** {@code _check_bracketed_host}: an IPvFuture literal or an IPv6 address ({@code ipaddress} rules). */
    private static void checkBracketedHost(String host) {
        if (host.startsWith("v") || host.startsWith("V")) {
            if (!IPV_FUTURE.matcher(host).matches()) {
                throw PyException.valueError("IPvFuture address is invalid");
            }
            return;
        }
        if (isIpv4(host)) {
            throw PyException.valueError("An IPv4 address cannot be in brackets");
        }
        if (!isIpv6(host)) {
            throw PyException.valueError(repr(host) + " does not appear to be an IPv4 or IPv6 address");
        }
    }

    /** {@code IPv4Address(s)} succeeds. */
    static boolean isIpv4(String s) {
        if (s.isEmpty() || s.indexOf('/') >= 0) {
            return false;
        }
        List<String> octets = PyText.split(s, ".");
        if (octets.size() != 4) {
            return false;
        }
        for (String o : octets) {
            if (o.isEmpty() || o.length() > 3 || !o.chars().allMatch(c -> c >= '0' && c <= '9')
                    || !o.equals("0") && o.charAt(0) == '0' || Integer.parseInt(o) > 255) {
                return false;
            }
        }
        return true;
    }

    /** {@code IPv6Address(s)} succeeds (scope id, embedded IPv4, {@code ::} rules, hextets). */
    static boolean isIpv6(String s) {
        if (s.indexOf('/') >= 0) {
            return false;
        }
        String addr = s;
        int pct = s.indexOf('%');
        if (pct >= 0) {
            String scope = s.substring(pct + 1);
            if (scope.isEmpty() || scope.indexOf('%') >= 0) {
                return false;
            }
            addr = s.substring(0, pct);
        }
        if (addr.isEmpty() || addr.codePointCount(0, addr.length()) > 45) {
            return false;
        }
        List<String> parts = splitMax(addr, ':', 9);
        if (parts.size() < 3) {
            return false;
        }
        if (parts.get(parts.size() - 1).indexOf('.') >= 0) {
            String v4 = parts.remove(parts.size() - 1);
            if (!isIpv4(v4)) {
                return false;
            }
            parts.add("0");
            parts.add("0");
        }
        if (parts.size() > 9) {
            return false;
        }
        return hextetsValid(parts);
    }

    private static boolean hextetsValid(List<String> parts) {
        int skip = -1;
        for (int k = 1; k < parts.size() - 1; k++) {
            if (parts.get(k).isEmpty()) {
                if (skip >= 0) {
                    return false;
                }
                skip = k;
            }
        }
        int hi;
        int lo;
        if (skip >= 0) {
            hi = skip;
            lo = parts.size() - skip - 1;
            if (parts.get(0).isEmpty() && --hi != 0) {
                return false;
            }
            if (parts.get(parts.size() - 1).isEmpty() && --lo != 0) {
                return false;
            }
            if (8 - (hi + lo) < 1) {
                return false;
            }
        } else {
            if (parts.size() != 8 || parts.get(0).isEmpty() || parts.get(parts.size() - 1).isEmpty()) {
                return false;
            }
            hi = parts.size();
            lo = 0;
        }
        for (int k = 0; k < hi; k++) {
            if (!hextet(parts.get(k))) {
                return false;
            }
        }
        for (int k = parts.size() - lo; k < parts.size(); k++) {
            if (!hextet(parts.get(k))) {
                return false;
            }
        }
        return true;
    }

    private static boolean hextet(String h) {
        return !h.isEmpty() && h.length() <= 4 && h.chars().allMatch(c -> HEX.indexOf(c) >= 0);
    }

    /** {@code s.split(sep, maxsplit)}. */
    private static List<String> splitMax(String s, char sep, int maxsplit) {
        List<String> out = new ArrayList<>();
        int from = 0;
        int at;
        while (out.size() < maxsplit && (at = s.indexOf(sep, from)) >= 0) {
            out.add(s.substring(from, at));
            from = at + 1;
        }
        out.add(s.substring(from));
        return out;
    }

    /**
     * {@code repr(s)} for a {@code str}: quote choice, backslash escapes and hex escapes (x, u and U forms) for
     * non-printable characters ({@code str.isprintable()} by general category, Java 21 Unicode tables).
     *
     * @param s text
     * @return Python repr
     */
    static String repr(String s) {
        char quote = s.indexOf('\'') >= 0 && s.indexOf('"') < 0 ? '"' : '\'';
        StringBuilder b = new StringBuilder().append(quote);
        for (int k = 0; k < s.length(); ) {
            int cp = s.codePointAt(k);
            k += Character.charCount(cp);
            if (cp == quote || cp == '\\') {
                b.append('\\').append((char) cp);
            } else if (cp == '\t') {
                b.append("\\t");
            } else if (cp == '\n') {
                b.append("\\n");
            } else if (cp == '\r') {
                b.append("\\r");
            } else if (cp < 0x20 || cp == 0x7f) {
                b.append(String.format("\\x%02x", cp));
            } else if (cp < 0x7f || printable(cp)) {
                b.appendCodePoint(cp);
            } else if (cp <= 0xff) {
                b.append(String.format("\\x%02x", cp));
            } else if (cp <= 0xffff) {
                b.append(String.format("\\u%04x", cp));
            } else {
                b.append(String.format("\\U%08x", cp));
            }
        }
        return b.append(quote).toString();
    }

    private static boolean printable(int cp) {
        int t = Character.getType(cp);
        return !(t == Character.CONTROL || t == Character.FORMAT || t == Character.SURROGATE
                || t == Character.PRIVATE_USE || t == Character.UNASSIGNED || t == Character.LINE_SEPARATOR
                || t == Character.PARAGRAPH_SEPARATOR || t == Character.SPACE_SEPARATOR);
    }
}
