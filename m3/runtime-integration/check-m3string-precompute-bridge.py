#!/usr/bin/env python3
"""Source-bound checks for the M3JDK21 String precompute bridge receiver."""

from __future__ import annotations

import csv
import hashlib
import io
import re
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
TARGETS = (
    ("src/java.base/share/classes/java/lang/M3StringPrecomputeBridge.java", "STATELESS_INTERNAL_BRIDGE"),
    ("src/java.base/share/classes/java/lang/String.java", "BRIDGE_ROUTED_PUBLIC_OWNER"),
    ("test/jdk/java/lang/String/M3StringPrecomputeBridgeTest.java", "PUBLIC_CONTRACT_JTREG"),
)
# The header, the three V1 rows and the three V2 rows are exact history, pinned by their bytes.
# The three V3 rows are the current binding, also pinned by their bytes. A successor appends V4
# rows, moves V3 into the pinned history and pins V4 here; it never rewrites V3 in place.
HISTORY_LINES = 7
HISTORY_BYTES = 3038
HISTORY_SHA256 = "d4e1b299ab11aab93a34990ff192bdbac363058ad54af3e1ff17f2f0ef89c7b5"
CURRENT_LINES = 3
CURRENT_BYTES = 1579
CURRENT_SHA256 = "29ec7ea40597308c63396b615566a71688dc00d3bdc048de6cda0a1a09242b24"
CURRENT_SCHEMA = "M3JDK21_STRING_PRECOMPUTE_BRIDGE_V3"
CURRENT_STATE = "SOURCE_SEALED_CANDIDATE"
RECIPE_PATH = re.compile(r"synexia-openrewrite-recipes/(?:[A-Za-z0-9_.-]+/)*[A-Za-z0-9_.-]+[.]yml")
SHA256 = re.compile(r"[0-9a-f]{64}")
GIT_OBJECT = re.compile(r"[0-9a-f]{40}")


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("M3_STRING_PRECOMPUTE_BRIDGE_FAIL|" + message)


def receipt_versions(rows: list[list[str]]) -> list[dict[str, str]]:
    """Return each receipt version's digests by target, V1 first, after checking the version layout."""
    data = rows[1:]
    versions = []
    for start in range(0, len(data), len(TARGETS)):
        block = data[start:start + len(TARGETS)]
        schema = "M3JDK21_STRING_PRECOMPUTE_BRIDGE_V%d" % (len(versions) + 1)
        for row in block:
            require(len(row) == len(RECEIPT_FIELDS), "receipt-format")
        # Each version holds one row per target, in target order, under the next version number;
        # a short final block fails the same comparison.
        require([(row[0], row[1], row[3]) for row in block]
                == [(schema, path, role) for path, role in TARGETS]
                and all(SHA256.fullmatch(row[2]) is not None for row in block),
                "receipt-version-layout=" + schema)
        versions.append({row[1]: row[2] for row in block})
    return versions


def current_binding(rows: list[list[str]]) -> dict[str, str]:
    """Validate the V3 rows against every earlier receipt version and return their exact digests."""
    current = rows[HISTORY_LINES:]
    require(len(current) == len(TARGETS) == CURRENT_LINES, "receipt-cardinality")
    for row in current:
        require(len(row) == len(RECEIPT_FIELDS), "receipt-format")
    # A consistency tripwire, not authentication: every V3 row names the same recipe path, recipe
    # blob and base revisions. Nothing here proves that recipe produced these bytes; the Synexia
    # qualification evidence and m3/receipts carry that claim.
    binding = {tuple(row[4:8]) for row in current}
    require(len(binding) == 1, "receipt-current-binding-drift")
    recipe_path, recipe_blob, develop_base, target_base = binding.pop()
    require(RECIPE_PATH.fullmatch(recipe_path) is not None
            and ".." not in recipe_path.split("/")
            and GIT_OBJECT.fullmatch(recipe_blob) is not None
            and GIT_OBJECT.fullmatch(develop_base) is not None
            and GIT_OBJECT.fullmatch(target_base) is not None,
            "receipt-current-binding-drift")
    require([(row[0], row[1], row[3], row[8]) for row in current]
            == [(CURRENT_SCHEMA, path, role, CURRENT_STATE) for path, role in TARGETS]
            and all(SHA256.fullmatch(row[2]) is not None for row in current),
            "receipt-current-binding-drift")
    # The layout numbers versions by position and the current rows carry CURRENT_SCHEMA, so the
    # current rows are exactly the version CURRENT_SCHEMA names.
    versions = receipt_versions(rows)
    # Every version, V3 included, either keeps a target's previous digest or moves it to a digest
    # that no earlier version held, and advances at least one target. When V3 becomes history the
    # same rule binds V4 against V1, V2 and V3.
    for number in range(1, len(versions)):
        schema = "M3JDK21_STRING_PRECOMPUTE_BRIDGE_V%d" % (number + 1)
        previous = versions[number - 1]
        for path, _ in TARGETS:
            digest = versions[number][path]
            if digest != previous[path]:
                require(all(digest != earlier[path] for earlier in versions[:number]),
                        "successor-rollback=" + path)
        require(any(versions[number][path] != previous[path] for path, _ in TARGETS),
                "successor-not-advanced=" + schema)
    return versions[-1]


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

    receipt_bytes = RECEIPT.read_bytes()
    physical_lines = receipt_bytes.splitlines(keepends=True)
    require(len(physical_lines) == HISTORY_LINES + CURRENT_LINES and receipt_bytes.endswith(b"\n"),
            "receipt-cardinality")
    historical_bytes = b"".join(physical_lines[:HISTORY_LINES])
    require(len(historical_bytes) == HISTORY_BYTES
            and hashlib.sha256(historical_bytes).hexdigest() == HISTORY_SHA256,
            "historical-receipt-hash-drift")
    current_bytes = b"".join(physical_lines[HISTORY_LINES:])
    require(len(current_bytes) == CURRENT_BYTES
            and hashlib.sha256(current_bytes).hexdigest() == CURRENT_SHA256,
            "receipt-current-hash-drift")
    try:
        rows = list(csv.reader(io.StringIO(receipt_bytes.decode("utf-8"), newline=""),
                               delimiter="\t", strict=True))
    except (UnicodeError, csv.Error):
        require(False, "receipt-format")
    require(len(rows) == HISTORY_LINES + CURRENT_LINES, "receipt-cardinality")
    require(rows[0] == list(RECEIPT_FIELDS), "receipt-header")
    expected = current_binding(rows)
    actual = {
        BRIDGE.relative_to(ROOT).as_posix(): sha256(BRIDGE),
        STRING.relative_to(ROOT).as_posix(): sha256(STRING),
        TEST.relative_to(ROOT).as_posix(): sha256(TEST),
    }
    # Byte-exact: each target, String.java included, has exactly one accepted digest.
    require(expected == actual, "receipt-hash-drift")

    print(
        "M3_STRING_PRECOMPUTE_BRIDGE_SOURCE_PASS|"
        f"targets={len(expected)}|routes={len(required_routes) + 2}|runtimeDependency=0|bridgeFields=0"
    )


if __name__ == "__main__":
    main()
