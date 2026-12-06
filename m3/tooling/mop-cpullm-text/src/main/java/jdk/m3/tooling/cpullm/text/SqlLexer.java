// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Tokenizer for the {@link FacetSql} subset, following SQLite's lexical rules: case-insensitive keywords,
 * {@code --} and block comments, {@code '...'} strings with {@code ''} escapes. Lexing stops after the first
 * top-level {@code ;}; the rest is the statement tail that CPython inspects for a second statement. Tokens
 * SQLite accepts but this subset does not (quoted identifiers, blobs, reals, hex, other operators) throw
 * {@link FacetSql.UnsupportedSqlException}.
 */
final class SqlLexer {
    /** SQLite keywords (https://sqlite.org/lang_keywords.html); none may be used as a bare identifier here. */
    static final Set<String> KEYWORDS = Set.of("ABORT", "ACTION", "ADD", "AFTER", "ALL", "ALTER", "ALWAYS",
            "ANALYZE", "AND", "AS", "ASC", "ATTACH", "AUTOINCREMENT", "BEFORE", "BEGIN", "BETWEEN", "BY", "CASCADE",
            "CASE", "CAST", "CHECK", "COLLATE", "COLUMN", "COMMIT", "CONFLICT", "CONSTRAINT", "CREATE", "CROSS",
            "CURRENT", "CURRENT_DATE", "CURRENT_TIME", "CURRENT_TIMESTAMP", "DATABASE", "DEFAULT", "DEFERRABLE",
            "DEFERRED", "DELETE", "DESC", "DETACH", "DISTINCT", "DO", "DROP", "EACH", "ELSE", "END", "ESCAPE",
            "EXCEPT", "EXCLUDE", "EXCLUSIVE", "EXISTS", "EXPLAIN", "FAIL", "FILTER", "FIRST", "FOLLOWING", "FOR",
            "FOREIGN", "FROM", "FULL", "GENERATED", "GLOB", "GROUP", "GROUPS", "HAVING", "IF", "IGNORE",
            "IMMEDIATE", "IN", "INDEX", "INDEXED", "INITIALLY", "INNER", "INSERT", "INSTEAD", "INTERSECT", "INTO",
            "IS", "ISNULL", "JOIN", "KEY", "LAST", "LEFT", "LIKE", "LIMIT", "MATCH", "MATERIALIZED", "NATURAL",
            "NO", "NOT", "NOTHING", "NOTNULL", "NULL", "NULLS", "OF", "OFFSET", "ON", "OR", "ORDER", "OTHERS",
            "OUTER", "OVER", "PARTITION", "PLAN", "PRAGMA", "PRECEDING", "PRIMARY", "QUERY", "RAISE", "RANGE",
            "RECURSIVE", "REFERENCES", "REGEXP", "REINDEX", "RELEASE", "RENAME", "REPLACE", "RESTRICT",
            "RETURNING", "RIGHT", "ROLLBACK", "ROW", "ROWS", "SAVEPOINT", "SELECT", "SET", "TABLE", "TEMP",
            "TEMPORARY", "THEN", "TIES", "TO", "TRANSACTION", "TRIGGER", "UNBOUNDED", "UNION", "UNIQUE", "UPDATE",
            "USING", "VACUUM", "VALUES", "VIEW", "VIRTUAL", "WHEN", "WHERE", "WINDOW", "WITH", "WITHOUT");

    private final String s;
    private int pos;

    private SqlLexer(String s) {
        this.s = s;
    }

    /**
     * @param sql SQL text
     * @return tokens of the first statement; a final {@code ';'} token carries the tail start in {@code end}
     */
    static List<FacetSql.Tok> lex(String sql) {
        SqlLexer lx = new SqlLexer(sql);
        List<FacetSql.Tok> out = new ArrayList<>();
        while (true) {
            lx.skipTrivia();
            if (lx.pos >= sql.length()) {
                return out;
            }
            FacetSql.Tok t = lx.next();
            out.add(t);
            if (t.kind() == ';') {
                return out;
            }
        }
    }

    /** @return whether {@code tail} holds anything but whitespace and comments (CPython's lstrip_sql) */
    static boolean hasStatement(String tail) {
        SqlLexer lx = new SqlLexer(tail);
        lx.skipTrivia();
        return lx.pos < tail.length();
    }

    private void skipTrivia() {
        while (pos < s.length()) {
            char c = s.charAt(pos);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r') {
                pos++;
            } else if (s.startsWith("--", pos)) {
                int nl = s.indexOf('\n', pos);
                pos = nl < 0 ? s.length() : nl + 1;
            } else if (s.startsWith("/*", pos)) {
                int end = s.indexOf("*/", pos + 2);
                pos = end < 0 ? s.length() : end + 2;
            } else {
                return;
            }
        }
    }

    private FacetSql.Tok next() {
        int start = pos;
        char c = s.charAt(pos);
        if (isIdStart(c)) {
            while (pos < s.length() && isIdPart(s.charAt(pos))) {
                pos++;
            }
            return new FacetSql.Tok('I', s.substring(start, pos), start, pos);
        }
        if (c >= '0' && c <= '9') {
            while (pos < s.length() && s.charAt(pos) >= '0' && s.charAt(pos) <= '9') {
                pos++;
            }
            if (pos < s.length() && (isIdPart(s.charAt(pos)) || s.charAt(pos) == '.')) {
                throw new FacetSql.UnsupportedSqlException("numeric token at " + start);
            }
            return new FacetSql.Tok('N', s.substring(start, pos), start, pos);
        }
        if (c == '\'') {
            return string(start);
        }
        for (String op : List.of("==", "!=", "<>", "<=", ">=", "=", "<", ">", "(", ")", ",", "*", "-", "+")) {
            if (s.startsWith(op, pos)) {
                pos += op.length();
                return new FacetSql.Tok('O', op, start, pos);
            }
        }
        if (c == ';') {
            pos++;
            return new FacetSql.Tok(';', ";", start, pos);
        }
        throw new FacetSql.UnsupportedSqlException("token at " + start);
    }

    private FacetSql.Tok string(int start) {
        StringBuilder b = new StringBuilder();
        pos++;
        while (true) {
            if (pos >= s.length()) {
                throw new FacetSql.UnsupportedSqlException("unterminated string at " + start);
            }
            char c = s.charAt(pos++);
            if (c == '\'') {
                if (pos < s.length() && s.charAt(pos) == '\'') {
                    b.append('\'');
                    pos++;
                    continue;
                }
                return new FacetSql.Tok('S', b.toString(), start, pos);
            }
            b.append(c);
        }
    }

    private static boolean isIdStart(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_' || c >= 0x80;
    }

    private static boolean isIdPart(char c) {
        return isIdStart(c) || c >= '0' && c <= '9' || c == '$';
    }

    /** @return whether an identifier token is an SQLite keyword (case-insensitive) */
    static boolean isKeyword(String word) {
        return KEYWORDS.contains(word.toUpperCase(Locale.ROOT));
    }
}
