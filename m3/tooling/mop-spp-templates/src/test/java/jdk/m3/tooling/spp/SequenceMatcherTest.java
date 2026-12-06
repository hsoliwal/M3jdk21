// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Expected values are the documented CPython {@code difflib} results. */
final class SequenceMatcherTest {
  private static List<String> chars(String s) {
    return s.chars().mapToObj(c -> String.valueOf((char) c)).toList();
  }

  @Test void matchingBlocksAsDocumented() {
    SequenceMatcher<String> sm = new SequenceMatcher<>(chars("abxcd"), chars("abcd"), false);
    assertEquals(List.of(new SequenceMatcher.Match(0, 0, 2), new SequenceMatcher.Match(3, 2, 2),
        new SequenceMatcher.Match(5, 4, 0)), sm.matchingBlocks());
  }

  @Test void opcodesAsDocumented() {
    SequenceMatcher<String> sm = new SequenceMatcher<>(chars("qabxcd"), chars("abycdf"), false);
    assertEquals(List.of(new SequenceMatcher.Opcode("delete", 0, 1, 0, 0),
        new SequenceMatcher.Opcode("equal", 1, 3, 0, 2), new SequenceMatcher.Opcode("replace", 3, 4, 2, 3),
        new SequenceMatcher.Opcode("equal", 4, 6, 3, 5), new SequenceMatcher.Opcode("insert", 6, 6, 5, 6)),
        sm.opcodes());
  }

  @Test void longestMatchPrefersEarliest() {
    SequenceMatcher<String> sm = new SequenceMatcher<>(chars(" abcd"), chars("abcd abcd"), false);
    assertEquals(new SequenceMatcher.Match(0, 4, 5), sm.findLongestMatch(0, 5, 0, 9));
  }

  @Test void ratioAsDocumented() {
    assertEquals(0.75, new SequenceMatcher<>(chars("abcd"), chars("bcde"), false).ratio());
    assertEquals(1.0, new SequenceMatcher<>(List.<String>of(), List.<String>of(), false).ratio());
  }

  @Test void autojunkPurgesPopularElementsOfLongB() {
    List<String> b = new java.util.ArrayList<>();
    for (int i = 0; i < 200; i++) {
      b.add(i % 2 == 1 ? "x" : "y" + i);
    }
    List<String> a = List.of("x");
    assertEquals(0, new SequenceMatcher<>(a, b, true).findLongestMatch(0, 1, 0, 200).size());
    assertEquals(1, new SequenceMatcher<>(a, b, false).findLongestMatch(0, 1, 0, 200).size());
  }
}
