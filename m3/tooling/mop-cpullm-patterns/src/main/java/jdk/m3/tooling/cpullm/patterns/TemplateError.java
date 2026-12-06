// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.io.Serial;

/** {@code cpu_pattern_template_compile.TemplateError(ValueError)}: a rejected PatternTemplate. */
public final class TemplateError extends PyError {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message {@code str(e)}, byte-identical to the Python f-string
     */
    public TemplateError(String message) {
        super("TemplateError", message);
    }
}
