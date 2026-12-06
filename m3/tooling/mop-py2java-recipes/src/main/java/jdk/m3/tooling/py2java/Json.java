// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Minimal strict JSON reader for the front end's canonical AST file; typed values, no unchecked casts. */
sealed interface Json permits Json.Obj, Json.Arr, Json.Str, Json.Num, Json.Bool, Json.Null {

    /** JSON object (insertion-ordered). */
    record Obj(Map<String, Json> fields) implements Json { }

    /** JSON array. */
    record Arr(List<Json> items) implements Json { }

    /** JSON string. */
    record Str(String value) implements Json { }

    /** JSON number (lexeme kept exactly). */
    record Num(String lexeme) implements Json { }

    /** JSON boolean. */
    record Bool(boolean value) implements Json { }

    /** JSON null. */
    record Null() implements Json { }

    /** @return the parsed document */
    static Json parse(String text) {
        Parser p = new Parser(text);
        Json v = p.value();
        p.ws();
        if (p.pos != text.length()) {
            throw new IllegalArgumentException("trailing data at " + p.pos);
        }
        return v;
    }

    /** Recursive-descent parser. */
    final class Parser {
        private final String s;
        private int pos;

        Parser(String s) {
            this.s = s;
        }

        void ws() {
            while (pos < s.length() && " \t\r\n".indexOf(s.charAt(pos)) >= 0) {
                pos++;
            }
        }

        Json value() {
            ws();
            char c = s.charAt(pos);
            switch (c) {
                case '{' -> {
                    return object();
                }
                case '[' -> {
                    return array();
                }
                case '"' -> {
                    return new Str(string());
                }
                case 't' -> {
                    pos += 4;
                    return new Bool(true);
                }
                case 'f' -> {
                    pos += 5;
                    return new Bool(false);
                }
                case 'n' -> {
                    pos += 4;
                    return new Null();
                }
                default -> {
                    int start = pos;
                    while (pos < s.length() && "+-0123456789.eE".indexOf(s.charAt(pos)) >= 0) {
                        pos++;
                    }
                    return new Num(s.substring(start, pos));
                }
            }
        }

        private Obj object() {
            Map<String, Json> m = new LinkedHashMap<>();
            pos++;
            ws();
            if (s.charAt(pos) == '}') {
                pos++;
                return new Obj(m);
            }
            while (true) {
                ws();
                String key = string();
                ws();
                pos++;
                m.put(key, value());
                ws();
                if (s.charAt(pos++) == '}') {
                    return new Obj(m);
                }
            }
        }

        private Arr array() {
            List<Json> l = new ArrayList<>();
            pos++;
            ws();
            if (s.charAt(pos) == ']') {
                pos++;
                return new Arr(l);
            }
            while (true) {
                l.add(value());
                ws();
                if (s.charAt(pos++) == ']') {
                    return new Arr(l);
                }
            }
        }

        private String string() {
            pos++;
            StringBuilder b = new StringBuilder();
            while (s.charAt(pos) != '"') {
                char c = s.charAt(pos++);
                if (c != '\\') {
                    b.append(c);
                    continue;
                }
                char e = s.charAt(pos++);
                switch (e) {
                    case 'n' -> b.append('\n');
                    case 'r' -> b.append('\r');
                    case 't' -> b.append('\t');
                    case 'b' -> b.append('\b');
                    case 'f' -> b.append('\f');
                    case 'u' -> {
                        b.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                        pos += 4;
                    }
                    default -> b.append(e);
                }
            }
            pos++;
            return b.toString();
        }
    }
}
