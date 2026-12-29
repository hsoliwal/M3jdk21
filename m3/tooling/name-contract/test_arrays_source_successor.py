# SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
"""Fail-closed receipt and patch checks over real M3JDK21 source."""
import copy
import importlib.util
import json
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parent
FILE = ROOT / "receipts/arrays-source-successor/verify.py"
SPEC = importlib.util.spec_from_file_location("m3_arrays_8309665", FILE)
VERIFY = importlib.util.module_from_spec(SPEC)
assert SPEC.loader is not None
SPEC.loader.exec_module(VERIFY)


class ArraysJdk8309665SourceTest(unittest.TestCase):
    def test_historical_and_current_source_reconstruction(self):
        self.assertIn("SUCCESSOR_PASS", VERIFY.verify())

    def test_current_source_mutation_rejected(self):
        current = VERIFY.read(VERIFY.ROOT / VERIFY.SOURCE)
        patch = VERIFY.read(FILE.parent / "jdk-8309665.patch.txt")
        with self.assertRaisesRegex(ValueError, "identity drift"):
            VERIFY.reconstruct_source_chain(current + b"\n// mutated\n", VERIFY.read(VERIFY.CURRENT_PATCH), patch)

    def test_patch_mutation_rejected(self):
        current = VERIFY.read(VERIFY.ROOT / VERIFY.SOURCE)
        patch = VERIFY.read(FILE.parent / "jdk-8309665.patch.txt")
        with self.assertRaisesRegex(ValueError, "identity drift"):
            VERIFY.reconstruct_source_chain(current, VERIFY.read(VERIFY.CURRENT_PATCH), patch + b"\n# mutated\n")

    def test_live_successor_patch_mutation_rejected(self):
        with self.assertRaisesRegex(ValueError, "identity drift"):
            VERIFY.reconstruct_source_chain(
                VERIFY.read(VERIFY.ROOT / VERIFY.SOURCE),
                VERIFY.read(VERIFY.CURRENT_PATCH) + b"\n# mutated\n",
                VERIFY.read(FILE.parent / "jdk-8309665.patch.txt"))

    def test_original_and_intermediate_source_pins_survive_live_successor(self):
        historical, original = VERIFY.reconstruct_source_chain(
            VERIFY.read(VERIFY.ROOT / VERIFY.SOURCE), VERIFY.read(VERIFY.CURRENT_PATCH),
            VERIFY.read(FILE.parent / "jdk-8309665.patch.txt"))
        self.assertEqual(VERIFY.git_blob(historical), VERIFY.NEW_BLOB)
        self.assertEqual(VERIFY.git_blob(original), VERIFY.OLD_BLOB)
        self.assertNotEqual(historical, original)

    def companion_args(self):
        rows = json.loads(VERIFY.read(VERIFY.ROOT / VERIFY.MAPPING))["migration"]["records"]
        record = next(r for r in rows if r["id"] == "m3.arrays.api-companion")
        return (record, VERIFY.read(VERIFY.COMPANION_RECEIPT), VERIFY.read(VERIFY.ROOT / VERIFY.COMPANION),
                VERIFY.read(VERIFY.COMPANION_PATCH), json.loads(VERIFY.read(VERIFY.CURRENT_RECEIPT)))

    def test_companion_receipt_patch_and_live_mutations_refused(self):
        args = self.companion_args()
        for index in (1, 2, 3):
            changed = list(args)
            changed[index] += b"\n"
            with self.subTest(index=index), self.assertRaisesRegex(ValueError, "identity drift"):
                VERIFY.verify_companion(*changed)

    def test_current_and_previous_companion_mapping_mutations_refused(self):
        args = self.companion_args()
        for history in (False, True):
            record = copy.deepcopy(args[0])
            rows = record["lineage"]["previous_targets"] if history else record["targets"]
            next(row for row in rows if row["path"] == VERIFY.COMPANION)["symbol"] = "wrong"
            with self.subTest(history=history), self.assertRaisesRegex(ValueError, "mapping identity drift"):
                VERIFY.verify_companion(record, *args[1:])

    def test_mapping_sync_change_refused(self):
        record, *rest = self.companion_args()
        record["sync"]["target_revision"] = record["sync"]["source_revision"]
        with self.assertRaisesRegex(ValueError, "sync changed"):
            VERIFY.verify_companion(record, *rest)


if __name__ == "__main__":
    unittest.main()
