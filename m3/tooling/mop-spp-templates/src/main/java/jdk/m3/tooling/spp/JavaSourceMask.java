// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

/**
 * Lexical helpers of lane 5 {@code nested.py}: comment/literal masking and bracket matching.
 */
public final class JavaSourceMask {
  private JavaSourceMask() {
  }

  /**
   * Blanks comments and string/char/text-block literal contents; length and newlines are preserved
   * (literal quotes are kept, comment delimiters are blanked).
   *
   * @param src Java source
   * @return masked source of the same length
   */
  public static String mask(String src) {
    char[] out = src.toCharArray();
    int i = 0;
    int n = src.length();
    while (i < n) {
      if (src.startsWith("//", i)) {
        int j = src.indexOf('\n', i);
        j = j < 0 ? n : j;
        blank(out, i, j, false);
        i = j;
      } else if (src.startsWith("/*", i)) {
        int j = src.indexOf("*/", i + 2);
        j = j < 0 ? n : j + 2;
        blank(out, i, j, true);
        i = j;
      } else if (src.startsWith("\"\"\"", i)) {
        int j = src.indexOf("\"\"\"", i + 3);
        j = j < 0 ? n : j + 3;
        blank(out, i, j, true);
        i = j;
      } else if (src.charAt(i) == '"' || src.charAt(i) == '\'') {
        int j = literalEnd(src, i);
        blank(out, i + 1, Math.min(j, n), false);
        i = j + 1;
      } else {
        i++;
      }
    }
    return new String(out);
  }

  private static int literalEnd(String src, int i) {
    char c = src.charAt(i);
    int j = i + 1;
    while (j < src.length() && src.charAt(j) != c) {
      j += src.charAt(j) == '\\' ? 2 : 1;
    }
    return j;
  }

  private static void blank(char[] out, int from, int to, boolean keepNewlines) {
    for (int k = from; k < to; k++) {
      if (!(keepNewlines && out[k] == '\n')) {
        out[k] = ' ';
      }
    }
  }

  /**
   * Python {@code match_close(m, start, op, cl)}, including its negative-start behaviour
   * (index {@code -1} reads the last character, as Python indexing does).
   *
   * @param m masked text
   * @param start start index (may be -1)
   * @param op opening bracket
   * @param cl closing bracket
   * @return index of the matching close, or -1
   */
  public static int matchClose(String m, int start, char op, char cl) {
    int depth = 0;
    for (int i = start; i < m.length(); i++) {
      char ch = m.charAt(i < 0 ? m.length() + i : i);
      if (ch == op) {
        depth++;
      } else if (ch == cl) {
        depth--;
        if (depth == 0) {
          return i;
        }
      }
    }
    return -1;
  }

  /**
   * Start of the line containing {@code pos}.
   *
   * @param s text
   * @param pos position
   * @return line start
   */
  public static int lineStart(String s, int pos) {
    return s.lastIndexOf('\n', pos - 1) + 1;
  }

  /**
   * End of the line containing {@code pos}, after its LF.
   *
   * @param s text
   * @param pos position
   * @return line end (exclusive)
   */
  public static int lineEnd(String s, int pos) {
    int j = s.indexOf('\n', pos);
    return j < 0 ? s.length() : j + 1;
  }
}
