// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** {@code copy.deepcopy} / {@code copy.copy} for the container value model (shared sub-objects copied once). */
public final class PyCopy {
    private PyCopy() { }

    /** @return {@code copy.deepcopy(x)} */
    public static <T> T deep(T x) {
        return Py.cast(deep(x, new IdentityHashMap<>()));
    }

    private static Object deep(Object x, IdentityHashMap<Object, Object> memo) {
        if (x == null || x instanceof String || x instanceof Number || x instanceof Boolean) {
            return x;
        }
        Object seen = memo.get(x);
        if (seen != null) {
            return seen;
        }
        if (x instanceof PyTuple.Tup<?> t) {
            List<Object> items = new ArrayList<>();
            for (Object e : t) {
                items.add(deep(e, memo));
            }
            Object out = new PyTuple.Tup<>(items);
            memo.put(x, out);
            return out;
        }
        if (x instanceof PyTuple t) {
            List<Object> items = new ArrayList<>();
            for (Object e : t.items()) {
                items.add(deep(e, memo));
            }
            Object out = PyRe.tupleOf(items.toArray());
            memo.put(x, out);
            return out;
        }
        if (x instanceof List<?> l) {
            List<Object> out = new ArrayList<>(l.size());
            memo.put(x, out);
            for (Object e : l) {
                out.add(deep(e, memo));
            }
            return out;
        }
        if (x instanceof Map<?, ?> m) {
            PyColl.Dict<Object, Object> out = new PyColl.Dict<>();
            memo.put(x, out);
            for (Map.Entry<?, ?> e : m.entrySet()) {
                out.put(deep(e.getKey(), memo), deep(e.getValue(), memo));
            }
            return out;
        }
        if (x instanceof Set<?> s) {
            Set<Object> out = new LinkedHashSet<>();
            memo.put(x, out);
            for (Object e : s) {
                out.add(deep(e, memo));
            }
            return out;
        }
        if (x instanceof byte[] b) {
            return b.clone();
        }
        return Py.residue("copy.deepcopy of " + Py.typeName(x));
    }

    /** @return {@code copy.copy(x)} */
    public static <T> T shallow(T x) {
        if (x instanceof List<?> l && !(x instanceof PyTuple)) {
            return Py.cast(new ArrayList<>(l));
        }
        if (x instanceof Map<?, ?> m) {
            return Py.cast(PyColl.dictOf(m));
        }
        if (x instanceof Set<?> s) {
            return Py.cast(new LinkedHashSet<>(s));
        }
        return x;
    }
}
