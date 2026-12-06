/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.util.regex.Pattern;

/**
 * Message signatures for grouping: paths, quoted text, hex and decimal numbers are masked, white space
 * collapsed, the result capped at {@link #MAX} characters. Compiler rules additionally mask qualified
 * names and keep the message key before the first {@code :} or {@code ;}.
 */
final class Signature {
    static final int MAX = 160;
    private static final Pattern PATH =
            Pattern.compile("(?:[A-Za-z]:)?(?:[\\w.\\-$@+~]*[\\\\/])+[\\w.\\-$@+~]+");
    private static final Pattern QUOTED = Pattern.compile("'[^']*'|\"[^\"]*\"|`[^`]*`");
    private static final Pattern HEX = Pattern.compile("\\b0x[0-9A-Fa-f]+\\b|\\b[0-9a-f]{12,64}\\b");
    private static final Pattern NUM = Pattern.compile("\\d+");
    private static final Pattern QNAME =
            Pattern.compile("\\b[A-Za-z_$][\\w$]*(?:\\.[A-Za-z_$][\\w$]*)+\\b");
    private static final Pattern WS = Pattern.compile("\\s+");

    private Signature() {
    }

    static String of(String message) {
        String s = message.length() > 2000 ? message.substring(0, 2000) : message;
        s = PATH.matcher(s).replaceAll("<path>");
        s = QUOTED.matcher(s).replaceAll("<q>");
        s = HEX.matcher(s).replaceAll("<hex>");
        s = NUM.matcher(s).replaceAll("#");
        s = WS.matcher(s).replaceAll(" ").strip();
        return s.length() > MAX ? s.substring(0, MAX) : s;
    }

    /** Compiler message key: text before the first ':' or ';', qualified names masked. */
    static String compilerRule(String message) {
        String key = message.split("[:;]", 2)[0];
        return of(QNAME.matcher(key).replaceAll("<name>"));
    }
}
