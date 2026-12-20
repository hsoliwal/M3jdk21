// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary A compiled derivative keeps its answer as a table of effects
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.precompute:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          RegexDerivativeEffectsBridgeTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.precompute.RegexDerivativeEffectsBridgeTest
 */

package jdk.m3.precompute;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.regex.Pattern;

/** The existing M3 DFA effects engine is the only fragment-composition owner. */
final class RegexDerivativeEffectsBridgeTest {
  @Test void existingDfaEffectBackendMatchesFullInputOracle() {
    var expr = RegexDerivative.sequence(
        RegexDerivative.literal("a"),
        RegexDerivative.star(RegexDerivative.literal("b")),
        RegexDerivative.literal("c"));
    var alphabet = RegexDerivative.alphabetFor(List.of(expr), null);
    var program = RegexDerivative.compile(expr, alphabet, null);
    var plan = program.asciiEffects(RegexDfaEffects.DEFAULT_LIMITS, null);
    assertNotNull(plan);
    for (String value : List.of("", "ac", "abc", "abbbc", "abb", "cab", "abbbcc")) {
      var whole = plan.summarize(value, null);
      assertNotNull(whole);
      assertEquals(Pattern.matches("ab*c", value), plan.matches(whole), value);
      assertEquals(program.matches(value, null), plan.matches(whole), value);
      for (int at = 0; at <= value.length(); at++) {
        var a = plan.summarize(value.substring(0, at), null);
        var b = plan.summarize(value.substring(at), null);
        var combined = plan.compose(a, b, null);
        assertEquals(plan.matches(whole), plan.matches(combined), value);
      }
    }
    assertNull(plan.summarize("a\u00e9c", null));
    assertThrows(IllegalArgumentException.class, () -> program.matches("a\ud800c", null));
  }
}
