# SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
"""Regression tests for the exact scalar-view source successor receiver."""
import importlib.util
import unittest
from pathlib import Path

SPEC = importlib.util.spec_from_file_location('spring_receiver', Path(__file__).with_name('verify.py'))
RECEIVER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(RECEIVER)


class ScalarSuccessorTest(unittest.TestCase):
    def setUp(self):
        self.template = RECEIVER.read(RECEIVER.OWNER / 'M3SingleValueMapView.java.txt')
        self.live = RECEIVER.read(RECEIVER.ROOT / RECEIVER.SCALAR_VIEW)

    def test_exact_two_stage_replay_matches_live_owner(self):
        widened = RECEIVER.replay(self.template, RECEIVER.WIDEN_TARGET)
        self.assertEqual(RECEIVER.WIDENED_SHA256, RECEIVER.sha256(widened))
        self.assertEqual(self.live, RECEIVER.scalar_successor(self.template))
        self.assertEqual(RECEIVER.RESTORED_SHA256, RECEIVER.sha256(self.live))
        RECEIVER.verify_live(RECEIVER.SCALAR_VIEW, self.template, self.live)

    def test_historical_and_widened_only_states_are_not_current(self):
        widened = RECEIVER.replay(self.template, RECEIVER.WIDEN_TARGET)
        for candidate in (self.template, widened, self.live + b'\n'):
            with self.subTest(candidate_sha=RECEIVER.sha256(candidate)):
                with self.assertRaisesRegex(RuntimeError, 'qualified source/template drift'):
                    RECEIVER.verify_live(RECEIVER.SCALAR_VIEW, self.template, candidate)

    def test_tampered_original_refuses(self):
        with self.assertRaisesRegex(RuntimeError, 'historical template drift'):
            RECEIVER.scalar_successor(self.template + b'\n')

    def test_anchor_absence_or_duplicate_refuses(self):
        anchor, _ = RECEIVER.WIDEN_TARGET[0]
        for source in (b'', anchor + anchor):
            with self.assertRaisesRegex(RuntimeError, 'anchor drift'):
                RECEIVER.replay(source, RECEIVER.WIDEN_TARGET)

    def test_other_original_owners_still_require_exact_templates(self):
        for path in RECEIVER.EXPECTED:
            if path == RECEIVER.SCALAR_VIEW:
                continue
            template = RECEIVER.read(RECEIVER.OWNER / (Path(path).name + '.txt'))
            RECEIVER.verify_live(path, template, RECEIVER.read(RECEIVER.ROOT / path))
            with self.assertRaisesRegex(RuntimeError, 'qualified source/template drift'):
                RECEIVER.verify_live(path, template, template + b'\n')


if __name__ == '__main__':
    unittest.main()
