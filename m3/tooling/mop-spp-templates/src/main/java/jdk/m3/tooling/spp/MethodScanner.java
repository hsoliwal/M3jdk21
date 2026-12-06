// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Lexical method-declaration scanner of lane 5 {@code nested.py} ({@code methods}, {@code norm_params}):
 * declarations with a body, plus {@code native} declarations, found on comment/literal-masked text.
 */
final class MethodScanner {
  private static final int FLAGS = Pattern.UNICODE_CHARACTER_CLASS;
  private static final Pattern GENERIC = Pattern.compile("<[^<>]*>");
  private static final Pattern MODIFIER = Pattern.compile("\\b(final|@\\w+)\\s+", FLAGS);
  private static final Pattern PRIM = Pattern.compile("\\b(boolean|byte|short|char|int|long|float|double)\\b", FLAGS);
  private static final Pattern NATIVE = Pattern.compile("\\bnative\\b", FLAGS);
  private static final List<String> NOT_DECL_SUFFIX = List.of("new", "=", "return", ".", "(", ",");

  /**
   * A method declaration.
   *
   * @param name method name
   * @param params normalised parameter types, e.g. {@code (P[],P,P)}
   * @param text declaration text, whole lines
   */
  record Method(String name, String params, String text) {
  }

  private MethodScanner() {
  }

  static List<Method> methods(String src, String m, String nameRegex) {
    List<Method> res = new ArrayList<>();
    Matcher mt = Pattern.compile("(?<![\\w.])(" + nameRegex + ")\\s*\\(", FLAGS).matcher(m);
    while (mt.find()) {
      int po = m.indexOf('(', mt.start());
      int pc = JavaSourceMask.matchClose(m, po, '(', ')');
      if (pc >= 0) {
        declaration(src, m, mt.start(), mt.group(1), po, pc).ifPresent(res::add);
      }
    }
    return res;
  }

  private static java.util.Optional<Method> declaration(String src, String m, int start, String name, int po, int pc) {
    String after = m.substring(pc + 1, Math.min(m.length(), pc + 200)).stripLeading();
    String before = m.substring(JavaSourceMask.lineStart(m, start), start).strip();
    String params = normParams(m.substring(po + 1, pc));
    if (after.startsWith(";") && NATIVE.matcher(before).find()) {
      return java.util.Optional.of(new Method(name, params,
          src.substring(JavaSourceMask.lineStart(src, start), JavaSourceMask.lineEnd(src, pc))));
    }
    if (!(after.startsWith("{") || after.startsWith("throws")) || before.isEmpty()
        || NOT_DECL_SUFFIX.stream().anyMatch(before::endsWith)) {
      return java.util.Optional.empty();
    }
    int ob = m.indexOf('{', pc);
    int cb = JavaSourceMask.matchClose(m, ob, '{', '}');
    if (cb < 0) {
      return java.util.Optional.empty();
    }
    return java.util.Optional.of(new Method(name, params,
        src.substring(JavaSourceMask.lineStart(src, start), JavaSourceMask.lineEnd(src, cb))));
  }

  /** Lane 5 {@code norm_params}: generic arguments dropped, modifiers dropped, primitives as {@code P}. */
  static String normParams(String p) {
    String q = GENERIC.matcher(p).replaceAll("");
    return "(" + List.of(q.split(",", -1)).stream().map(String::strip).filter(x -> !x.isEmpty())
        .map(MethodScanner::paramType).collect(Collectors.joining(",")) + ")";
  }

  private static String paramType(String param) {
    String x = MODIFIER.matcher(param).replaceAll("");
    String t = x.indexOf(' ') >= 0 ? beforeLastWord(x) : x;
    return PRIM.matcher(t.replace(" ", "")).replaceAll("P");
  }

  /** Python {@code x.rsplit(None, 1)[0]}. */
  private static String beforeLastWord(String x) {
    int end = x.length();
    while (end > 0 && PyText.isSpace(x.charAt(end - 1))) {
      end--;
    }
    int i = end;
    while (i > 0 && !PyText.isSpace(x.charAt(i - 1))) {
      i--;
    }
    int j = i;
    while (j > 0 && PyText.isSpace(x.charAt(j - 1))) {
      j--;
    }
    return j == 0 ? x.substring(i, end) : x.substring(0, j);
  }
}
