// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * In-memory evaluator for the SQL subset used over {@code facets_db} tables ({@code facet} and {@code term}),
 * reproducing CPython {@code sqlite3} (SQLite 3.53) results for that subset.
 *
 * <p>Supported: one {@code SELECT} with a result list of {@code *}, column names, integer or string literals
 * and {@code COUNT(*)} (alone), each with an optional {@code AS} alias; {@code FROM facet|term}; {@code WHERE}
 * with {@code AND}, {@code OR}, {@code NOT}, parentheses, the comparisons {@code = == != <> < <= > >=} and
 * {@code [NOT] LIKE} between two operands (column or literal), with SQLite type affinity; {@code ORDER BY}
 * result aliases, column names or 1-based positions with {@code ASC|DESC} (ties keep insertion order, as
 * observed in SQLite); {@code LIMIT n [OFFSET m]} and {@code LIMIT m, n}; comments and a trailing {@code ;}.
 * Errors reproduced verbatim: {@code no such table}, {@code no such column}, {@code ORDER BY term out of
 * range} ({@code OperationalError}) and more than one statement ({@code ProgrammingError}). Anything else
 * throws {@link UnsupportedSqlException}: it is held, never approximated.
 */
public final class FacetSql {
    /**
     * Query result.
     *
     * @param columns column names (SQLite's names, aliases as written)
     * @param rows rows of {@link String} or {@link Long} cells
     */
    public record Result(List<String> columns, List<List<Object>> rows) { }

    /** An SQLite error that CPython raises as {@code sqlite3.Error}; the message is SQLite's text. */
    public static final class SqlException extends Exception {
        private static final long serialVersionUID = 1L;
        private final String pythonType;

        SqlException(String pythonType, String message) {
            super(message);
            this.pythonType = pythonType;
        }

        /**
         * Returns the CPython exception class name.
         *
         * @return {@code OperationalError} or {@code ProgrammingError}
         */
        public String pythonType() {
            return pythonType;
        }
    }

