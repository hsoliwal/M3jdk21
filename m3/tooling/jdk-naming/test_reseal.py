# SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
"""Real-Git fixtures for reseal.py: after a tree-mode rename, sha256 and blob pins and path pins in manifests follow
the renamed files, a receipt pinning a manifest is resealed after the manifest (dependency order, any depth), a pin
cycle terminates and is reported, an old digest that still names bytes in the tree is reported as ambiguous instead
of guessed, and the resealed commit reaches a fixed point."""
from __future__ import annotations

import hashlib
import gc
import importlib.util
import json
import subprocess
import tempfile
import unittest
from unittest import mock
import warnings
from pathlib import Path

SPEC = importlib.util.spec_from_file_location("reseal", Path(__file__).with_name("reseal.py"))
rs = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(rs)
jn = rs.jn

JAVA = "package com.synexia.x;\nclass SynexiaFoo {}\n"
JAVA_RENAMED = "package jdk.internal.m3.x;\nclass M3Foo {}\n"


def sha256(text: str) -> str:
    return hashlib.sha256(text.encode()).hexdigest()


def blob(text: str) -> str:
    data = text.encode()
    return hashlib.sha1(b"blob %d\0" % len(data) + data).hexdigest()


def identity(data: bytes) -> dict:
    return {"bytes": len(data), "sha256": hashlib.sha256(data).hexdigest(),
            "gitBlob": hashlib.sha1(b"blob " + str(len(data)).encode("ascii") + b"\0" + data).hexdigest()}


class ResealTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        subprocess.run(["git", "init", "-q", str(self.root)], check=True)
        for key, value in (("core.autocrlf", "false"), ("user.name", "t"), ("user.email", "t@example.com")):
            subprocess.run(["git", "-C", str(self.root), "config", key, value], check=True)

    def tearDown(self):
        self.tmp.cleanup()

    def put(self, rel, text):
        path = self.root / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8", newline="\n")
        subprocess.run(["git", "-C", str(self.root), "add", rel], check=True)

    def put_bytes(self, rel, data):
        path = self.root / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
        subprocess.run(["git", "-C", str(self.root), "add", rel], check=True)

    def commit(self):
        subprocess.run(["git", "-C", str(self.root), "commit", "-q", "-m", "fixture"], check=True)
        return jn.git(self.root, "rev-parse", "HEAD")

    def show(self, rev, path):
        return subprocess.run(["git", "-C", str(self.root), "show", f"{rev}:{path}"], check=True,
                              capture_output=True).stdout.decode()

    def renamed(self):
        base = self.commit()
        return base, jn.apply_tree(self.root, base, "refs/heads/renamed", "rename")

    def test_frozen_collection_receipts_are_not_rewritten_or_resealed(self):
        """A historical pin can name old paths and digests on purpose.
        Preserve exact frozen bytes; still carry the independent live manifest.
        """
        frozen = (
            "m3/collections/qualification/owned-guava-minmax-priority-queue-20261018/source-bindings.json",
            "m3/collections/qualification/owned-apache-multivalue-20261024/SDK_SOURCE_BINDING_SUCCESSOR_V4.json",
            "m3/collections/qualification/owned-apache-multivalue-20261024/verify_source_binding_successor_v4.py",
        )
        self.assertTrue(all(jn.KEEP_FILES[path][0] == "PIN" for path in frozen))
        self.assertTrue(all(not jn.in_scope(path, ()) for path in frozen))
        source_before = "m3/x/src/com/synexia/x/SynexiaFoo.java"
        source_after = "m3/x/src/jdk/internal/m3/x/M3Foo.java"
        self.put(source_before, JAVA)
        original = json.dumps({"path": source_before, **identity(JAVA.encode())}) + "\n"
        expected = json.dumps({"path": source_after, **identity(JAVA_RENAMED.encode())}) + "\n"
        live = "m3/x/manifest.json"
        self.put(live, original)
        for path in frozen:
            self.put(path, original)
        base, renamed = self.renamed()
        for path in frozen:
            self.assertEqual(self.show(renamed, path), original, path)
        result = rs.reseal(self.root, base, renamed)
        self.assertEqual(result["files"][live], expected.encode())
        self.assertTrue(all(path not in result["files"] for path in frozen))
        received = rs.commit(self.root, renamed, "refs/heads/resealed",
                             "preserve immutable historical pins", result["files"])
        for path in frozen:
            self.assertEqual(self.show(received, path), original, path)
        self.assertEqual(self.show(received, live), expected)

    def test_protected_original_digest_remains_ambiguous(self):
        """PIN paths are immutable but their bytes still participate in identity lookup."""
        frozen = "m3/collections/qualification/owned-apache-multivalue-20261024/SDK_SOURCE_BINDING_SUCCESSOR_V4.json"
        self.assertEqual(jn.KEEP_FILES[frozen][0], "PIN")
        source = "m3/x/src/com/synexia/x/SynexiaFoo.java"
        receipt = "m3/x/receipt.json"
        self.put(source, JAVA)
        self.put(frozen, JAVA)  # the same historical payload has a protected copy
        original = json.dumps(identity(JAVA.encode())) + "\n"
        self.put(receipt, original)
        base, renamed = self.renamed()
        self.assertEqual(self.show(renamed, frozen), JAVA)
        result = rs.reseal(self.root, base, renamed)
        self.assertIn(sha256(JAVA), result["pins"].ambiguous)
        self.assertIn(blob(JAVA), result["pins"].ambiguous)
        self.assertNotIn(receipt, result["files"])
        self.assertNotIn(frozen, result["files"])
        received = rs.commit(self.root, renamed, "refs/heads/resealed",
                             "preserve ambiguous historical identity", result["files"])
        self.assertEqual(self.show(received, receipt), original)
        self.assertEqual(self.show(received, frozen), JAVA)
        self.assertEqual(rs.reseal(self.root, base, received)["files"], {})

    def test_pins_follow_the_renamed_file_through_a_chain_in_dependency_order(self):
        self.put("m3/x/src/com/synexia/x/SynexiaFoo.java", JAVA)
        manifest = "path\tbefore\tafter\nm3/x/src/com/synexia/x/SynexiaFoo.java\tABSENT\t%s\n" % sha256(JAVA)
        self.put("m3/x/manifest.tsv", manifest)
        receipt = '{"manifest_sha256": "%s", "path": "./m3/x/manifest.tsv"}\n' % sha256(manifest)
        self.put("m3/x/receipt.json", receipt)
        self.put("m3/x/seal.txt", "receipt blob %s\n" % blob(receipt).upper())
        base, renamed = self.renamed()
        result = rs.reseal(self.root, base, renamed)
        files = result["files"]
        self.assertEqual(result["unmapped"], [])
        self.assertEqual(result["cycles"], [])
        new_manifest = files["m3/x/manifest.tsv"].decode()
        self.assertIn("m3/x/src/jdk/internal/m3/x/M3Foo.java\tABSENT\t" + sha256(JAVA_RENAMED), new_manifest)
        new_receipt = files["m3/x/receipt.json"].decode()
        self.assertIn(sha256(new_manifest), new_receipt)
        self.assertIn('"./m3/x/manifest.tsv"', new_receipt)
        self.assertEqual(files["m3/x/seal.txt"].decode(), "receipt blob %s\n" % blob(new_receipt).upper())
        self.assertGreaterEqual(result["layers"], 3)
        commit = rs.commit(self.root, renamed, "refs/heads/resealed", "reseal", dict(files, **{rs.LEDGER: rs.ledger(result)}))
        self.assertEqual(rs.reseal(self.root, renamed, commit)["files"], {})
        self.assertIn("SHA256\t%s\t%s" % (sha256(JAVA), sha256(JAVA_RENAMED)), self.show(commit, rs.LEDGER))
        self.assertIn("PATH\tm3/x/src/com/synexia/x/SynexiaFoo.java\tm3/x/src/jdk/internal/m3/x/M3Foo.java",
                      self.show(commit, rs.LEDGER))

    def test_a_long_hash_chain_is_resealed_in_one_pass(self):
        self.put("m3/x/src/com/synexia/x/SynexiaFoo.java", JAVA)
        previous = sha256(JAVA)
        for entry in range(1, 13):  # deeper than the 8 rounds of the first version
            text = "history %02d previous %s\n" % (entry, previous)
            self.put("m3/x/history/history-%02d.txt" % entry, text)
            previous = sha256(text)
        base, renamed = self.renamed()
        result = rs.reseal(self.root, base, renamed)
        self.assertEqual(len(result["files"]), 12)
        previous = sha256(JAVA_RENAMED)
        for entry in range(1, 13):
            text = result["files"]["m3/x/history/history-%02d.txt" % entry].decode()
            self.assertEqual(text, "history %02d previous %s\n" % (entry, previous))
            previous = sha256(text)
        self.assertEqual(result["cycles"], [])

    def test_a_corrupted_record_claiming_a_cycle_terminates_and_is_reported(self):
        x_text, y_text = "x pins %s\n" % ("a" * 64), "y pins %s\n" % ("b" * 64)
        x = subprocess.run(["git", "-C", str(self.root), "hash-object", "-w", "--stdin"], input=x_text.encode(),
                           capture_output=True, check=True).stdout.decode().strip()
        y = subprocess.run(["git", "-C", str(self.root), "hash-object", "-w", "--stdin"], input=y_text.encode(),
                           capture_output=True, check=True).stdout.decode().strip()
        refs = {x: {"a" * 64: y}, y: {"b" * 64: x}}
        sha = {x: sha256(x_text), y: sha256(y_text)}
        nodes, dependents = rs.must_change(refs, {x})
        done = rs.resolve(self.root, refs, nodes, dependents, sha, rs.Pins())
        self.assertEqual(done["cycles"], {x, y})
        self.assertEqual(set(done["new_bytes"]), {x, y})

    def test_an_old_digest_that_still_names_bytes_in_the_tree_is_ambiguous_not_guessed(self):
        kept = "// Synexia-NOTICE applies\nclass SynexiaA {}\n"
        self.put("m3/a/SynexiaA.java", kept)
        self.put("m3/a/copy/SynexiaA.java.md", kept)  # lineage copy: not rewritten, keeps the old bytes
        self.put("m3/pins.txt", sha256(kept) + "\n")
        base, renamed = self.renamed()
        result = rs.reseal(self.root, base, renamed)
        self.assertNotIn("m3/pins.txt", result["files"])
        self.assertIn(sha256(kept), result["pins"].ambiguous)
        self.assertIn("AMBIGUOUS\t" + sha256(kept), rs.ledger(result).decode())
        pins = rs.Pins()
        pins.add_bytes(b"same\n", b"one\n")
        pins.add_bytes(b"same\n", b"two\n")
        self.assertIn(sha256("same\n"), pins.ambiguous)

    def test_an_ambiguity_that_the_reseal_resolves_is_carried_in_a_later_pass(self):
        """A postimage (.txt, renamed) and its lineage copy (.tsv, resealed) hold the same bytes; after the reseal
        carries the moved path in the copy, both hold the renamed bytes, so a pin of the old bytes is no longer
        ambiguous and must follow (M3jdk21: after-028.txt and the manifest.tsv copies)."""
        self.put("m3/x/src/com/synexia/x/SynexiaFoo.java", JAVA)
        listing = "m3/x/src/com/synexia/x/SynexiaFoo.java\n"
        self.put("m3/x/after-028.txt", listing)
        self.put("m3/x/copy/manifest.tsv", listing)
        self.put("m3/x/pins.json", '{"after_sha256": "%s"}\n' % sha256(listing))
        base, renamed = self.renamed()
        first = rs.reseal(self.root, base, renamed)
        self.assertNotIn("m3/x/pins.json", first["files"])  # ambiguous in the renamed tree
        commit = rs.reseal_to_fixed_point(self.root, base, renamed, "refs/heads/resealed", "reseal")
        renamed_listing = "m3/x/src/jdk/internal/m3/x/M3Foo.java\n"
        self.assertEqual(self.show(commit, "m3/x/after-028.txt"), renamed_listing)
        self.assertEqual(self.show(commit, "m3/x/copy/manifest.tsv"), renamed_listing)
        self.assertEqual(self.show(commit, "m3/x/pins.json"), '{"after_sha256": "%s"}\n' % sha256(renamed_listing))
        self.assertEqual(jn.git(self.root, "rev-parse", commit + "^"), jn.git(self.root, "rev-parse", renamed))
        self.assertEqual(rs.reseal(self.root, base, commit)["files"], {})
        self.assertIn(sha256(listing), self.show(commit, rs.LEDGER))

    def test_a_path_token_with_a_prefix_is_carried_and_an_unrelated_one_is_not(self):
        pins = rs.Pins()
        pins.add("PATH", "m3/x/SynexiaFoo.java", "m3/x/M3Foo.java")
        pins.clean()
        self.assertEqual(rs.carried("see repo/m3/x/SynexiaFoo.java and m3/x/SynexiaFoo.java.bak", pins),
                         "see repo/m3/x/M3Foo.java and m3/x/SynexiaFoo.java.bak")

    def test_json_byte_counts_preserve_raw_utf8_crlf_layout_and_unrelated_numbers(self):
        growing = "package com.synexia.x;\r\n// é🙂\r\nclass Payload {}\r\n".encode("utf-8")
        grown = "package jdk.internal.m3.x;\r\n// é🙂\r\nclass Payload {}\r\n".encode("utf-8")
        shrinking, shrunk = JAVA.encode("utf-8"), JAVA_RENAMED.encode("utf-8")
        self.assertGreater(len(grown), len(growing))
        self.assertLess(len(shrunk), len(shrinking))
        self.assertNotEqual(len(grown), len(grown.decode("utf-8")))
        self.assertNotEqual(len(grown), len(grown.decode("utf-8").encode("utf-16-le")) // 2)
        self.assertNotEqual(len(grown), len(grown.replace(b"\r\n", b"\n")))
        self.put_bytes("m3/x/growth.java", growing)
        self.put_bytes("m3/x/shrink.java", shrinking)

        def manifest(first, second):
            upper = identity(first)
            upper["sha256"] = upper["sha256"].upper()
            body = {"rows": [[upper], identity(second)], "bytes": len(growing), "other": len(shrinking),
                    "note": 'é🙂 {"bytes": %d}' % len(growing),
                    "not_an_identity": {"bytes": len(growing), "sha256_suffix": identity(growing)["sha256"]}}
            # Escaped keys are still JSON keys; CRLF, spaces and UTF-8 outside the count must survive exactly.
            text = json.dumps(body, ensure_ascii=False, indent=2).replace('"bytes"', '"byt\\u0065s"', 1)
            return (text.replace("\n", "\r\n") + "\r\n").encode("utf-8")

        before, expected = manifest(growing, shrinking), manifest(grown, shrunk)
        # The existing general hash carrier also updates a hash-bearing unrelated key, but never its bytes value.
        expected = expected.replace(identity(growing)["sha256"].encode(), identity(grown)["sha256"].encode())
        self.put_bytes("m3/x/manifest.json", before)
        base, renamed = self.renamed()
        self.assertEqual(self.show(renamed, "m3/x/growth.java").encode("utf-8"), grown)
        self.assertEqual(self.show(renamed, "m3/x/shrink.java").encode("utf-8"), shrunk)
        result = rs.reseal(self.root, base, renamed)
        self.assertEqual(result["files"], {"m3/x/manifest.json": expected})
        self.assertEqual(len(result["byte_counts"]), 2)
        self.assertEqual(json.loads(expected)["bytes"], len(growing))
        self.assertEqual(json.loads(expected)["not_an_identity"]["bytes"], len(growing))

    def test_current_hashes_with_original_count_seed_a_size_only_reseal(self):
        self.put("m3/x/A.java", JAVA)
        before = identity(JAVA.encode())
        self.put("m3/x/manifest.json", json.dumps(before) + "\n")
        base, renamed = self.renamed()
        current = identity(JAVA_RENAMED.encode())
        hash_only = dict(current, bytes=before["bytes"])
        fixture = rs.commit(self.root, renamed, "refs/heads/hash-only", "hash-only fixture",
                            {"m3/x/manifest.json": (json.dumps(hash_only) + "\n").encode()})
        result = rs.reseal(self.root, base, fixture)
        expected = (json.dumps(current) + "\n").encode()
        self.assertEqual(result["files"], {"m3/x/manifest.json": expected})
        self.assertEqual(result["carried"], {})
        self.assertEqual(len(result["byte_counts"]), 1)
        received = rs.reseal_to_fixed_point(self.root, base, fixture, "refs/heads/resealed", "reseal bytes")
        self.assertEqual(self.show(received, "m3/x/manifest.json").encode(), expected)
        self.assertEqual(jn.git(self.root, "rev-parse", received + "^"), fixture)
        self.assertEqual(rs.reseal(self.root, base, received)["files"], {})
        self.assertIn("BYTES\t", self.show(received, rs.LEDGER))

    def test_dependent_identity_tuples_use_final_metadata_bytes_in_one_pass(self):
        prefix = b"package com.synexia.x;\n"
        original = prefix + b" " * (99 - len(prefix))
        renamed_source = b"package jdk.internal.m3.x;\n" + b" " * (99 - len(prefix))
        self.assertEqual(len(original), 99)
        self.assertEqual(len(renamed_source), 103)  # the manifest's count gains a digit
        self.put_bytes("m3/x/A.java", original)
        paths = ("m3/x/manifest.json", "m3/x/receipt.json", "m3/x/seal.json")
        previous = original
        originals = {}
        for path in paths:
            previous = (json.dumps(identity(previous)) + "\n").encode()
            originals[path] = previous
            self.put_bytes(path, previous)
        base, renamed = self.renamed()
        result = rs.reseal(self.root, base, renamed)
        expected, previous = {}, renamed_source
        for path in paths:
            previous = (json.dumps(identity(previous)) + "\n").encode()
            expected[path] = previous
        self.assertEqual(result["files"], expected)
        self.assertEqual(len(expected[paths[0]]), len(originals[paths[0]]) + 1)
        self.assertGreaterEqual(result["layers"], 3)
        self.assertEqual(result["cycles"], [])
        received = rs.commit(self.root, renamed, "refs/heads/resealed", "reseal tuples", result["files"])
        replay = rs.reseal(self.root, base, received)
        self.assertEqual(replay["files"], {})
        self.assertEqual(replay["byte_counts"], {})

    def test_each_supported_hash_can_bind_a_byte_count(self):
        self.put("m3/x/A.java", JAVA)
        before, after = identity(JAVA.encode()), identity(JAVA_RENAMED.encode())
        rows = [{"bytes": before["bytes"], key: before[key]} for key in ("sha256", "gitBlob")]
        self.put("m3/x/manifest.json", json.dumps(rows) + "\n")
        base, renamed = self.renamed()
        expected = [{"bytes": after["bytes"], key: after[key]} for key in ("sha256", "gitBlob")]
        result = rs.reseal(self.root, base, renamed)
        self.assertEqual(result["files"]["m3/x/manifest.json"], (json.dumps(expected) + "\n").encode())

    def test_wrong_count_is_refused_even_when_hashes_already_form_a_fixed_point(self):
        source = b"// unchanged\n"
        self.put_bytes("m3/x/A.java", source)
        wrong = dict(identity(source), bytes=len(source) + 1)
        self.put("m3/x/manifest.json", json.dumps(wrong) + "\n")
        base = self.commit()
        with self.assertRaisesRegex(ValueError, "unproven JSON byte count"):
            rs.reseal(self.root, base, base)
        with self.assertRaisesRegex(ValueError, "unproven JSON byte count"):
            rs.reseal_to_fixed_point(self.root, base, base, "refs/heads/resealed", "must refuse")
        absent = subprocess.run(["git", "-C", str(self.root), "rev-parse", "--verify", "refs/heads/resealed"],
                                capture_output=True)
        self.assertNotEqual(absent.returncode, 0)
        self.put("m3/x/manifest.json", json.dumps(identity(source)) + "\n")
        correct = self.commit()
        self.assertEqual(rs.reseal(self.root, correct, correct)["files"], {})

    def test_two_hashes_that_name_different_blobs_are_refused(self):
        left, right = b"// A\n", b"// B\n"
        self.put_bytes("m3/x/A.java", left)
        self.put_bytes("m3/x/B.java", right)
        wrong = dict(identity(left), gitBlob=identity(right)["gitBlob"])
        self.put("m3/x/manifest.json", json.dumps(wrong) + "\n")
        base = self.commit()
        with self.assertRaisesRegex(ValueError, "conflicting JSON byte identity"):
            rs.reseal(self.root, base, base)

    def test_noninteger_and_duplicate_identity_fields_are_refused(self):
        source = b"// unchanged\n"
        self.put_bytes("m3/x/A.java", source)
        valid = identity(source)
        for value in (True, -1, float(len(source)), str(len(source)), None, {}, []):
            with self.subTest(value=value):
                self.put("m3/x/manifest.json", json.dumps(dict(valid, bytes=value)) + "\n")
                base = self.commit()
                with self.assertRaisesRegex(ValueError, "unproven JSON byte count"):
                    rs.reseal(self.root, base, base)
        for key in ("bytes", "sha256", "gitBlob"):
            with self.subTest(duplicate=key):
                text = json.dumps(valid)[:-1] + ', "%s": %s}\n' % (key, json.dumps(valid[key]))
                self.put("m3/x/manifest.json", text)
                base = self.commit()
                with self.assertRaisesRegex(ValueError, "duplicate JSON byte identity"):
                    rs.reseal(self.root, base, base)

    def test_ambiguous_identity_counts_are_preserved_and_reported(self):
        kept = "// Synexia-NOTICE applies\nclass SynexiaA {}\n"
        self.put("m3/a/SynexiaA.java", kept)
        self.put("m3/a/copy/SynexiaA.java.md", kept)
        manifest = json.dumps(identity(kept.encode())) + "\n"
        self.put("m3/pins.json", manifest)
        base, renamed = self.renamed()
        result = rs.reseal(self.root, base, renamed)
        self.assertNotIn("m3/pins.json", result["files"])
        self.assertEqual(result["byte_counts"], {})
        self.assertIn(sha256(kept), result["pins"].ambiguous)
        self.assertIn(blob(kept), result["pins"].ambiguous)
        self.assertIn("AMBIGUOUS\t", rs.ledger(result).decode())

    def test_ambiguous_sha_with_another_moving_blob_refuses_before_any_partial_reseal(self):
        kept = "// Synexia-NOTICE applies\nclass SynexiaA {}\n"
        moving = "package com.synexia.x;\nclass Payload {}\n"
        self.put("m3/a/SynexiaA.java", kept)
        self.put("m3/a/copy/SynexiaA.java.md", kept)
        self.put("m3/a/Moving.java", moving)
        valid = identity(kept.encode())
        mixed = dict(valid, gitBlob=identity(moving.encode())["gitBlob"])
        self.put("m3/pins.json", json.dumps(mixed) + "\n")
        base, renamed = self.renamed()
        with self.assertRaisesRegex(ValueError, "conflicting JSON byte identity"):
            rs.reseal(self.root, base, renamed)
        with self.assertRaisesRegex(ValueError, "conflicting JSON byte identity"):
            rs.reseal_to_fixed_point(self.root, base, renamed, "refs/heads/resealed", "must refuse mixture")
        absent = subprocess.run(["git", "-C", str(self.root), "rev-parse", "--verify", "refs/heads/resealed"],
                                capture_output=True)
        self.assertNotEqual(absent.returncode, 0)
        # Same source tree, with the companion hash corrected to the kept payload: preserve and report both pins.
        fixture = rs.commit(self.root, renamed, "refs/heads/consistent", "consistent ambiguous tuple",
                            {"m3/pins.json": (json.dumps(valid) + "\n").encode()})
        result = rs.reseal(self.root, base, fixture)
        self.assertEqual(result["files"], {})
        self.assertEqual(result["byte_counts"], {})
        self.assertIn(valid["sha256"], result["pins"].ambiguous)
        self.assertIn(valid["gitBlob"], result["pins"].ambiguous)

    def test_two_ambiguous_hashes_must_name_the_same_original_payload(self):
        left, right = "class SynexiaA {}\n", "class SynexiaC {}\n"
        self.assertEqual(len(left.encode()), len(right.encode()))
        for name, text in (("SynexiaA", left), ("SynexiaC", right)):
            self.put("m3/a/" + name + ".java", text)
            self.put("m3/a/copy/" + name + ".java.md", text)
        mixed = dict(identity(left.encode()), gitBlob=identity(right.encode())["gitBlob"])
        self.put("m3/pins.json", json.dumps(mixed) + "\n")
        base, renamed = self.renamed()
        with self.assertRaisesRegex(ValueError, "conflicting JSON byte identity"):
            rs.reseal(self.root, base, renamed)

    def test_consistent_ambiguity_is_preserved_without_a_kept_original_blob(self):
        original = b"class Payload {}\n"
        for path in ("m3/a/A.java", "m3/a/B.java"):
            self.put_bytes(path, original)
        valid = identity(original)
        valid["sha256"], valid["gitBlob"] = valid["sha256"].upper(), valid["gitBlob"].upper()
        self.put("m3/pins.json", json.dumps(valid) + "\n")
        base = self.commit()
        self.put("m3/a/A.java", "class Payload { int first; }\n")
        self.put("m3/a/B.java", "class Payload { int second; }\n")
        changed = self.commit()
        self.assertNotIn(identity(original)["gitBlob"], [sha for _path, _mode, sha in jn.tree_entries(self.root, changed)])
        result = rs.reseal(self.root, base, changed)
        self.assertEqual(result["files"], {})
        self.assertEqual(result["byte_counts"], {})
        self.assertIn(valid["sha256"], result["pins"].ambiguous)
        self.assertIn(valid["gitBlob"], result["pins"].ambiguous)

    def test_ambiguity_does_not_hide_unknown_malformed_or_wrong_sized_identity_fields(self):
        kept = "// Synexia-NOTICE applies\nclass SynexiaA {}\n"
        self.put("m3/a/SynexiaA.java", kept)
        self.put("m3/a/copy/SynexiaA.java.md", kept)
        valid = identity(kept.encode())
        text = json.dumps(valid) + "\n"
        self.put("m3/pins.json", text)
        base, renamed = self.renamed()
        escaped = "".join("\\u%04x" % ord(char) for char in valid["gitBlob"])
        cases = (
            ("unknown", json.dumps(dict(valid, gitBlob="f" * 40)), "unresolved JSON byte identity"),
            ("malformed", json.dumps(dict(valid, gitBlob="bad")), "unresolved JSON byte identity"),
            ("escaped", text.replace(valid["gitBlob"], escaped), "unresolved JSON byte identity"),
            ("wrong-count", json.dumps(dict(valid, bytes=valid["bytes"] + 1)), "unproven JSON byte count"),
            ("boolean-count", json.dumps(dict(valid, bytes=True)), "unproven JSON byte count"),
        )
        for name, body, message in cases:
            with self.subTest(name=name):
                fixture = rs.commit(self.root, renamed, "refs/heads/" + name, "ambiguous refusal fixture",
                                    {"m3/pins.json": body.encode()})
                with self.assertRaisesRegex(ValueError, message):
                    rs.reseal(self.root, base, fixture)

    def test_external_identities_are_not_guessed_and_partial_identities_are_refused(self):
        source = b"// unchanged\n"
        self.put_bytes("m3/x/A.java", source)
        external = {"bytes": 123, "sha256": "f" * 64, "gitBlob": "e" * 40}
        self.put("m3/x/manifest.json", json.dumps(external) + "\n")
        base = self.commit()
        self.assertEqual(rs.reseal(self.root, base, base)["files"], {})
        partial = dict(external, sha256=identity(source)["sha256"])
        self.put("m3/x/manifest.json", json.dumps(partial) + "\n")
        partial_tree = self.commit()
        with self.assertRaisesRegex(ValueError, "unresolved JSON byte identity"):
            rs.reseal(self.root, partial_tree, partial_tree)

    def test_an_escaped_hash_is_not_admitted_without_a_carriable_digest_token(self):
        source = b"// unchanged\n"
        self.put_bytes("m3/x/A.java", source)
        value = identity(source)["sha256"]
        escaped = "".join("\\u%04x" % ord(char) for char in value)
        self.put("m3/x/manifest.json", '{"bytes": %d, "sha256": "%s"}\n' % (len(source), escaped))
        base = self.commit()
        with self.assertRaisesRegex(ValueError, "unresolved JSON byte identity"):
            rs.reseal(self.root, base, base)


    def test_refusal_finishes_real_git_readers_without_resource_warnings(self):
        source = b"// unchanged\n"
        self.put_bytes("m3/x/A.java", source)
        self.put("m3/x/manifest.json", json.dumps(dict(identity(source), bytes=len(source) + 1)) + "\n")
        base = self.commit()
        original_reader = jn.blobs
        completed = []

        def observed_reader(*args, **kwargs):
            state = [False]
            completed.append(state)
            yield from original_reader(*args, **kwargs)
            state[0] = True

        with mock.patch.object(jn, "blobs", observed_reader), warnings.catch_warnings(record=True) as caught:
            warnings.simplefilter("always", ResourceWarning)
            with self.assertRaisesRegex(ValueError, "unproven JSON byte count"):
                rs.reseal(self.root, base, base)
            gc.collect()
        self.assertTrue(completed)
        self.assertTrue(all(state[0] for state in completed), "a real Git blob reader was abandoned")
        self.assertFalse([str(warning.message) for warning in caught
                          if issubclass(warning.category, ResourceWarning)])


if __name__ == "__main__":
    unittest.main()
