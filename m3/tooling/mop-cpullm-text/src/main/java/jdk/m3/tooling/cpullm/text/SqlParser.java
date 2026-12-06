// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import java.util.ArrayList;
import java.util.List;

/**
 * Recursive-descent parser for the {@link FacetSql} subset. Precedence follows SQLite for the operators it
 * accepts: {@code OR} &lt; {@code AND} &lt; {@code NOT} &lt; comparison / {@code LIKE}. Comparison chains,
 * arithmetic and every other construct throw {@link FacetSql.UnsupportedSqlException}.
 */
final class SqlParser {
    /**
     * One {@code SELECT}.
     *
     * @param items result columns ({@code expr == null} for {@code *})
     * @param table table name as written
     * @param where condition or {@code null}
     * @param orderBy order terms
     * @param limit limit or {@code null}
     * @param offset offset or {@code null}
     */
    record Select(List<Item> items, String table, FacetSql.Expr where, List<Order> orderBy, Long limit,
            Long offset) { }

    /**
     * Result column.
     *
     * @param expr expression, {@code null} for {@code *}
     * @param alias alias or {@code null}
     * @param span source text of the expression (SQLite's column name without alias)
     */
    record Item(FacetSql.Expr expr, String alias, String span) { }

    /**
     * ORDER BY term.
     *
     * @param name identifier or {@code null}
     * @param position 1-based result position or {@code null}
     * @param desc descending
     */
    record Order(String name, Long position, boolean desc) { }

    private final List<FacetSql.Tok> toks;
    private final String sql;
    private int i;

    SqlParser(List<FacetSql.Tok> toks, String sql) {
        this.toks = toks;
        this.sql = sql;
    }

    /** @return whether text after the first statement's {@code ;} holds another statement */
    boolean hasMoreStatements() {
        FacetSql.Tok last = toks.get(toks.size() - 1);
        return last.kind() == ';' && SqlLexer.hasStatement(sql.substring(last.end()));
    }

    Select select() {
        expectKeyword("SELECT");
        List<Item> items = new ArrayList<>();
        do {
            items.add(item());
        } while (acceptOp(","));
        expectKeyword("FROM");
        String table = identifier();
        FacetSql.Expr where = acceptKeyword("WHERE") ? orExpr() : null;
        List<Order> order = new ArrayList<>();
        if (acceptKeyword("ORDER")) {
            expectKeyword("BY");
            do {
                order.add(order());
            } while (acceptOp(","));
        }
        Long limit = null;
        Long offset = null;
        if (acceptKeyword("LIMIT")) {
            limit = signedInt();
            if (acceptKeyword("OFFSET")) {
                offset = signedInt();
            } else if (acceptOp(",")) {
                offset = limit;
                limit = signedInt();
            }
        }
        if (i < toks.size() && toks.get(i).kind() == ';') {
            i++;
        }
        if (i != toks.size()) {
            throw unsupported();
        }
        return new Select(items, table, where, order, limit, offset);
    }

    private Item item() {
        if (acceptOp("*")) {
            return new Item(null, null, "*");
        }
        int start = peek().start();
        if (peek().kind() == 'O' && peek().text().equals("(")) {
            throw unsupported();
        }
        FacetSql.Expr e = operand();
        if (e.kind() != FacetSql.Expr.Kind.COLUMN && e.kind() != FacetSql.Expr.Kind.INT
                && e.kind() != FacetSql.Expr.Kind.STR && e.kind() != FacetSql.Expr.Kind.COUNT_STAR) {
            throw unsupported();
        }
        String span = sql.substring(start, toks.get(i - 1).end());
        String alias = null;
        if (acceptKeyword("AS")) {
            alias = identifier();
        } else if (i < toks.size() && peek().kind() == 'I' && !SqlLexer.isKeyword(peek().text())) {
            alias = identifier();
        }
        return new Item(e, alias, span);
    }

    private Order order() {
        Order o;
        if (i < toks.size() && peek().kind() == 'N') {
            o = new Order(null, Long.parseLong(toks.get(i++).text()), false);
        } else {
            o = new Order(identifier(), null, false);
        }
        if (acceptKeyword("DESC")) {
            return new Order(o.name(), o.position(), true);
        }
        acceptKeyword("ASC");
        return o;
    }

    private FacetSql.Expr orExpr() {
        FacetSql.Expr e = andExpr();
        while (acceptKeyword("OR")) {
            e = new FacetSql.Expr(FacetSql.Expr.Kind.OR, "OR", null, e, andExpr());
        }
        return e;
    }

