// SPDX-License-Identifier: Apache-2.0
// Translated from cpullm_next.py (_paragraph_records); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.build;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.summary.PyRegex;

/** Blank-line paragraph units of text files, with exact byte spans, or a {@code NON_UTF8_TEXT} diagnostic. */
public final class ParagraphRecords {
    private static final Pattern LIST_MARK = PyRegex.compile("(?:[-*+]|" + PyRegex.D + "+[.)])" + PyRegex.S + "+");

    private ParagraphRecords() { }

    /** Records and diagnostics of one file. */
    public record Result(List<Map<String, Object>> records, List<Map<String, Object>> diagnostics) { }

    /** {@code _paragraph_records(path, root)} over the file bytes. */
    public static Result of(String rel, byte[] raw) {
        String sourceHash = Sha.bytes(raw);
        Map<String, Object> error = utf8Error(raw);
        if (error != null) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("path", rel);
            d.putAll(error);
            return new Result(List.of(), List.of(d));
        }
        List<Map<String, Object>> records = new ArrayList<>();
        int offset = 0;
        int paraStart = -1;
        int paraStartLine = 1;
        int lineNo = 1;
        int n = raw.length;
        int i = 0;
        while (i < n) {
            int j = i;
            while (j < n && raw[j] != '\n' && raw[j] != '\r') {
                j++;
            }
            if (j < n) {
                j += raw[j] == '\r' && j + 1 < n && raw[j + 1] == '\n' ? 2 : 1;
            }
            boolean content = false;
            for (int k = i; k < j; k++) {
                byte b = raw[k];
                if (b != '\r' && b != '\n' && b != ' ' && b != '\t') {
                    content = true;
                    break;
                }
            }
            if (content) {
                if (paraStart < 0) {
                    paraStart = offset;
                    paraStartLine = lineNo;
                }
            } else if (paraStart >= 0) {
                flush(records, rel, raw, paraStart, offset, paraStartLine, lineNo - 1, sourceHash);
                paraStart = -1;
            }
            offset += j - i;
            lineNo++;
            i = j;
        }
        if (paraStart >= 0) {
            flush(records, rel, raw, paraStart, n, paraStartLine, lineNo - 1, sourceHash);
        }
        return new Result(records, List.of());
    }

    private static void flush(List<Map<String, Object>> records, String rel, byte[] raw, int start, int endOffset,
            int startLine, int endLine, String sourceHash) {
        int end = endOffset;
        while (end > start && (raw[end - 1] == '\r' || raw[end - 1] == '\n')) {
            end--;
        }
        boolean nonBlank = false;
        for (int k = start; k < end; k++) {
            byte b = raw[k];
            if (!(b == ' ' || b == '\t' || b == '\n' || b == '\r' || b == 0x0b || b == 0x0c)) {
                nonBlank = true;
                break;
            }
        }
        if (!nonBlank) {
            return;
        }
        String text = new String(raw, start, end - start, StandardCharsets.UTF_8);
        String stripped = PyStr.lstrip(text);
        String kind = "paragraph";
        if (stripped.startsWith("#")) {
            kind = "heading";
        } else if (LIST_MARK.matcher(stripped).lookingAt()) {
            kind = "list";
        } else if (stripped.startsWith("```") || stripped.startsWith("~~~")) {
            kind = "code";
        }
        String sliceSha = Sha.bytes(raw, start, end);
        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("path", rel);
        identity.put("start", start);
        identity.put("end", endOffset);
        identity.put("sha256", sliceSha);
        String unitId = Sha.json(identity);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("unit_id", unitId);
        r.put("path", rel);
        r.put("boundary", kind);
        r.put("kind", kind);
        r.put("section_path", new ArrayList<Object>(List.of(rel)));
        r.put("symbol_path", new ArrayList<Object>());
        r.put("text", PyStr.strip(text));
        r.put("raw_text", text);
        r.put("byte_start", start);
        r.put("byte_end", end);
        r.put("byte_len", end - start);
        r.put("start_line", startLine);
        r.put("end_line", endLine);
        r.put("raw_sha256", sliceSha);
        r.put("source_sha256", sourceHash);
        records.add(r);
    }

    /** @return CPython's strict UTF-8 {@code UnicodeDecodeError} fields for the first error, or {@code null} */
    static Map<String, Object> utf8Error(byte[] b) {
        int n = b.length;
        int i = 0;
        while (i < n) {
            int lead = b[i] & 0xff;
            if (lead < 0x80) {
                i++;
                continue;
            }
            int need = lead >= 0xc2 && lead <= 0xdf ? 1 : lead >= 0xe0 && lead <= 0xef ? 2
                    : lead >= 0xf0 && lead <= 0xf4 ? 3 : -1;
            if (need < 0) {
                return error(b, i, i + 1, "invalid start byte");
            }
            for (int k = 0; k < need; k++) {
                int j = i + 1 + k;
                if (j >= n) {
                    return error(b, i, n, "unexpected end of data");
                }
                int lo = k == 0 && lead == 0xe0 ? 0xa0 : k == 0 && lead == 0xf0 ? 0x90 : 0x80;
                int hi = k == 0 && lead == 0xed ? 0x9f : k == 0 && lead == 0xf4 ? 0x8f : 0xbf;
                int c = b[j] & 0xff;
                if (c < lo || c > hi) {
                    return error(b, i, i + 1 + k, "invalid continuation byte");
                }
            }
            i += need + 1;
        }
        return null;
    }

    private static Map<String, Object> error(byte[] b, int start, int end, String reason) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("code", "NON_UTF8_TEXT");
        d.put("byte_start", start);
        d.put("byte_end", end);
        String message = end - start == 1
                ? String.format("'utf-8' codec can't decode byte 0x%02x in position %d: %s", b[start] & 0xff, start, reason)
                : String.format("'utf-8' codec can't decode bytes in position %d-%d: %s", start, end - 1, reason);
        d.put("message", message);
        return d;
    }
}
