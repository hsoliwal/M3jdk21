// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

/** Static facts about Python regex literals, computed at transpile time. */
final class Regex {
    private Regex() { }

    /** @return the number of capturing groups in Python pattern text {@code p} */
    static int groups(String p) {
        int n = 0;
        boolean inClass = false;
        for (int i = 0; i < p.length(); i++) {
            char c = p.charAt(i);
            if (c == '\\') {
                i++;
            } else if (inClass) {
                inClass = c != ']';
            } else if (c == '[') {
                inClass = true;
                if (i + 1 < p.length() && p.charAt(i + 1) == '^') {
                    i++;
                }
                if (i + 1 < p.length() && p.charAt(i + 1) == ']') {
                    i++;
                }
            } else if (c == '(') {
                boolean ext = i + 1 < p.length() && p.charAt(i + 1) == '?';
                if (!ext || p.startsWith("(?P<", i)) {
                    n++;
                }
            }
        }
        return n;
    }
}
