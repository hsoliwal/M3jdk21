// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Python-compatible text primitives, unified diff and template metrics. */
final class TextTest {
  @Test void tokensFollowLane5Regex() {
    assertEquals(List.of("int", " ", "x", "=", "42", ";", "  ", "/", "/", " ", "a_b"), PyText.tokens("int x=42;  // a_b"));
    assertEquals(List.of("é", " ", "z"), PyText.tokens("é z"));
    assertTrue(PyText.isSpaceToken("\u001c"));
    assertFalse(PyText.isWord("a-b"));
  }

  @Test void splitsLikePython() {
    assertEquals(List.of("a", "", "b", ""), PyText.splitLf("a\n\nb\n"));
    assertEquals(List.of("a\n", "b\r\n", "c\f", "d"), PyText.splitLines("a\nb\r\nc\fd", true));
    assertEquals(List.of(), PyText.splitLines("", false));
  }

  @Test void formatsHalfEvenOnBinaryValue() {
    assertEquals("0.12", PyText.fixed(0.125, 2));
    assertEquals("0.38", PyText.fixed(0.375, 2));
    assertEquals("0.01", PyText.fixed(0.005, 2));
    assertEquals("0.163", PyText.fixed(8.0 / 49, 3));
  }

  @Test void unifiedDiffAsDocumented() {
    List<String> a = List.of("bacon\n", "eggs\n", "ham\n", "guido\n");
    List<String> b = List.of("python\n", "eggy\n", "hamster\n", "guido\n");
    assertEquals("--- before.py\n+++ after.py\n@@ -1,4 +1,4 @@\n-bacon\n-eggs\n-ham\n+python\n+eggy\n+hamster\n guido\n",
        String.join("", UnifiedDiff.unifiedDiff(a, b, "before.py", "after.py", 3, "\n")));
    assertEquals("0,0", UnifiedDiff.range(0, 0));
    assertEquals("3", UnifiedDiff.range(2, 3));
  }

  @Test void templateMetrics() {
    String tpl = "class $Type$Box {\n#if[long]\n  long s;\n#else[long]\n  int s;\n#end[long]\n  {#if[int]?a:b} x;\n}\n";
    assertEquals(2, TemplateMetrics.conditionalLines(PyText.splitLf(tpl.substring(0, tpl.length() - 1))));
    assertEquals(java.util.Set.of("Type"), TemplateMetrics.usedVars(tpl));
    assertEquals(java.util.Set.of("int", "long"), TemplateMetrics.usedKeys(tpl));
    assertEquals(17, TemplateMetrics.tokenCount(tpl));
  }
}