    /** SQL outside the supported subset; deliberately not approximated. */
    public static final class UnsupportedSqlException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        UnsupportedSqlException(String message) {
            super("unsupported SQL subset: " + message);
        }
    }

    private static final String WS = " \t\n\f\r";

    private enum Affinity { TEXT, INTEGER, NONE }

    private record Table(String name, List<String> columns, List<Affinity> affinity, List<List<Object>> rows) { }

    private FacetSql() { }

    /**
     * Executes {@code sql} against the {@code facets_db} tables.
     *
     * @param tables facet and term rows in insert order
     * @param sql SQL text
     * @return the result
     * @throws SqlException SQLite-equivalent error
     */
    public static Result execute(FractalFacets.FacetTables tables, String sql) throws SqlException {
        List<Tok> toks = SqlLexer.lex(sql);
        if (toks.isEmpty()) {
            return new Result(List.of(), List.of());
        }
        SqlParser p = new SqlParser(toks, sql);
        SqlParser.Select s = p.select();
        Table t = table(tables, s.table());
        Result r = run(s, t);
        if (p.hasMoreStatements()) {
            throw new SqlException("ProgrammingError", "You can only execute one statement at a time.");
        }
        return r;
    }

    private static Table table(FractalFacets.FacetTables tables, String name) throws SqlException {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.equals("facet")) {
            return new Table("facet", List.of("path", "chars", "words", "sentences", "source_sha256"),
                    List.of(Affinity.TEXT, Affinity.INTEGER, Affinity.INTEGER, Affinity.INTEGER, Affinity.TEXT),
                    widen(tables.facets()));
        }
        if (n.equals("term")) {
            return new Table("term", List.of("path", "term", "count"),
                    List.of(Affinity.TEXT, Affinity.TEXT, Affinity.INTEGER), widen(tables.terms()));
        }
        throw new SqlException("OperationalError", "no such table: " + name);
    }

    private static List<List<Object>> widen(List<List<Object>> rows) {
        List<List<Object>> out = new ArrayList<>(rows.size());
        for (List<Object> row : rows) {
            List<Object> r = new ArrayList<>(row.size());
            for (Object v : row) {
                r.add(v instanceof Integer i ? Long.valueOf(i) : v);
            }
            out.add(r);
        }
        return out;
    }

    private static Result run(SqlParser.Select s, Table t) throws SqlException {
        List<SqlParser.Item> items = expandStar(s.items(), t);
        List<String> names = new ArrayList<>();
        for (SqlParser.Item it : items) {
            names.add(it.alias() != null ? it.alias() : it.expr().kind() == Expr.Kind.COLUMN
                    ? t.columns().get(columnIndex(t, it.expr().text())) : it.span());
        }
        if (s.where() != null) {
            check(s.where(), t);
        }
        boolean aggregate = items.stream().anyMatch(it -> it.expr().kind() == Expr.Kind.COUNT_STAR);
        if (aggregate && (items.size() != 1 || !s.orderBy().isEmpty())) {
            throw new UnsupportedSqlException("COUNT(*) must be the only result column, without ORDER BY");
        }
        List<int[]> order = resolveOrder(s, items, names, t);
        List<List<Object>> matched = new ArrayList<>();
        for (List<Object> row : t.rows()) {
            if (s.where() == null || truth(s.where(), row, t)) {
                matched.add(row);
            }
        }
        if (aggregate) {
            List<List<Object>> one = new ArrayList<>();
            one.add(new ArrayList<>(List.of((Object) Long.valueOf(matched.size()))));
            return new Result(names, limit(one, s));
        }
        if (!order.isEmpty()) {
            matched.sort(rowOrder(order, items, t));
        }
        List<List<Object>> out = new ArrayList<>();
        for (List<Object> row : limit(matched, s)) {
            List<Object> r = new ArrayList<>();
            for (SqlParser.Item it : items) {
                r.add(value(it.expr(), row, t));
            }
            out.add(r);
        }
        return new Result(names, out);
    }

    private static List<SqlParser.Item> expandStar(List<SqlParser.Item> items, Table t) {
        List<SqlParser.Item> out = new ArrayList<>();
        for (SqlParser.Item it : items) {
            if (it.expr() == null) {
                t.columns().forEach(c -> out.add(new SqlParser.Item(Expr.column(c), null, c)));
            } else {
                out.add(it);
            }
        }
        return out;
    }

    private static void check(Expr e, Table t) throws SqlException {
        switch (e.kind()) {
            case COLUMN -> columnIndex(t, e.text());
            case COUNT_STAR -> throw new UnsupportedSqlException("aggregate in WHERE");
            case AND, OR, CMP, LIKE, NOT_LIKE -> {
                check(e.left(), t);
                check(e.right(), t);
            }
            case NOT -> check(e.left(), t);
            default -> { }
        }
    }

    private static int columnIndex(Table t, String name) throws SqlException {
        for (int i = 0; i < t.columns().size(); i++) {
            if (t.columns().get(i).equalsIgnoreCase(name)) {
                return i;
            }
        }
        throw new SqlException("OperationalError", "no such column: " + name);
    }

    /** Each entry: {item index or -1, table column index or -1, descending 0/1}. */
    private static List<int[]> resolveOrder(SqlParser.Select s, List<SqlParser.Item> items, List<String> names,
            Table t) throws SqlException {
        List<int[]> out = new ArrayList<>();
        for (int k = 0; k < s.orderBy().size(); k++) {
            SqlParser.Order o = s.orderBy().get(k);
            int desc = o.desc() ? 1 : 0;
            if (o.position() != null) {
                long pos = o.position();
                if (pos < 1 || pos > items.size()) {
                    throw new SqlException("OperationalError", ordinal(k + 1) + " ORDER BY term out of range"
                            + " - should be between 1 and " + items.size());
                }
                out.add(new int[] {(int) pos - 1, -1, desc});
                continue;
            }
            int alias = -1;
            for (int i = 0; i < items.size() && alias < 0; i++) {
                if (items.get(i).alias() != null && items.get(i).alias().equalsIgnoreCase(o.name())) {
                    alias = i;
                }
            }
            out.add(alias >= 0 ? new int[] {alias, -1, desc} : new int[] {-1, columnIndex(t, o.name()), desc});
        }
        return out;
    }

    private static String ordinal(int n) {
        String suffix = n % 100 / 10 == 1 ? "th" : switch (n % 10) {
            case 1 -> "st";
            case 2 -> "nd";
            case 3 -> "rd";
            default -> "th";
        };
        return n + suffix;
    }

    private static Comparator<List<Object>> rowOrder(List<int[]> order, List<SqlParser.Item> items, Table t) {
        return (a, b) -> {
            for (int[] o : order) {
                Object va = o[0] >= 0 ? value(items.get(o[0]).expr(), a, t) : a.get(o[1]);
                Object vb = o[0] >= 0 ? value(items.get(o[0]).expr(), b, t) : b.get(o[1]);
                int c = compareValues(va, vb);
                if (c != 0) {
                    return o[2] == 1 ? -c : c;
                }
            }
            return 0;
        };
    }

    private static List<List<Object>> limit(List<List<Object>> rows, SqlParser.Select s) {
        long offset = s.offset() == null ? 0 : Math.max(0, s.offset());
        long count = s.limit() == null || s.limit() < 0 ? Long.MAX_VALUE : s.limit();
        int from = (int) Math.min(rows.size(), offset);
        int to = (int) Math.min(rows.size(), from + Math.min(count, rows.size()));
        return rows.subList(from, to);
    }

    private static Object value(Expr e, List<Object> row, Table t) {
        return switch (e.kind()) {
            case COLUMN -> row.get(columnIndexUnchecked(t, e.text()));
            case INT, STR -> e.literal();
            default -> throw new UnsupportedSqlException("expression in result list");
        };
    }

    private static int columnIndexUnchecked(Table t, String name) {
        try {
            return columnIndex(t, name);
        } catch (SqlException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Affinity affinity(Expr e, Table t) {
        return e.kind() == Expr.Kind.COLUMN ? t.affinity().get(columnIndexUnchecked(t, e.text())) : Affinity.NONE;
    }

    private static boolean truth(Expr e, List<Object> row, Table t) {
        return switch (e.kind()) {
            case AND -> truth(e.left(), row, t) && truth(e.right(), row, t);
            case OR -> truth(e.left(), row, t) || truth(e.right(), row, t);
            case NOT -> !truth(e.left(), row, t);
            case LIKE, NOT_LIKE -> like(text(value(e.right(), row, t)), text(value(e.left(), row, t)))
                    == (e.kind() == Expr.Kind.LIKE);
            case CMP -> compare(e, row, t);
            default -> throw new UnsupportedSqlException("bare operand used as a condition");
        };
    }

    private static boolean compare(Expr e, List<Object> row, Table t) {
        Object l = value(e.left(), row, t);
        Object r = value(e.right(), row, t);
        Affinity la = affinity(e.left(), t);
        Affinity ra = affinity(e.right(), t);
        if (la == Affinity.INTEGER && ra != Affinity.INTEGER) {
            r = numeric(r);
        } else if (ra == Affinity.INTEGER && la != Affinity.INTEGER) {
            l = numeric(l);
        } else if (la == Affinity.TEXT && ra == Affinity.NONE) {
            r = text(r);
        } else if (ra == Affinity.TEXT && la == Affinity.NONE) {
            l = text(l);
        }
        int c = compareValues(l, r);
        return switch (e.text()) {
            case "=", "==" -> c == 0;
            case "!=", "<>" -> c != 0;
            case "<" -> c < 0;
            case "<=" -> c <= 0;
            case ">" -> c > 0;
            default -> c >= 0;
        };
    }

    /**
     * SQLite NUMERIC affinity: text that is a well-formed integer literal becomes INTEGER (REAL when it does
     * not fit in 64 bits), a well-formed real literal becomes REAL; ASCII spaces around it are allowed.
     */
    private static Object numeric(Object v) {
        if (v instanceof String s) {
            String x = asciiTrim(s);
            if (x.matches("[+-]?[0-9]+")) {
                java.math.BigInteger n = new java.math.BigInteger(x.startsWith("+") ? x.substring(1) : x);
                return n.bitLength() < 64 ? (Object) n.longValue() : (Object) Double.parseDouble(x);
            }
            if (x.matches("[+-]?([0-9]+\\.?[0-9]*|\\.[0-9]+)([eE][+-]?[0-9]+)?")) {
                return Double.parseDouble(x);
            }
        }
        return v;
    }

    private static String asciiTrim(String s) {
        int a = 0;
        int b = s.length();
        while (a < b && WS.indexOf(s.charAt(a)) >= 0) {
            a++;
        }
        while (b > a && WS.indexOf(s.charAt(b - 1)) >= 0) {
            b--;
        }
        return s.substring(a, b);
    }

    private static String text(Object v) {
        return v instanceof String s ? s : String.valueOf(v);
    }

    /** SQLite ordering of this subset's storage classes: numbers (exactly) before TEXT; TEXT by BINARY collation. */
    private static int compareValues(Object a, Object b) {
        if (a instanceof Long x && b instanceof Long y) {
            return Long.compare(x, y);
        }
        boolean na = a instanceof Long || a instanceof Double;
        boolean nb = b instanceof Long || b instanceof Double;
        if (na && nb) {
            return exact(a).compareTo(exact(b));
        }
        if (na) {
            return -1;
        }
        if (nb) {
            return 1;
        }
        return PyText.compareCodePoints((String) a, (String) b);
    }

    private static java.math.BigDecimal exact(Object v) {
        if (v instanceof Double d && d.isInfinite()) {
            return d > 0 ? java.math.BigDecimal.TEN.pow(400) : java.math.BigDecimal.TEN.pow(400).negate();
        }
        return v instanceof Long l ? java.math.BigDecimal.valueOf(l) : new java.math.BigDecimal((Double) v);
    }

    /** SQLite {@code LIKE} without ICU: {@code %}, {@code _}, ASCII-only case folding. */
    static boolean like(String pattern, String s) {
        int[] p = pattern.codePoints().toArray();
        int[] v = s.codePoints().toArray();
        return likeAt(p, 0, v, 0);
    }

    private static boolean likeAt(int[] p, int i, int[] v, int j) {
        while (i < p.length) {
            int c = p[i];
            if (c == '%') {
                while (i < p.length && (p[i] == '%' || p[i] == '_')) {
                    if (p[i] == '_') {
                        if (j >= v.length) {
                            return false;
                        }
                        j++;
                    }
                    i++;
                }
                if (i == p.length) {
                    return true;
                }
                for (int k = j; k <= v.length; k++) {
                    if (likeAt(p, i, v, k)) {
                        return true;
                    }
                }
                return false;
            }
            if (j >= v.length || c != '_' && asciiLower(c) != asciiLower(v[j])) {
                return false;
            }
            i++;
            j++;
        }
        return j == v.length;
    }

    private static int asciiLower(int c) {
        return c >= 'A' && c <= 'Z' ? c + 32 : c;
    }

    /** Lexical token: kind {@code I}dentifier, {@code N}umber, {@code S}tring, {@code O}perator or {@code ;}. */
    record Tok(char kind, String text, int start, int end) { }

    /** Expression node. */
    record Expr(Kind kind, String text, Object literal, Expr left, Expr right) {
        enum Kind { COLUMN, INT, STR, COUNT_STAR, CMP, LIKE, NOT_LIKE, AND, OR, NOT }

        static Expr column(String name) {
            return new Expr(Kind.COLUMN, name, null, null, null);
        }
    }
}
