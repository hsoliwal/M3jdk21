// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.Locale;

/** The severity a build tool assigned to one diagnostic. It is copied from the log, never inferred from prose. */
public enum Severity {
    /** A failure: {@code error}, {@code fatal error}, {@code [ERROR]}, {@code BUILD FAILURE}. */
    ERROR,
    /** A warning: {@code warning}, {@code [WARN]}, {@code [WARNING]}. */
    WARNING,
    /** A note attached to another diagnostic, as gcc and clang print them. */
    NOTE,
    /** Any other level, for example {@code [INFO]}. */
    INFO;

    /**
     * Maps a tool's severity word, case-insensitively.
     *
     * @param word the word as printed, for example {@code fatal error}, {@code WARN} or {@code note}
     * @return the severity; words that name no known level map to {@link #INFO}
     */
    public static Severity of(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        if (w.contains("err") || w.contains("fatal")) {
            return ERROR;
        }
        if (w.startsWith("warn")) {
            return WARNING;
        }
        return w.equals("note") ? NOTE : INFO;
    }
}
