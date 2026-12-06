// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import java.util.Map;

/** CPython {@code dict} access over the JSON value model, with Python's errors for non-dict receivers. */
final class PyDict {
    private PyDict() { }

    /** @return {@code obj.get(key, dflt)}; a non-dict receiver raises {@code AttributeError} */
    static Object get(Object obj, Object key, Object dflt) {
        if (obj instanceof Map<?, ?> m) {
            return m.containsKey(key) ? m.get(key) : dflt;
        }
        throw new PyException("AttributeError", "'" + PyValues.typeName(obj) + "' object has no attribute 'get'");
    }

    /** @return {@code obj[key]}; a missing key raises {@code KeyError} with {@code repr(key)} */
    static Object item(Map<?, ?> obj, Object key) {
        if (!obj.containsKey(key)) {
            throw new PyException("KeyError", PyValues.repr(key));
        }
        return obj.get(key);
    }

    /** @return {@code obj.setdefault(key, dflt)} */
    @SuppressWarnings("unchecked")
    static Object setdefault(Object obj, String key, Object dflt) {
        if (!(obj instanceof Map<?, ?>)) {
            throw new PyException("AttributeError", "'" + PyValues.typeName(obj)
                    + "' object has no attribute 'setdefault'");
        }
        Map<String, Object> m = (Map<String, Object>) obj;
        if (m.containsKey(key)) {
            return m.get(key);
        }
        m.put(key, dflt);
        return dflt;
    }
}
