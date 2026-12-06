// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

/**
 * An exception that the Python original raises, carrying the CPython class name (for example
 * {@code ValueError}, {@code TypeError} or {@code AliasRegistryError}) and the exact message text, so that
 * error paths can be compared byte for byte.
 */
public class PyException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final String pythonType;

    /**
     * Creates the exception.
     *
     * @param pythonType CPython exception class name
     * @param message exception message ({@code str(exc)})
     */
    public PyException(String pythonType, String message) {
        super(message);
        this.pythonType = pythonType;
    }

    /**
     * Returns the CPython exception class name.
     *
     * @return the class name
     */
    public String pythonType() {
        return pythonType;
    }

    /**
     * {@code ValueError(message)}.
     *
     * @param message message
     * @return the exception
     */
    public static PyException valueError(String message) {
        return new PyException("ValueError", message);
    }

    /**
     * {@code TypeError(message)}.
     *
     * @param message message
     * @return the exception
     */
    public static PyException typeError(String message) {
        return new PyException("TypeError", message);
    }
}
