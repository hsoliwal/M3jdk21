#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors.
"""Refusal controls for check-m3string-precompute-bridge.py on an exact copy of its sources.

The checker resolves its root from its own location, so each case copies the checker and the
four files it reads into a temporary tree with the same layout and runs it there.
"""
from __future__ import annotations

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
# Digest of String.java recorded by the V2 receipt rows, and the #3564 successor.
V2_STRING = "f981017334c1e9c0f537988aa988cb91f6196fbc6e4c8b0114b305dd4f748872"
SUCCESSOR_STRING = "5ce9ec9e441a9d0985d3a75c0fc765cfa0ed6b371aa8f403aa640dd7df0fa5db"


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

    def replace_bytes(self, relative: str, old: bytes, new: bytes) -> None:
        path = self.root / relative
        data = path.read_bytes()
        self.assertEqual(data.count(old), 1, relative)
        path.write_bytes(data.replace(old, new))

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

    def test_changed_bridge_test_source_refuses(self) -> None:
        path = self.root / TEST
        path.write_bytes(path.read_bytes() + b"\n")
        self.assert_refused("receipt-hash-drift")

    def test_successor_must_extend_the_v2_receipt_digest(self) -> None:
        # A successor that does not start from the receipt's own digest is not a chain.
        self.replace_bytes(CHECKER, ('     "' + V2_STRING + '",\n     "'
                                     + SUCCESSOR_STRING).encode(),
                           ('     "' + "0" * 64 + '",\n     "' + SUCCESSOR_STRING).encode())
        self.assert_refused("successor-chain-break=" + STRING)

    def test_receipt_repinned_to_successor_refuses(self) -> None:
        # Rewriting the historical V2 row to the new digest must not replace the chain.
        self.replace_bytes(RECEIPT, V2_STRING.encode(), SUCCESSOR_STRING.encode())
        self.assert_refused("receipt-current-binding-drift")

    def test_altered_historical_v1_row_refuses(self) -> None:
        path = self.root / RECEIPT
        lines = path.read_bytes().splitlines(keepends=True)
        lines[1] = lines[1].replace(b"\t", b"\t ", 1)
        path.write_bytes(b"".join(lines))
        self.assert_refused("historical-receipt-hash-drift")

    def test_appended_receipt_row_refuses(self) -> None:
        path = self.root / RECEIPT
        path.write_bytes(path.read_bytes() + path.read_bytes().splitlines(keepends=True)[-1])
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
