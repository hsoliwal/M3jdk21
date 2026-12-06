// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

/**
 * An instance of a translated Python class: {@code repr}, {@code str}, the class name and the
 * {@code isinstance} test over its Python base classes. Generated classes implement it.
 */
public interface PyObject {
    /** @return {@code repr(self)} */
    String pyRepr();

    /** @return {@code str(self)} (defaults to {@code repr}) */
    default String pyStr() {
        return pyRepr();
    }

    /** @return {@code type(self).__name__} */
    String pyTypeName();

    /** @return whether the Python class or one of its bases is named {@code type} */
    default boolean pyIsInstance(String type) {
        return pyTypeName().equals(type);
    }
}
