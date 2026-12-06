// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Template metrics of lane 5 ({@code run_all_metrics.py}, {@code antiunify.used_names}).
 *
 * <p>Token = non-blank lexical token; an Spp variable, inline {@code {#if}} or directive line counts
 * as one. A conditional line is a template line inside an {@code #if} block (directives excluded).
 */
public final class TemplateMetrics {
  private static final Pattern VAR = Pattern.compile("\\$([A-Za-z0-9_\\-]+)\\$");
  private static final Pattern INLINE_IF = Pattern.compile("\\{#if\\[[^\\]]+\\]\\?[^{}]*\\}");
  private static final Pattern DIRECTIVE = Pattern.compile("(?md)^#(if|else|end)\\[[^\\]]+\\]$");
  private static final Pattern KEY = Pattern.compile("#(?:if|else|end)\\[!?([A-Za-z0-9]+)\\]");

  private TemplateMetrics() {
  }

  /**
   * Lane 5 {@code ntokens}.
   *
   * @param text source or template text
   * @return non-whitespace token count
   */
  public static int tokenCount(String text) {
    String t = VAR.matcher(text).replaceAll(" V ");
    t = INLINE_IF.matcher(t).replaceAll(" V ");
    t = DIRECTIVE.matcher(t).replaceAll(" D ");
    return (int) PyText.tokens(t).stream().filter(x -> !PyText.isSpaceToken(x)).count();
  }

  /**
   * Lane 5 {@code cond_lines}: lines nested inside {@code #if}/{@code #else} blocks.
   *
   * @param templateLines template lines
   * @return conditional line count
   */
  public static int conditionalLines(List<String> templateLines) {
    int depth = 0;
    int n = 0;
    for (String l : templateLines) {
      if (l.startsWith("#if[")) {
        depth++;
      } else if (l.startsWith("#end[")) {
        depth--;
      } else if (!l.startsWith("#else[") && depth > 0) {
        n++;
      }
    }
    return n;
  }

  /**
   * Spp variables referenced as {@code $name$}.
   *
   * @param template template text
   * @return sorted names
   */
  public static SortedSet<String> usedVars(String template) {
    return collect(VAR.matcher(template));
  }

  /**
   * Spp keys referenced by {@code #if/#else/#end} directives and inline {@code {#if[...]}}.
   *
   * @param template template text
   * @return sorted keys
   */
  public static SortedSet<String> usedKeys(String template) {
    return collect(KEY.matcher(template));
  }

  private static SortedSet<String> collect(Matcher m) {
    SortedSet<String> out = new TreeSet<>();
    while (m.find()) {
      out.add(m.group(1));
    }
    return out;
  }
}
