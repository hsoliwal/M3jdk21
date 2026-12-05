#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors.
"""Refusal controls for check-m3string-precompute-bridge.py on an exact copy of its sources.

The checker resolves its root from its own location, so each case copies the checker and the
four files it reads into a temporary tree with the same layout and runs it there.
"""
from __future__ import annotations

import hashlib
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
# String.java digests of the V1 and V2 receipt rows. The V2 bytes are also master 6c3ba29d's.
V1_STRING = "21eba98ca8c5f00e0e0c96961d23304b72cb15b4b0499706dc87de1f2a91e389"
V2_STRING = "f981017334c1e9c0f537988aa988cb91f6196fbc6e4c8b0114b305dd4f748872"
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


class PrecomputeBridgeCheckerTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        source = Path(__file__).resolve().parents[2]
        for name in SOURCES:
            destination = self.root / name
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_bytes((source / name).read_bytes())

    def run_checker(self) -> subprocess.CompletedProcess:
        return subprocess.run([sys.executable, "-B", str(self.root / CHECKER)],
                              capture_output=True, text=True, timeout=120)

    def assert_refused(self, reason: str) -> None:
        result = self.run_checker()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("M3_STRING_PRECOMPUTE_BRIDGE_FAIL|" + reason, result.stderr)
        self.assertNotIn("M3_STRING_PRECOMPUTE_BRIDGE_SOURCE_PASS", result.stdout)

    def receipt_lines(self) -> list[bytes]:
        return (self.root / RECEIPT).read_bytes().splitlines(keepends=True)

    def set_current_string_digest(self, digest: str) -> None:
        lines = self.receipt_lines()
        cells = lines[8].split(b"\t")
        self.assertEqual(cells[0], b"M3JDK21_STRING_PRECOMPUTE_BRIDGE_V3")
        self.assertEqual(cells[1], STRING.encode())
        cells[2] = digest.encode()
        lines[8] = b"\t".join(cells)
        (self.root / RECEIPT).write_bytes(b"".join(lines))

    def test_exact_sources_pass_twice(self) -> None:
        first = self.run_checker()
        self.assertEqual(first.returncode, 0, first.stderr)
        self.assertEqual(first.stdout, self.run_checker().stdout)
        self.assertEqual(first.stdout.strip(),
                         "M3_STRING_PRECOMPUTE_BRIDGE_SOURCE_PASS|targets=3|routes=11"
                         "|runtimeDependency=0|bridgeFields=0")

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

    def test_changed_bridge_test_source_refuses(self) -> None:
        path = self.root / TEST
        path.write_bytes(path.read_bytes() + b"\n")
        self.assert_refused("receipt-hash-drift")

    def test_successor_not_advanced_refuses(self) -> None:
        # V3 rows that repeat every V2 digest record no successor.
        self.set_current_string_digest(V2_STRING)
        self.assert_refused("successor-not-advanced=M3JDK21_STRING_PRECOMPUTE_BRIDGE_V3")

    def test_successor_rollback_to_v1_refuses(self) -> None:
        self.set_current_string_digest(V1_STRING)
        self.assert_refused("successor-rollback=" + STRING)

    def test_split_recipe_binding_refuses(self) -> None:
        # All V3 rows must name one Synexia recipe and the same base revisions.
        lines = self.receipt_lines()
        cells = lines[9].split(b"\t")
        cells[5] = b"0" * 40
        lines[9] = b"\t".join(cells)
        (self.root / RECEIPT).write_bytes(b"".join(lines))
        self.assert_refused("receipt-current-binding-drift")

    def test_current_rows_without_synexia_recipe_refuse(self) -> None:
        lines = self.receipt_lines()
        for index in range(7, 10):
            cells = lines[index].split(b"\t")
            cells[4] = b"local/hand-edit.yml"
            lines[index] = b"\t".join(cells)
        (self.root / RECEIPT).write_bytes(b"".join(lines))
        self.assert_refused("receipt-current-binding-drift")

    def test_receipt_v2_row_repinned_to_current_refuses(self) -> None:
        # Rewriting the historical V2 row to the current digest must not replace the receipt.
        current = hashlib.sha256((self.root / STRING).read_bytes()).hexdigest()
        lines = self.receipt_lines()
        self.assertEqual(lines[5].count(V2_STRING.encode()), 1)
        lines[5] = lines[5].replace(V2_STRING.encode(), current.encode())
        (self.root / RECEIPT).write_bytes(b"".join(lines))
        self.assert_refused("historical-receipt-hash-drift")

    def test_altered_historical_v1_row_refuses(self) -> None:
        lines = self.receipt_lines()
        lines[1] = lines[1].replace(b"\t", b"\t ", 1)
        (self.root / RECEIPT).write_bytes(b"".join(lines))
        self.assert_refused("historical-receipt-hash-drift")

    def test_appended_receipt_row_refuses(self) -> None:
        path = self.root / RECEIPT
        path.write_bytes(path.read_bytes() + self.receipt_lines()[-1])
        self.assert_refused("receipt-cardinality")

    def test_dropped_current_row_refuses(self) -> None:
        (self.root / RECEIPT).write_bytes(b"".join(self.receipt_lines()[:-1]))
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
