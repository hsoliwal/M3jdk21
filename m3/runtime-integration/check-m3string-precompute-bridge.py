#!/usr/bin/env python3
"""Source-bound checks for the M3JDK21 String precompute bridge receiver."""

from __future__ import annotations

import csv
import hashlib
import io
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BRIDGE = ROOT / "src/java.base/share/classes/java/lang/M3StringPrecomputeBridge.java"
STRING = ROOT / "src/java.base/share/classes/java/lang/String.java"
TEST = ROOT / "test/jdk/java/lang/String/M3StringPrecomputeBridgeTest.java"
RECEIPT = ROOT / "m3/compatibility/m3string-precompute-bridge-receiver.tsv"

RECEIPT_FIELDS = (
    "schema", "target_path", "sha256", "role", "synexia_recipe_path",
    "synexia_recipe_blob", "synexia_develop_base", "target_master_base", "state",
)
CURRENT_BINDINGS = (
    ("src/java.base/share/classes/java/lang/M3StringPrecomputeBridge.java",
     "077551004bf8f47428b63579433959d88a7e0ee31a89a0df4a51eb6dc82b5e5a",
     "STATELESS_INTERNAL_BRIDGE"),
    ("src/java.base/share/classes/java/lang/String.java",
     "f981017334c1e9c0f537988aa988cb91f6196fbc6e4c8b0114b305dd4f748872",
     "BRIDGE_ROUTED_PUBLIC_OWNER"),
    ("test/jdk/java/lang/String/M3StringPrecomputeBridgeTest.java",
     "23e0c63917172012cb1a49e55346d1a29c35fb5c254f8a010ad684358d7932a6",
     "PUBLIC_CONTRACT_JTREG"),
)
CURRENT_RECIPE_PATH = (
    "synexia-openrewrite-recipes/crates/m3-string-consumers/"
    "precompute-bridge-receiver-successor-20261202/src/main/resources/"
    "META-INF/rewrite/m3jdk21-string-precompute-bridge-inline-receipt-20261204.yml"
)
CURRENT_RECIPE_BLOB = "f04b0194143f5e34de8f0b26ed218095a3e9c29e"
CURRENT_PRIVATE_BASE = "954a3dcfdebb35296cac3e019c14d57b906b8ccb"
CURRENT_TARGET_BASE = "8e9fad77ab97ede3277803ead003fab69726f600"

# Later source postimages received after the V2 receipt rows above. The receipt
# stays exact history; each successor names the digest it replaces, so a source
# can advance only along this recorded chain and never by an unrelated repin.
# String.java gained the Java 21 String.repeat UTF-16 limit in #3564, whose
# recipe evidence is hsoliwal/com.synexia#20125.
SOURCE_SUCCESSORS = (
    ("src/java.base/share/classes/java/lang/String.java",
     "f981017334c1e9c0f537988aa988cb91f6196fbc6e4c8b0114b305dd4f748872",
     "5ce9ec9e441a9d0985d3a75c0fc765cfa0ed6b371aa8f403aa640dd7df0fa5db"),
)


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("M3_STRING_PRECOMPUTE_BRIDGE_FAIL|" + message)


def expected_source_digests() -> dict[str, str]:
    """V2 receipt digests advanced through the recorded successor chain."""
    expected = {path: digest for path, digest, _ in CURRENT_BINDINGS}
    for path, predecessor, successor in SOURCE_SUCCESSORS:
        require(expected.get(path) == predecessor, "successor-chain-break=" + path)
        require(predecessor != successor, "successor-not-advanced=" + path)
        expected[path] = successor
    return expected


def main() -> None:
    for path in (BRIDGE, STRING, TEST, RECEIPT):
        require(path.is_file(), "missing=" + path.relative_to(ROOT).as_posix())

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

    # The original header and three V1 rows remain byte-for-byte historical evidence.
    receipt_bytes = RECEIPT.read_bytes()
    physical_lines = receipt_bytes.splitlines(keepends=True)
    require(len(physical_lines) == 7 and receipt_bytes.endswith(b"\n"),
            "receipt-cardinality")
    historical_bytes = b"".join(physical_lines[:4])
    require(len(historical_bytes) == 1447
            and hashlib.sha256(historical_bytes).hexdigest()
            == "27690cde3c6a12d0e81c7db7387f0c214e04ad8d47c546d194302ef0687a622f",
            "historical-receipt-hash-drift")
    try:
        rows = list(csv.reader(io.StringIO(receipt_bytes.decode("utf-8"), newline=""),
                               delimiter="\t", strict=True))
    except (UnicodeError, csv.Error):
        require(False, "receipt-format")
    require(len(rows) == 7, "receipt-cardinality")
    require(rows[0] == list(RECEIPT_FIELDS), "receipt-header")
    current_rows = rows[4:]
    expected_rows = [
        ["M3JDK21_STRING_PRECOMPUTE_BRIDGE_V2", path, digest, role,
         CURRENT_RECIPE_PATH, CURRENT_RECIPE_BLOB, CURRENT_PRIVATE_BASE,
         CURRENT_TARGET_BASE, "SOURCE_SEALED_CANDIDATE"]
        for path, digest, role in CURRENT_BINDINGS
    ]
    # Exact rows reject duplicates, missing paths, renamed roles and arbitrary repins.
    require(current_rows == expected_rows, "receipt-current-binding-drift")
    expected = expected_source_digests()
    actual = {
        BRIDGE.relative_to(ROOT).as_posix(): sha256(BRIDGE),
        STRING.relative_to(ROOT).as_posix(): sha256(STRING),
        TEST.relative_to(ROOT).as_posix(): sha256(TEST),
    }
    require(expected == actual, "receipt-hash-drift")

    print(
        "M3_STRING_PRECOMPUTE_BRIDGE_SOURCE_PASS|"
        f"targets={len(current_rows)}|routes={len(required_routes) + 2}|runtimeDependency=0|bridgeFields=0"
    )


if __name__ == "__main__":
    main()
