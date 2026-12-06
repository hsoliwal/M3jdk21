// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

/** A Python exception raised by translated code: {@code type} is the Python class name (KeyError, ...). */
public final class PyError extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final String type;

    private PyError(String type, String message) {
        super(type + ": " + message);
        this.type = type;
    }

    /** @return a new error of Python type {@code type} */
    public static PyError of(String type, String message) {
        return new PyError(type, message);
    }

    /** @return the Python exception class name */
    public String type() {
        return type;
    }
}
