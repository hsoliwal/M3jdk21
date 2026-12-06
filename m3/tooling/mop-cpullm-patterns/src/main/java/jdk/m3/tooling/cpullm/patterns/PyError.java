// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.io.Serial;

/**
 * A Python exception raised by the ported code: the CPython type name ({@code KeyError},
 * {@code TypeError}, {@code AttributeError}, {@code UnicodeEncodeError}, {@code ValueError}) and
 * {@code str(exception)}, both byte-identical to CPython 3.15 for the inputs the ports accept.
 * {@code DomainError} marks an input outside the ported value domain (no CPython counterpart).
 */
public class PyError extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    /** {@code type(e).__name__}. */
    private final String pythonType;

    /**
     * Creates the exception.
     *
     * @param pythonType {@code type(e).__name__}
     * @param message {@code str(e)}
     */
    public PyError(String pythonType, String message) {
        super(message);
        this.pythonType = pythonType;
    }

    /**
     * The CPython exception type.
     *
     * @return {@code type(e).__name__}
     */
    public String pythonType() {
        return pythonType;
    }

    /**
     * {@code KeyError(key)}: {@code str()} is the key's {@code repr}.
     *
     * @param key missing key
     * @return the exception
     */
    public static PyError keyError(Object key) {
        return new PyError("KeyError", PyValue.repr(key));
    }

    /**
     * A {@code TypeError}.
     *
     * @param message {@code str(e)}
     * @return the exception
     */
    public static PyError typeError(String message) {
        return new PyError("TypeError", message);
    }

    /**
     * An input outside the value domain the port reproduces exactly (no CPython counterpart).
     *
     * @param message what was rejected
     * @return the exception
     */
    public static PyError domain(String message) {
        return new PyError("DomainError", message);
    }
}
