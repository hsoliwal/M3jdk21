#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors.
"""Refusal controls for check-m3string-precompute-bridge.py on an exact copy of its sources.

The checker resolves its root from its own location, so each case copies the checker and the
four files it reads into a temporary tree with the same layout and runs it there. The checker
pins the bytes of the current V3 rows; a case that must reach the checks behind that pin
rewrites the copied checker's pin to its edited rows first (repin_current).
"""
from __future__ import annotations

import hashlib
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

CHECKER = "m3/runtime-integration/check-m3string-precompute-bridge.py"
STRING = "src/java.base/share/classes/java/lang/String.java"
BRIDGE = "src/java.base/share/classes/java/lang/M3StringPrecomputeBridge.java"
TEST = "test/jdk/java/lang/String/M3StringPrecomputeBridgeTest.java"
RECEIPT = "m3/compatibility/m3string-precompute-bridge-receiver.tsv"
SOURCES = (CHECKER, STRING, BRIDGE, TEST, RECEIPT)
SOURCE_ROOT = Path(__file__).resolve().parents[2]
# String.java digests of the V1 and V2 receipt rows. The V2 bytes are also master 6c3ba29d's.
V1_STRING = "21eba98ca8c5f00e0e0c96961d23304b72cb15b4b0499706dc87de1f2a91e389"
V2_STRING = "f981017334c1e9c0f537988aa988cb91f6196fbc6e4c8b0114b305dd4f748872"
# Git blob of the V1 String.java bytes (String.java at a27fd5f8, an ancestor of master).
V1_STRING_BLOB = "976e88bd016da311e4b37f9b68d4e973eeaf0c9f"
# M3StringPrecomputeBridge.java digest of the V1 receipt row.
V1_BRIDGE = "d069cdadd1f57dcee97dffeafbf5ed425a2281bffa6b298b218af8ca071513ea"
HISTORY = 7
V3_BRIDGE, V3_STRING, V3_TEST = 7, 8, 9
# The Java 21 String.repeat UTF-16 limit, written as (current text, V2 text) pairs, so a case
# can rebuild the exact V2 String.java from the current one.
REPEAT_LIMIT_HUNKS = (
    ("""        final byte[] currentValue = value();
        final int len = currentValue.length;
        if (len == 0 || count == 0) {
            return "";
        }
        if (Integer.MAX_VALUE / count < len) {
            throw new OutOfMemoryError("Required length exceeds implementation limit");
        }
        final int limit = len * count;
        M3String storage = m3();
        // At the UTF-16 ceiling, use the ordinary array allocation and its VM diagnostic.
        if (storage != null && (isLatin1() || (limit >>> 1) < StringUTF16.MAX_LENGTH)) {
            return new String(storage.repeat(count));
        }
""", """        final int charLength = length();
        if (charLength == 0 || count == 0) {
            return "";
        }
        if (Integer.MAX_VALUE / count < charLength) {
            throw new OutOfMemoryError("Required length exceeds implementation limit");
        }
        M3String storage = m3();
        if (storage != null) {
            return new String(storage.repeat(count));
        }
        byte[] currentValue = value();
        final int len = currentValue.length;
        if (Integer.MAX_VALUE / count < len) {
            throw new OutOfMemoryError("Required length exceeds implementation limit");
        }
"""),
    ("""            return new String(single, coder);
        }
        final byte[] multiple = new byte[limit];
""", """            return new String(single, coder);
        }
        final int limit = len * count;
        final byte[] multiple = new byte[limit];
"""),
)


def git_blob(oid: str) -> bytes | None:
    """The blob's bytes from the object store of the checkout holding this test, or None."""
    try:
        result = subprocess.run(["git", "-C", str(SOURCE_ROOT), "cat-file", "blob", oid],
                                capture_output=True, timeout=120)
    except (OSError, subprocess.TimeoutExpired):
        return None
    return result.stdout if result.returncode == 0 else None


class PrecomputeBridgeCheckerTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        for name in SOURCES:
            destination = self.root / name
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_bytes((SOURCE_ROOT / name).read_bytes())

    def run_checker(self) -> subprocess.CompletedProcess:
        return subprocess.run([sys.executable, "-B", str(self.root / CHECKER)],
                              capture_output=True, text=True, timeout=120)

    def assert_refused(self, reason: str) -> None:
        result = self.run_checker()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("M3_STRING_PRECOMPUTE_BRIDGE_FAIL|" + reason + "\n", result.stderr)
        self.assertNotIn("M3_STRING_PRECOMPUTE_BRIDGE_SOURCE_PASS", result.stdout)

    def receipt_lines(self) -> list[bytes]:
        return (self.root / RECEIPT).read_bytes().splitlines(keepends=True)

    def write_receipt(self, lines: list[bytes]) -> None:
        (self.root / RECEIPT).write_bytes(b"".join(lines))

    def set_cell(self, line: int, column: int, value: bytes) -> None:
        lines = self.receipt_lines()
        cells = lines[line].rstrip(b"\n").split(b"\t")
        cells[column] = value
        lines[line] = b"\t".join(cells) + b"\n"
        self.write_receipt(lines)

    def set_current_string_digest(self, digest: str) -> None:
        cells = self.receipt_lines()[V3_STRING].split(b"\t")
        self.assertEqual(cells[0], b"M3JDK21_STRING_PRECOMPUTE_BRIDGE_V3")
        self.assertEqual(cells[1], STRING.encode())
        self.set_cell(V3_STRING, 2, digest.encode())

    def set_checker_constant(self, name: str, value: str) -> None:
        path = self.root / CHECKER
        data = path.read_text(encoding="utf-8")
        pattern = re.compile("^" + name + " = .*$", re.MULTILINE)
        self.assertEqual(len(pattern.findall(data)), 1, name)
        path.write_text(pattern.sub(lambda _: name + " = " + value, data), encoding="utf-8",
                        newline="\n")

    def repin(self, history: int) -> None:
        """Pin the copied checker to the first `history` receipt lines and the rows after them."""
        lines = self.receipt_lines()
        past, current = b"".join(lines[:history]), b"".join(lines[history:])
        self.set_checker_constant("HISTORY_LINES", str(history))
        self.set_checker_constant("HISTORY_BYTES", str(len(past)))
        self.set_checker_constant("HISTORY_SHA256", '"' + hashlib.sha256(past).hexdigest() + '"')
        self.set_checker_constant("CURRENT_BYTES", str(len(current)))
        self.set_checker_constant("CURRENT_SHA256", '"' + hashlib.sha256(current).hexdigest() + '"')

    def repin_current(self) -> None:
        self.repin(HISTORY)

    def append_v4(self, digests: dict[str, str]) -> None:
        """Append V4 rows that copy V3 except for `digests`, and pin V3 as history and V4 as current."""
        lines = self.receipt_lines()
        for line in lines[HISTORY:]:
            cells = line.rstrip(b"\n").split(b"\t")
            cells[0] = b"M3JDK21_STRING_PRECOMPUTE_BRIDGE_V4"
            cells[2] = digests.get(cells[1].decode(), cells[2].decode()).encode()
            lines.append(b"\t".join(cells) + b"\n")
        self.write_receipt(lines)
        self.set_checker_constant("CURRENT_SCHEMA", '"M3JDK21_STRING_PRECOMPUTE_BRIDGE_V4"')
        self.repin(HISTORY + 3)

    def test_exact_sources_pass_twice(self) -> None:
        first = self.run_checker()
        self.assertEqual(first.returncode, 0, first.stderr)
        self.assertEqual(first.stdout, self.run_checker().stdout)
        self.assertEqual(first.stdout.strip(),
                         "M3_STRING_PRECOMPUTE_BRIDGE_SOURCE_PASS|targets=3|routes=11"
                         "|runtimeDependency=0|bridgeFields=0")

    def test_repinned_exact_sources_pass(self) -> None:
        # Control for the repin helper: rewriting the pin to the unchanged rows is a no-op.
        before = (self.root / CHECKER).read_bytes()
        self.repin_current()
        self.assertEqual((self.root / CHECKER).read_bytes(), before)
        self.assertEqual(self.run_checker().returncode, 0)

    def test_changed_string_source_refuses(self) -> None:
        path = self.root / STRING
        path.write_bytes(path.read_bytes() + b"\n")
        self.assert_refused("receipt-hash-drift")

    def test_v2_and_master_string_source_refuses(self) -> None:
        # The V2 receipt bytes, which master 6c3ba29d also carries, are no longer accepted.
        path = self.root / STRING
        data = path.read_bytes()
        for current, previous in REPEAT_LIMIT_HUNKS:
            self.assertEqual(data.count(current.encode()), 1)
            data = data.replace(current.encode(), previous.encode())
        self.assertEqual(hashlib.sha256(data).hexdigest(), V2_STRING)
        path.write_bytes(data)
        self.assert_refused("receipt-hash-drift")

    def test_v1_string_source_refuses(self) -> None:
        # The V1 receipt bytes are a different String implementation; they are read from the
        # checkout's Git objects (the jdk-backing job checks out with fetch-depth 0). V1 predates
        # the contentEquals route, so the checker refuses it before it reads the receipt; the V2
        # case above is the one that reaches the digest comparison.
        data = git_blob(V1_STRING_BLOB)
        if data is None:
            self.skipTest("V1 String.java blob " + V1_STRING_BLOB + " is not in this checkout's Git objects")
        self.assertEqual(hashlib.sha256(data).hexdigest(), V1_STRING)
        (self.root / STRING).write_bytes(data)
        self.assert_refused("missing-route=String.contentEquals")

    def test_changed_bridge_test_source_refuses(self) -> None:
        path = self.root / TEST
        path.write_bytes(path.read_bytes() + b"\n")
        self.assert_refused("receipt-hash-drift")

    def test_current_rows_rewritten_in_place_refuse(self) -> None:
        # A successor that edits String.java and the V3 digest to match, instead of appending V4.
        path = self.root / STRING
        path.write_bytes(path.read_bytes() + b"\n")
        self.set_current_string_digest(hashlib.sha256(path.read_bytes()).hexdigest())
        self.assert_refused("receipt-current-hash-drift")

    def test_promoted_current_state_unpinned_refuses(self) -> None:
        self.set_cell(V3_STRING, 8, b"PROMOTED")
        self.assert_refused("receipt-current-hash-drift")

    def test_promoted_current_state_refuses(self) -> None:
        for line in range(V3_BRIDGE, V3_TEST + 1):
            self.set_cell(line, 8, b"PROMOTED")
        self.repin_current()
        self.assert_refused("receipt-current-binding-drift")

    def test_previous_schema_in_current_rows_refuses(self) -> None:
        for line in range(V3_BRIDGE, V3_TEST + 1):
            self.set_cell(line, 0, b"M3JDK21_STRING_PRECOMPUTE_BRIDGE_V2")
        self.repin_current()
        self.assert_refused("receipt-current-binding-drift")

    def test_swapped_current_rows_refuse(self) -> None:
        lines = self.receipt_lines()
        lines[V3_BRIDGE], lines[V3_STRING] = lines[V3_STRING], lines[V3_BRIDGE]
        self.write_receipt(lines)
        self.repin_current()
        self.assert_refused("receipt-current-binding-drift")

    def test_non_hex_recipe_blob_refuses(self) -> None:
        for line in range(V3_BRIDGE, V3_TEST + 1):
            cells = self.receipt_lines()[line].split(b"\t")
            self.set_cell(line, 5, cells[5].upper())
        self.repin_current()
        self.assert_refused("receipt-current-binding-drift")

    def test_non_hex_bases_refuse(self) -> None:
        for column in (6, 7):
            with self.subTest(column=column):
                self.setUp()
                for line in range(V3_BRIDGE, V3_TEST + 1):
                    self.set_cell(line, column, b"g" * 40)
                self.repin_current()
                self.assert_refused("receipt-current-binding-drift")

    def test_non_hex_current_digest_refuses(self) -> None:
        self.set_current_string_digest("G" * 64)
        self.repin_current()
        self.assert_refused("receipt-current-binding-drift")

    def test_successor_not_advanced_refuses(self) -> None:
        # V3 rows that repeat every V2 digest record no successor.
        self.set_current_string_digest(V2_STRING)
        self.repin_current()
        self.assert_refused("successor-not-advanced=M3JDK21_STRING_PRECOMPUTE_BRIDGE_V3")

    def test_successor_rollback_to_v1_refuses(self) -> None:
        self.set_current_string_digest(V1_STRING)
        self.repin_current()
        self.assert_refused("successor-rollback=" + STRING)

    def test_split_recipe_binding_refuses(self) -> None:
        # All V3 rows must name one Synexia recipe and the same base revisions.
        self.set_cell(V3_STRING, 5, b"0" * 40)
        self.repin_current()
        self.assert_refused("receipt-current-binding-drift")

    def test_current_rows_without_synexia_recipe_refuse(self) -> None:
        for line in range(V3_BRIDGE, V3_TEST + 1):
            self.set_cell(line, 4, b"local/hand-edit.yml")
        self.repin_current()
        self.assert_refused("receipt-current-binding-drift")

    def test_appended_v4_successor_passes(self) -> None:
        # The successor procedure: append V4, pin V3 as history and V4 as current.
        path = self.root / STRING
        path.write_bytes(path.read_bytes() + b"\n")
        self.append_v4({STRING: hashlib.sha256(path.read_bytes()).hexdigest()})
        result = self.run_checker()
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_v4_successor_rollback_to_v2_refuses(self) -> None:
        # Once V3 is history, V4 may not return String.java to the V2 digest that V3 replaced.
        self.append_v4({STRING: V2_STRING})
        self.assert_refused("successor-rollback=" + STRING)

    def test_v4_successor_bridge_rollback_to_v1_refuses(self) -> None:
        self.append_v4({BRIDGE: V1_BRIDGE})
        self.assert_refused("successor-rollback=" + BRIDGE)

    def test_v4_successor_not_advanced_refuses(self) -> None:
        self.append_v4({})
        self.assert_refused("successor-not-advanced=M3JDK21_STRING_PRECOMPUTE_BRIDGE_V4")

    def test_v4_successor_reordered_v3_history_refuses(self) -> None:
        # Moving V3 into the history pin does not let a successor rewrite it: the version layout
        # still binds every historical block, even when the copied checker pins the edited bytes.
        self.append_v4({STRING: hashlib.sha256(b"successor").hexdigest()})
        lines = self.receipt_lines()
        lines[V3_BRIDGE], lines[V3_STRING] = lines[V3_STRING], lines[V3_BRIDGE]
        self.write_receipt(lines)
        self.repin(HISTORY + 3)
        self.assert_refused("receipt-version-layout=M3JDK21_STRING_PRECOMPUTE_BRIDGE_V3")

    def test_receipt_v2_row_repinned_to_current_refuses(self) -> None:
        # Rewriting the historical V2 row to the current digest must not replace the receipt.
        current = hashlib.sha256((self.root / STRING).read_bytes()).hexdigest()
        lines = self.receipt_lines()
        self.assertEqual(lines[5].count(V2_STRING.encode()), 1)
        lines[5] = lines[5].replace(V2_STRING.encode(), current.encode())
        self.write_receipt(lines)
        self.assert_refused("historical-receipt-hash-drift")

    def test_altered_historical_v1_row_refuses(self) -> None:
        lines = self.receipt_lines()
        lines[1] = lines[1].replace(b"\t", b"\t ", 1)
        self.write_receipt(lines)
        self.assert_refused("historical-receipt-hash-drift")

    def test_appended_receipt_row_refuses(self) -> None:
        path = self.root / RECEIPT
        path.write_bytes(path.read_bytes() + self.receipt_lines()[-1])
        self.assert_refused("receipt-cardinality")

    def test_dropped_current_row_refuses(self) -> None:
        self.write_receipt(self.receipt_lines()[:-1])
        self.assert_refused("receipt-cardinality")

    def test_missing_bridge_route_refuses(self) -> None:
        path = self.root / STRING
        data = path.read_bytes()
        self.assertIn(b"M3StringPrecomputeBridge.stripTrailing(", data)
        path.write_bytes(data.replace(b"M3StringPrecomputeBridge.stripTrailing(",
                                      b"M3StringPrecomputeBridge.unrouted("))
        self.assert_refused("missing-route=M3StringPrecomputeBridge.stripTrailing(")

    def test_missing_receipt_refuses(self) -> None:
        (self.root / RECEIPT).unlink()
        self.assert_refused("missing=" + RECEIPT)


if __name__ == "__main__":
    unittest.main()
