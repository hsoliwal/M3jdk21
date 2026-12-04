#!/usr/bin/env python3
"""Source-bound checks for the M3JDK21 String precompute bridge receiver."""

from __future__ import annotations

import csv
import hashlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BRIDGE = ROOT / "src/java.base/share/classes/java/lang/M3StringPrecomputeBridge.java"
STRING = ROOT / "src/java.base/share/classes/java/lang/String.java"
TEST = ROOT / "test/jdk/java/lang/String/M3StringPrecomputeBridgeTest.java"
RECEIPT = ROOT / "m3/compatibility/m3string-precompute-bridge-receiver.tsv"
CURRENT_RECEIPT = ROOT / "m3/compatibility/m3string-precompute-bridge-current.tsv"


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("M3_STRING_PRECOMPUTE_BRIDGE_FAIL|" + message)


def main() -> None:
    for path in (BRIDGE, STRING, TEST, RECEIPT, CURRENT_RECEIPT):
        require(path.is_file(), "missing=" + str(path.relative_to(ROOT)))

    bridge = BRIDGE.read_text(encoding="utf-8")
    string = STRING.read_text(encoding="utf-8")
    test = TEST.read_text(encoding="utf-8")

    require("final class M3StringPrecomputeBridge" in bridge, "bridge-class")
    require("package java.lang;" in bridge, "bridge-package")
    require("com.synexia." not in bridge, "runtime-m3-dependency")
    require("static final " not in bridge, "bridge-retained-static-field")
    require("private M3StringPrecomputeBridge() {}" in bridge, "bridge-constructor")

    required_routes = (
        "M3StringPrecomputeBridge.startsWith(",
        "M3StringPrecomputeBridge.hashCodeValue(",
        "M3StringPrecomputeBridge.indexOf(",
        "M3StringPrecomputeBridge.lastIndexOf(",
        "M3StringPrecomputeBridge.substring(",
        "M3StringPrecomputeBridge.trim(",
        "M3StringPrecomputeBridge.strip(",
        "M3StringPrecomputeBridge.stripLeading(",
        "M3StringPrecomputeBridge.stripTrailing(",
    )
    for route in required_routes:
        require(route in string, "missing-route=" + route)

    # These two consumers now retain their canonical guards in String itself.
    # Keep the pinned receiver's dispatch checks scoped to the owning method.
    content_equals = string.partition("public boolean contentEquals(CharSequence cs) {")[2].partition("\n    }")[0]
    equality = string.partition("public boolean equals(Object anObject) {")[2].partition("\n    }")[0]
    comparison = string.partition("public int compareTo(String anotherString) {")[2].partition("\n    }")[0]
    require("return equals(cs);" in content_equals and "M3String.equalityGate(" in equality,
            "missing-route=String.contentEquals")
    require("leftM3.sameCoordinate(anotherString.m3())" in comparison
            and "StringLatin1.compareTo(" in comparison and "StringUTF16.compareTo(" in comparison,
            "missing-route=String.compareTo")

    require("private boolean cachedHashDiffers(M3String storage)" not in string,
            "cached-hash-helper-not-bridge-visible")
    require("boolean cachedHashDiffers(M3String storage)" in string,
            "cached-hash-helper-missing")
    require("M3_STRING_PRECOMPUTE_BRIDGE_PASS" in test, "jtreg-marker")

    require(sha256(RECEIPT) == "27690cde3c6a12d0e81c7db7387f0c214e04ad8d47c546d194302ef0687a622f", "historical-receipt-hash-drift")
    with CURRENT_RECEIPT.open(newline="", encoding="utf-8") as stream:
        rows = list(csv.DictReader(stream, delimiter="\t"))
    require(len(rows) == 3, "receipt-cardinality")
    expected = {row["target_path"]: row["sha256"] for row in rows}
    actual = {
        BRIDGE.relative_to(ROOT).as_posix(): sha256(BRIDGE),
        STRING.relative_to(ROOT).as_posix(): sha256(STRING),
        TEST.relative_to(ROOT).as_posix(): sha256(TEST),
    }
    require(expected == actual, "receipt-hash-drift")

    print(
        "M3_STRING_PRECOMPUTE_BRIDGE_SOURCE_PASS|"
        f"targets={len(rows)}|routes={len(required_routes) + 2}|runtimeDependency=0|bridgeFields=0"
    )


if __name__ == "__main__":
    main()
