# SPDX-License-Identifier: Apache-2.0
"""Adversarial tests for the independent *read-only* receiver preflight."""
import hashlib
import tempfile
import unittest
from pathlib import Path

from m3_swing_jni_receiver_preflight import (
    LIB_OWNER,
    MISSING_RECEIVER_TARGETS,
    evaluate,
)


class PreflightTests(unittest.TestCase):
    def setUp(self):
        self.scratch = tempfile.TemporaryDirectory()
        self.addCleanup(self.scratch.cleanup)
        self.root = Path(self.scratch.name)
        self.lib = self.root / LIB_OWNER
        self.lib.parent.mkdir(parents=True, exist_ok=True)
        self.body = b"# isolated fixture, not the real OpenJDK Lib.gmk\n"
        self.lib.write_bytes(self.body)
        self.expected = hashlib.sha256(self.body).hexdigest()

    def check(self):
        return evaluate(self.root, expected_lib_sha=self.expected)

    def test_all_seven_valid_exact_preimages(self):
        report = self.check()
        self.assertEqual("PREIMAGE_PASS", report["result"])
        self.assertEqual(6, len(report["absent_receiver_targets_verified"]))
        self.assertTrue(report["all_seven_preimages_match"])
        self.assertFalse(report["product_sources_written"])

    def test_changed_build_owner_fails_closed_without_writing(self):
        self.lib.write_bytes(self.body + b"# modified build owner\n")
        before = self.lib.read_bytes()
        report = self.check()
        self.assertEqual("PREIMAGE_REFUSE", report["result"])
        self.assertNotEqual(self.expected, report["observed_lib_sha256"])
        self.assertEqual(before, self.lib.read_bytes())

    def test_existing_java_target_is_not_overwritten(self):
        candidate = self.root / MISSING_RECEIVER_TARGETS[0]
        candidate.parent.mkdir(parents=True, exist_ok=True)
        candidate.write_text("class ExistingOwner {}\n", encoding="utf-8")
        report = self.check()
        self.assertEqual("PREIMAGE_REFUSE", report["result"])
        self.assertEqual([MISSING_RECEIVER_TARGETS[0]],
                         report["occupied_or_symlinked_receiver_targets"])
        self.assertEqual("class ExistingOwner {}\n", candidate.read_text())

    def test_existing_native_target_is_not_overwritten(self):
        candidate = self.root / MISSING_RECEIVER_TARGETS[2]
        candidate.parent.mkdir(parents=True, exist_ok=True)
        candidate.write_bytes(b"/* old native owner */\n")
        self.assertEqual("PREIMAGE_REFUSE", self.check()["result"])
        self.assertEqual(b"/* old native owner */\n", candidate.read_bytes())

    def test_test_target_collisions_refused(self):
        for path in MISSING_RECEIVER_TARGETS[3:]:
            candidate = self.root / path
            candidate.parent.mkdir(parents=True, exist_ok=True)
            candidate.write_text("existing test\n", encoding="utf-8")
        report = self.check()
        self.assertEqual("PREIMAGE_REFUSE", report["result"])
        self.assertEqual(list(MISSING_RECEIVER_TARGETS[3:]),
                         report["occupied_or_symlinked_receiver_targets"])

    def test_dangling_symlink_target_refused(self):
        target = self.root / MISSING_RECEIVER_TARGETS[1]
        target.parent.mkdir(parents=True, exist_ok=True)
        try:
            target.symlink_to(self.root / "not-found.java")
        except (OSError, NotImplementedError) as exception:
            self.skipTest(f"symlinks unsupported: {exception}")
        report = self.check()
        self.assertEqual("PREIMAGE_REFUSE", report["result"])
        self.assertEqual([MISSING_RECEIVER_TARGETS[1]],
                         report["occupied_or_symlinked_receiver_targets"])

    def test_build_owner_symlink_refused(self):
        real = self.root / "other-Lib.gmk"
        real.write_bytes(self.body)
        self.lib.unlink()
        try:
            self.lib.symlink_to(real)
        except (OSError, NotImplementedError) as exception:
            self.skipTest(f"symlinks unsupported: {exception}")
        report = self.check()
        self.assertEqual("PREIMAGE_REFUSE", report["result"])
        self.assertFalse(report["lib_owner_present_regular_file"])

    def test_missing_build_owner_refused(self):
        self.lib.unlink()
        report = self.check()
        self.assertEqual("PREIMAGE_REFUSE", report["result"])
        self.assertIsNone(report["observed_lib_sha256"])


if __name__ == "__main__":
    unittest.main()