    private FacetSql.Expr andExpr() {
        FacetSql.Expr e = notExpr();
        while (acceptKeyword("AND")) {
            e = new FacetSql.Expr(FacetSql.Expr.Kind.AND, "AND", null, e, notExpr());
        }
        return e;
    }

    private FacetSql.Expr notExpr() {
        if (acceptKeyword("NOT")) {
            return new FacetSql.Expr(FacetSql.Expr.Kind.NOT, "NOT", null, notExpr(), null);
        }
        FacetSql.Expr left = operand();
        if (acceptKeyword("NOT")) {
            expectKeyword("LIKE");
            return new FacetSql.Expr(FacetSql.Expr.Kind.NOT_LIKE, "NOT LIKE", null, left, operand());
        }
        if (acceptKeyword("LIKE")) {
            return new FacetSql.Expr(FacetSql.Expr.Kind.LIKE, "LIKE", null, left, operand());
        }
        for (String op : List.of("=", "==", "!=", "<>", "<", "<=", ">", ">=")) {
            if (acceptOp(op)) {
                FacetSql.Expr e = new FacetSql.Expr(FacetSql.Expr.Kind.CMP, op, null, left, operand());
                if (i < toks.size() && peek().kind() == 'O' && List.of("=", "==", "!=", "<>", "<", "<=", ">", ">=")
                        .contains(peek().text())) {
                    throw unsupported();
                }
                return e;
            }
        }
        return left;
    }

    private FacetSql.Expr operand() {
        FacetSql.Tok t = peek();
        if (t.kind() == 'O' && t.text().equals("(")) {
            i++;
            FacetSql.Expr e = orExpr();
            expectOp(")");
            return e;
        }
        if (t.kind() == 'O' && (t.text().equals("-") || t.text().equals("+"))) {
            i++;
            FacetSql.Tok n = peek();
            if (n.kind() != 'N') {
                throw unsupported();
            }
            i++;
            return literalInt(t.text().equals("-") ? "-" + n.text() : n.text());
        }
        if (t.kind() == 'N') {
            i++;
            return literalInt(t.text());
        }
        if (t.kind() == 'S') {
            i++;
            return new FacetSql.Expr(FacetSql.Expr.Kind.STR, t.text(), t.text(), null, null);
        }
        if (t.kind() == 'I' && t.text().equalsIgnoreCase("COUNT") && i + 1 < toks.size()
                && toks.get(i + 1).text().equals("(")) {
            i += 2;
            expectOp("*");
            expectOp(")");
            return new FacetSql.Expr(FacetSql.Expr.Kind.COUNT_STAR, "COUNT(*)", null, null, null);
        }
        return FacetSql.Expr.column(identifier());
    }

    private static FacetSql.Expr literalInt(String digits) {
        String d = digits.startsWith("-") ? digits.substring(1) : digits;
        if (d.length() > 18) {
            throw new FacetSql.UnsupportedSqlException("integer literal " + digits);
        }
        return new FacetSql.Expr(FacetSql.Expr.Kind.INT, digits, Long.parseLong(digits), null, null);
    }

    private long signedInt() {
        boolean neg = acceptOp("-");
        FacetSql.Tok n = peek();
        if (n.kind() != 'N' || n.text().length() > 18) {
            throw unsupported();
        }
        i++;
        long v = Long.parseLong(n.text());
        return neg ? -v : v;
    }

    private String identifier() {
        FacetSql.Tok t = peek();
        if (t.kind() != 'I' || SqlLexer.isKeyword(t.text())) {
            throw unsupported();
        }
        i++;
        return t.text();
    }

    private FacetSql.Tok peek() {
        if (i >= toks.size()) {
            throw new FacetSql.UnsupportedSqlException("incomplete statement");
        }
        return toks.get(i);
    }

    private boolean acceptKeyword(String kw) {
        if (i < toks.size() && toks.get(i).kind() == 'I' && toks.get(i).text().equalsIgnoreCase(kw)) {
            i++;
            return true;
        }
        return false;
    }

    private void expectKeyword(String kw) {
        if (!acceptKeyword(kw)) {
            throw unsupported();
        }
    }

    private boolean acceptOp(String op) {
        if (i < toks.size() && toks.get(i).kind() == 'O' && toks.get(i).text().equals(op)) {
            i++;
            return true;
        }
        return false;
    }

    private void expectOp(String op) {
        if (!acceptOp(op)) {
            throw unsupported();
        }
    }

    private FacetSql.UnsupportedSqlException unsupported() {
        return new FacetSql.UnsupportedSqlException(i < toks.size() ? "near token " + toks.get(i).text()
                : "at end of statement");
    }
}
