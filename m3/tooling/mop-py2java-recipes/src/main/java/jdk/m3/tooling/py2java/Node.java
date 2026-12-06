// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.List;

/**
 * One CPython {@code ast} node as dumped by {@code py_ast_json.py}: {@code _t} is the class name,
 * fields keep CPython's names, {@code _lineno}/{@code _col_offset} locate it in the source.
 */
record Node(Json.Obj obj) {

    @Override
    public boolean equals(Object o) {
        return o instanceof Node n && n.obj == obj;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(obj);
    }

    /** @return the ast class name, e.g. {@code Call} */
    String type() {
        return ((Json.Str) obj.fields().get("_t")).value();
    }

    /** @return whether this node is of ast class {@code t} */
    boolean is(String t) {
        return type().equals(t);
    }

    /** @return the child node in {@code field}, or null */
    Node node(String field) {
        return obj.fields().get(field) instanceof Json.Obj o && o.fields().containsKey("_t") ? new Node(o) : null;
    }

    /** @return the child nodes in list {@code field} (empty when absent) */
    List<Node> nodes(String field) {
        List<Node> out = new ArrayList<>();
        if (obj.fields().get(field) instanceof Json.Arr a) {
            for (Json j : a.items()) {
                out.add(j instanceof Json.Obj o ? new Node(o) : null);
            }
        }
        return out;
    }

    /** @return the string in {@code field}, or null */
    String str(String field) {
        return obj.fields().get(field) instanceof Json.Str s ? s.value() : null;
    }

    /** @return the raw JSON value in {@code field} */
    Json raw(String field) {
        return obj.fields().get(field);
    }

    /** @return the 1-based source line, or 0 */
    int line() {
        return obj.fields().get("_lineno") instanceof Json.Num n ? Integer.parseInt(n.lexeme()) : 0;
    }

    /** @return the 0-based source column, or 0 */
    int col() {
        return obj.fields().get("_col_offset") instanceof Json.Num n ? Integer.parseInt(n.lexeme()) : 0;
    }

    /** @return {@code Name.id} when this is a Name, else null */
    String name() {
        return is("Name") ? str("id") : null;
    }

    /** @return the str value of a str Constant, else null */
    String strConst() {
        return is("Constant") && raw("value") instanceof Json.Str s ? s.value() : null;
    }

    /** @return {@code line:col type} for reports */
    String where() {
        return line() + ":" + col() + " " + type();
    }
}
