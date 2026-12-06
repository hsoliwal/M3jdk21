// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Text primitives with the exact semantics of the Python 3 prototypes this package ports.
 *
 * <p>The lane 5 tools tokenised with {@code [A-Za-z0-9_]+|\s+|[^A-Za-z0-9_\s]} (Unicode {@code \s}),
 * split with {@code str.split('\n')} / {@code str.splitlines()} and formatted ratios with
 * {@code '%.2f'} (round-half-even on the exact binary value). Byte-identical templates need the
 * same behaviour, so it is reproduced here rather than approximated with {@code java.util.regex}.
 */
public final class PyText {
  private static final int WORD = 0;
  private static final int SPACE = 1;
  private static final int OTHER = 2;

  private PyText() {
  }

  /**
   * Python {@code str.isspace()} for one code point.
   *
   * @param cp code point
   * @return true for ASCII whitespace, U+001C..U+001F, U+0085 and Unicode space separators
   */
  public static boolean isSpace(int cp) {
    return Character.isWhitespace(cp) || Character.isSpaceChar(cp) || cp == 0x85;
  }

  /**
   * Membership in {@code [A-Za-z0-9_]}.
   *
   * @param cp code point
   * @return true for an ASCII word character
   */
  public static boolean isWordChar(int cp) {
    return cp < 128 && (Character.isLetterOrDigit(cp) || cp == '_');
  }

  /**
   * Python {@code re.match(r'^[A-Za-z0-9_]+$', s)} for a single token.
   *
   * @param s token
   * @return true when non-empty and every character is an ASCII word character
   */
  public static boolean isWord(String s) {
    return !s.isEmpty() && s.codePoints().allMatch(PyText::isWordChar);
  }

  /**
   * Python {@code str.isdigit()} restricted to ASCII word tokens.
   *
   * @param s token
   * @return true when non-empty and all characters are ASCII digits
   */
  public static boolean isDigits(String s) {
    return !s.isEmpty() && s.chars().allMatch(c -> c >= '0' && c <= '9');
  }

  /**
   * Python {@code str.isspace()} for a token.
   *
   * @param s token
   * @return true when non-empty and every code point is whitespace
   */
  public static boolean isSpaceToken(String s) {
    return !s.isEmpty() && s.codePoints().allMatch(PyText::isSpace);
  }

  /**
   * Lane 5 {@code TOKEN_RE.findall(line)}: maximal word runs, maximal whitespace runs, single others.
   *
   * @param line text
   * @return tokens whose concatenation is {@code line}
   */
  public static List<String> tokens(String line) {
    List<String> out = new ArrayList<>();
    int i = 0;
    while (i < line.length()) {
      int end = tokenEnd(line, i);
      out.add(line.substring(i, end));
      i = end;
    }
    return out;
  }

  private static int tokenEnd(String s, int start) {
    int cp = s.codePointAt(start);
    int kind = kind(cp);
    int end = start + Character.charCount(cp);
    if (kind == OTHER) {
      return end;
    }
    while (end < s.length() && kind(s.codePointAt(end)) == kind) {
      end += Character.charCount(s.codePointAt(end));
    }
    return end;
  }

  private static int kind(int cp) {
    return isWordChar(cp) ? WORD : isSpace(cp) ? SPACE : OTHER;
  }

  /**
   * Python {@code s.split('\n')} (keeps trailing empty strings).
   *
   * @param s text
   * @return pieces between line feeds
   */
  public static List<String> splitLf(String s) {
    return Arrays.asList(s.split("\n", -1));
  }

  /**
   * Python {@code str.splitlines(keepends)}.
   *
   * @param s text
   * @param keepEnds keep the line boundary characters
   * @return lines
   */
  public static List<String> splitLines(String s, boolean keepEnds) {
    List<String> out = new ArrayList<>();
    int start = 0;
    int i = 0;
    while (i < s.length()) {
      if (isLineBreak(s.charAt(i))) {
        int eol = s.charAt(i) == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n' ? i + 2 : i + 1;
        out.add(s.substring(start, keepEnds ? eol : i));
        start = eol;
        i = eol;
      } else {
        i++;
      }
    }
    if (start < s.length()) {
      out.add(s.substring(start));
    }
    return out;
  }

  private static boolean isLineBreak(char c) {
    return c == '\n' || c == '\r' || c == 0x0b || c == 0x0c || (c >= 0x1c && c <= 0x1e) || c == 0x85
        || c == 0x2028 || c == 0x2029;
  }

  /**
   * Python {@code '%.Nf' % v}: round-half-even on the exact binary value.
   *
   * @param v value
   * @param scale digits after the point
   * @return formatted number
   */
  public static String fixed(double v, int scale) {
    return new BigDecimal(v).setScale(scale, RoundingMode.HALF_EVEN).toPlainString();
  }

  /**
   * Python {@code str.isupper()}.
   *
   * @param s text
   * @return true when it has a cased character and no lowercase or titlecase character
   */
  public static boolean isUpper(String s) {
    return s.codePoints().anyMatch(Character::isUpperCase)
        && s.codePoints().noneMatch(c -> Character.isLowerCase(c) || Character.isTitleCase(c));
  }

  /**
   * Python {@code str.islower()}.
   *
   * @param s text
   * @return true when it has a cased character and no uppercase or titlecase character
   */
  public static boolean isLower(String s) {
    return s.codePoints().anyMatch(Character::isLowerCase)
        && s.codePoints().noneMatch(c -> Character.isUpperCase(c) || Character.isTitleCase(c));
  }

  /**
   * Lower-case hex SHA-256.
   *
   * @param data bytes
   * @return 64 hex digits
   */
  public static String sha256(byte[] data) {
    try {
      return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /**
   * SHA-256 of the UTF-8 encoding of a string.
   *
   * @param text text
   * @return 64 hex digits
   */
  public static String sha256(String text) {
    return sha256(text.getBytes(StandardCharsets.UTF_8));
  }
}
