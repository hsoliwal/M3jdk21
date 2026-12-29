#!/usr/bin/env python3
"""Exercise historical atom reversibility plus current superseding fixed-point custody."""
import importlib.util
import json
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("char_array_copy_recipe", HERE / "apply.py")
RECIPE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(RECIPE)
MANIFEST = json.loads((HERE / "manifest.json").read_text())


class CharArrayCopyRecipeTest(unittest.TestCase):
    @staticmethod
    def current_name(name):
        hashes = MANIFEST["files"][name]
        source = RECIPE.ROOT / name
        if source.is_file():
            return name
        replacement = hashes.get("superseded_by")
        if replacement is None:
            return name
        return replacement["path"]

    def seed_current(self, target):
        for name in MANIFEST["files"]:
            current_name = self.current_name(name)
            source = RECIPE.ROOT / current_name
            target_file = target / current_name
            target_file.parent.mkdir(parents=True, exist_ok=True)
            target_file.write_bytes(source.read_bytes())

    def snapshot(self, target):
        return {
            self.current_name(name): (target / self.current_name(name)).read_bytes()
            for name in MANIFEST["files"]
        }

    def test_current_canonical_tree_is_sealed_superseding_fixed_point(self):
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder)
            self.seed_current(target)
            before = self.snapshot(target)
            self.assertEqual("superseded", RECIPE.apply(target, check=True))
            self.assertEqual("superseded", RECIPE.apply(target))
            self.assertEqual("superseded", RECIPE.apply(target, reverse=True))
            self.assertEqual(before, self.snapshot(target))

    def test_historical_transform_atoms_remain_forward_reverse_reversible(self):
        engine_before = ("prefix\n" + RECIPE.OLD_COPY + "suffix\n").encode("utf-8")
        engine_after = RECIPE.transform(RECIPE.ENGINE, engine_before)
        self.assertIn(RECIPE.NEW_COPY.encode("utf-8"), engine_after)
        self.assertEqual(
            engine_before,
            RECIPE.transform(RECIPE.ENGINE, engine_after, reverse=True))

        test_before = (
            "prefix\n"
            + RECIPE.OLD_CALL
            + "\nseparator\n"
            + RECIPE.OLD_HELPER
            + "suffix\n"
        ).encode("utf-8")
        test_after = RECIPE.transform(RECIPE.TEST, test_before)
        self.assertIn(RECIPE.NEW_CALL.encode("utf-8"), test_after)
        self.assertIn(RECIPE.NEW_HELPER.encode("utf-8"), test_after)
        self.assertEqual(
            test_before,
            RECIPE.transform(RECIPE.TEST, test_after, reverse=True))

    def test_each_unknown_drift_is_refused_without_partial_write(self):
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder)
            self.seed_current(target)
            for name in MANIFEST["files"]:
                current_name = self.current_name(name)
                path = target / current_name
                original = path.read_bytes()
                path.write_bytes(original + b"\n")
                snapshot = self.snapshot(target)
                with self.assertRaisesRegex(
                        ValueError, "source drift|superseded owner drift"):
                    RECIPE.apply(target)
                self.assertEqual(snapshot, self.snapshot(target))
                path.write_bytes(original)

    def test_symlink_target_is_refused(self):
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder)
            self.seed_current(target)
            first_name = self.current_name(RECIPE.ENGINE)
            first = target / first_name
            first.unlink()
            first.symlink_to(RECIPE.ROOT / first_name)
            with self.assertRaisesRegex(ValueError, "symlink path"):
                RECIPE.apply(target)

    def test_git_blob_uses_the_repository_nul_framing(self):
        source = RECIPE.ROOT / "src/java.base/share/classes/java/lang/M3String.java"
        self.assertEqual(
            "a34d48c8acc452cabfe371f286225f7d3faab6e5",
            RECIPE.git_blob(source.read_bytes()),
        )
        seal = MANIFEST["files"][RECIPE.ENGINE]
        lineage = seal["supersession_history"]
        expected = [
            ("4402dca8d07dc7a98eb70bc6d003a78a1f08803f",
             "bcbe4d4da2903dc27ad65155aa5d632c0c57c759"),
            ("5eeb841168ed420085223806fefcfca8d1b6b3ca",
             "8a57ca4f085e4e8f1f1d9f2ec0fdb2fc5888597e"),
            ("9237d21cccc0d700555ccc4eab3b87edb2833af3",
             "8ddd767e9198f5716ebde4aada80b91591125d9d"),
            ("a1d954c40142227f05e85e219bfe51373f0b8247",
             "8e6210786da64740068e7b2414fb7adc67ede204"),
            ("c557eaac543e7e9f57d62e4b9c0d236ed20af6d4",
             "e9ec53202cf21d162c6b0f70341c2ab2563cf20d"),
            ("0191692eb132899e6cd492450e5ef530cd7b319b",
             "0e9c5297b3f8938e3744a313966520662607d952"),
            ("f962f6c1e702e3f6c5eb8bbb2378832111b8706a",
             "5359383ecd2d5e541483b626a2eebe34b7d97d17"),
            ("fa049a8467cf4842799b272eac68adb70e5fcdff",
             "9f03fef9e983f3e8048fa6b40b5b4f3048fd35a0"),
            ("1eebe9719db79a811424ae66e9149d4980401343",
             "dcbb95461751324555586df2dc70b3163b3c069c"),
            ("3d382da0639597258445fbe81137d1d763a5e10e",
             "ec0515c40ba40193cdd84976fec180e361bc0b40"),
            ("59a42d8c1842ea9d3af9eea96467e78f5e28de27",
             "8a48a69fb8f861fe83e400325ebd4526fa340a6c"),
            ("31b1943156e95ffbb79b7f19c8851b9fc4b05be4",
             "adf6e2be41d7ea928aae8ae70447d90d394cd0d1"),
            ("085dc06fa2519806fcb1e817357e42b5128ad189",
             "f47dde4912517b4638ec690e31499e6dbe8f39dd"),
            ("b0c9c41e16949a5dbe0c522cb0d4031774e5cc05",
             "d4a3553749b62f11507bd6e648fe2f09337ef17c"),
            ("2bef6c5e77a83df77c70ad6f68a421ed1f12cb10",
             "428e527043dbc093117257fc917da067364819cd"),
            ("82abfa566ab954bda0154f28891b63b6adefea4c",
             "18755e06deeaf6854370a2ca97203bae8711751f"),
            ("b1d13d047ad2c4d391db1b1e492f80997006e2cf",
             "9e47de7bda49ef640df42a4e2c58bff56b816bf5"),
            ("a6d76f7e4e7b2d447d9dbb0f4015c270d65a1468",
             "fa78f49ecc4effbea4a5ac7d9a209ceac5ffdb50"),
            ("5503666a743ba36d74e8513ddce1a16f7886a88f",
             "d0420ab1eac42f22351c411aa9b6f1c69bffdb52"),
            ("26187110b17f343702e06445956356d3318ca3ed",
             "410f1b2d147b6d1986c9e9b53fc2a826945dbabd"),
            ("f10f0af1b28b885a99c86bd3239c5616d80d8b68",
             "d0e5450979819d46ef3ba057afc7dba4263439b6"),
            ("51fff3422124b935bd9842925adcc84562912f34",
             "346cfcb17b72bb8e06648004fd5e2b91183ce100"),
            ("b465ddea325ad89b7a716936e6fd7055febf9ff6",
             "7c873e121509b3b6431ab522b1dab0aa1e6907e3"),
            ("8362977e134151ead229e6161783bd05982cc2d3",
             "1e387486e5a3629f95d11e1bbeb033bbda5ad13d"),
            ("7250c96f96c90bc2f5336c4ac1a9d85e03054e02",
             "0347dd51a69c513c0f0fd3c0c7b3650cdfe899b4"),
            ("5afe24100b067f30c870f4d73e5b7ea96586a942",
             "9de5cc32ece2d76f6c9bd9a24f0aeba82834842b"),
            ("9d5ff214d4648aaf5f6ced8220b7e8d31d551c34",
             "a34d48c8acc452cabfe371f286225f7d3faab6e5"),
        ]
        self.assertEqual(
            expected,
            [(record["source_commit"], record["git_blob"]) for record in lineage],
        )
        self.assertEqual(len(expected), len({item[0] for item in expected}))
        self.assertEqual(len(expected), len({item[1] for item in expected}))
        self.assertTrue(all(record["source_path"] == seal["superseded_by"]["path"]
                            for record in lineage))
        self.assertEqual(expected[-1][1], seal["superseded_by"]["git_blob"])

    def test_manifest_superseded_hashes_are_current_exact_sources(self):
        for name, hashes in MANIFEST["files"].items():
            source = RECIPE.ROOT / name
            replacement = hashes.get("superseded_by")
            if replacement is not None and not source.exists():
                replacement_source = RECIPE.ROOT / replacement["path"]
                self.assertTrue(replacement_source.is_file(), replacement["path"])
                self.assertEqual(
                    replacement["git_blob"],
                    RECIPE.git_blob(replacement_source.read_bytes()),
                    replacement["path"],
                )
                continue
            actual = RECIPE.digest(source.read_bytes())
            self.assertIn(actual, hashes.get("superseded", []), name)
            self.assertNotEqual(hashes["before"], actual)
            self.assertNotEqual(hashes["after"], actual)

    def test_missing_or_drifted_replacement_owner_refuses_without_recreating_history(self):
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder)
            self.seed_current(target)
            replacement = MANIFEST["files"][RECIPE.ENGINE]["superseded_by"]["path"]
            replacement_path = target / replacement
            replacement_path.unlink()
            with self.assertRaisesRegex(ValueError, "superseded owner missing"):
                RECIPE.apply(target)
            self.assertFalse((target / RECIPE.ENGINE).exists())

        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder)
            self.seed_current(target)
            replacement = MANIFEST["files"][RECIPE.ENGINE]["superseded_by"]["path"]
            replacement_path = target / replacement
            replacement_path.write_bytes(replacement_path.read_bytes() + b"\n")
            with self.assertRaisesRegex(ValueError, "superseded owner drift"):
                RECIPE.apply(target)
            self.assertFalse((target / RECIPE.ENGINE).exists())


if __name__ == "__main__":
    unittest.main()
