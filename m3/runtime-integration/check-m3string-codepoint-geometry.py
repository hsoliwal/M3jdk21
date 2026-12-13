#!/usr/bin/env python3
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
geometry = (ROOT / "src/java.base/share/classes/java/lang/M3StringCodePointPrecompute.java").read_text(encoding="utf-8")
string = (ROOT / "src/java.base/share/classes/java/lang/String.java").read_text(encoding="utf-8")
m3 = (ROOT / "src/java.base/share/classes/java/lang/M3String.java").read_text(encoding="utf-8")
facts = (ROOT / "src/java.base/share/classes/java/lang/M3StringFacts.java").read_text(encoding="utf-8")

for fragment in [
    "private static final int SLOTS = 64;",
    "private static final int MAX_SOURCE_UNITS = 32_768;",
    "WeakReference<M3StringOwner>",
    "private final int[] pairedLowOffsets;",
    "if (length == 0 || length > MAX_SOURCE_UNITS) return null;",
    "Objects.checkFromToIndex(beginIndex, endIndex, utf16Length);",
    "if (beginIndex == endIndex) return 0;",
    "lowerBound(pairedLowOffsets, beginIndex + 1)",
    "lowerBound(pairedLowOffsets, endIndex)",
    "Objects.checkIndex(index, utf16Length + 1);",
    "long backward = -(long) codePointOffset;",
    "return (endIndex - beginIndex) - (afterLastPair - firstPair);",
    "catch (OutOfMemoryError unavailable)",
    "static long maximumRetainedPrimitiveBytes()",
]:
    if fragment not in geometry:
        raise SystemExit(f"M3_CODEPOINT_GEOMETRY_FAIL|missing={fragment}")


def check_routes(source):
    # Check each public method separately. A matching call in its neighbour or
    # a commented-out return must not satisfy the route under test.
    def method(signature):
        start = source.find("    public int " + signature + " {\n")
        end = source.find("\n    }", start)
        if start < 0 or end < 0:
            raise SystemExit(f"M3_CODEPOINT_GEOMETRY_FAIL|missing_method={signature}")
        body = source[source.index("{", start) + 1:end]
        return " ".join(re.sub(r"//[^\n]*|/\*.*?\*/", " ", body, flags=re.S).split())

    # Decision 50 in STRING_LAYOUT_INVARIANT.md. Validate the range before
    # every shortcut, including the Latin-1 and already-prepared facts paths.
    count = method("codePointCount(int beginIndex, int endIndex)")
    prepare = ("M3StringCodePointPrecompute.Geometry geometry = "
               "M3StringCodePointPrecompute.prepare(storage); if (geometry != null) { ")
    expected = (
        "Objects.checkFromToIndex(beginIndex, endIndex, length()); "
        "if (isLatin1()) { return endIndex - beginIndex; } "
        "M3String storage = m3(); if (storage != null) { "
        "M3StringFacts prepared = storage.factsIfPrepared(); "
        "if (prepared != null && prepared.codePointCount == storage.length()) { "
        "return endIndex - beginIndex; } "
        + prepare + "return geometry.codePointCount(beginIndex, endIndex); } } "
        "return StringUTF16.codePointCount(value, beginIndex, endIndex);"
    )
    if count != expected:
        raise SystemExit("M3_CODEPOINT_GEOMETRY_FAIL|string_route=codePointCount")

    offset = method("offsetByCodePoints(int index, int codePointOffset)")
    if not offset.startswith("M3String storage = m3(); if (storage != null && index >= 0 "
                             "&& index <= storage.length()) { ") or not offset.endswith(
            prepare + "return geometry.offsetByCodePoints(index, codePointOffset); } } "
            "return Character.offsetByCodePoints(this, index, codePointOffset);"):
        raise SystemExit("M3_CODEPOINT_GEOMETRY_FAIL|string_route=offsetByCodePoints")


check_routes(string)

for forbidden in [
    "pairedLowOffsets",
    "M3StringCodePointPrecompute.Geometry",
]:
    if forbidden in m3 or forbidden in facts:
        raise SystemExit(f"M3_CODEPOINT_GEOMETRY_FAIL|per_value_owner={forbidden}")

if __name__ == "__main__":
    print("M3_STRING_CODEPOINT_GEOMETRY_SOURCE_PASS|bounded=true|fallback=true")
