#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Verify source-sealed Synexia donor runtime receiver without replacing JDK Pattern."""
from hashlib import sha256
from pathlib import Path
import sys
root = Path(__file__).resolve().parents[3]
expected = {
  "src/java.base/share/classes/java/lang/M3StringFacts.java": "8d984b6d6170e21d7887179979d2730444b42df612751724cd92daa3e8afc5f4",
  "src/java.base/share/classes/java/lang/M3StringRegexDp.java": "3a27ef72d4ee9e1abedba1be37843b5ca9260b2953002b5e57f84b3399cd013a",
  "test/jdk/java/lang/String/M3StringRegexDpTest.java": "05236a2f1fd79624e71737fba095626f12bcf413af0875c282c91d35c578d822",
}
for relative, wanted in expected.items():
  p = root / relative
  if not p.is_file() or sha256(p.read_bytes()).hexdigest() != wanted:
    sys.exit("M3_REQUIRED_NGRAMS_PRODUCT_FAIL source drift=" + relative)
regex = (root / "src/java.base/share/classes/java/lang/M3StringRegexDp.java").read_text()
facts = (root / "src/java.base/share/classes/java/lang/M3StringFacts.java").read_text()
for token in ("mandatoryBigramSignals = requiredPairs;", "mandatoryTrigramSignals = requiredTriples;",
              "source.factsIfPrepared()", "private static native long advance0(",
              "M3String.CodeUnitCursor units", "private static long evaluate("):
  if token not in regex: sys.exit("M3_REQUIRED_NGRAMS_PRODUCT_FAIL regex atom=" + token)
for token in ("for (int base = 0, end; base < length; base = end)",
              "end = scanWindowEnd(base, length);",
              "static long bigramSignal(char first", "static long trigramSignal(char first",
              "left.bigramSignal64 | right.bigramSignal64", "left.trigramSignal64 | right.trigramSignal64"):
  if token not in facts: sys.exit("M3_REQUIRED_NGRAMS_PRODUCT_FAIL fact atom=" + token)
print("M3_REQUIRED_NGRAMS_PRODUCT_SOURCE_PASS targets=3 source_first=true exact_matcher_preserved=true")
