// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

/** A Python exception raised by the ported code: CPython type name plus the exact message text. */
public final class PyError extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /** CPython exception type name, e.g. {@code TypeError}. */
    private final String type;

    /**
     * @param type CPython exception type name
     * @param message exact message ({@code str(exc)})
     */
    public PyError(String type, String message) {
        super(message);
        this.type = type;
    }

    /** @return CPython exception type name */
    public String type() {
        return type;
    }

    /** @return {@code f"{type(exc).__name__}: {exc}"} */
    public String describe() {
        return type + ": " + getMessage();
    }
}
