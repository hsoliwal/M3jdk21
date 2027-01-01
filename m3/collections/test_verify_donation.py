#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
# SPDX-License-Identifier: Apache-2.0
# Modified 2026 by Hitesh Soliwal and contributors: select the current exact additive successor inventory named by source_set_successor_current.
# Modified 2026 by Hitesh Soliwal and contributors: accept the sealed transition-receipt successor shape next to the additive-manifest shape.
# Modified 2026 by Hitesh Soliwal and contributors: check the seals of whichever transition-receipt successor is current; unit-test the shared transition atom.
# Modified 2026 by Hitesh Soliwal and contributors: keep the 2026-11-25 custody record by name; regression-test the 2026-12-05 custody successor and its drift refusals.
# Modified 2026 by Hitesh Soliwal and contributors: regression-test the LinearList index-bounds successor; the conditional-remove test reads its successor by name; the current source audit ends at the new successor.
# Modified 2026 by Hitesh Soliwal and contributors: retain historical epoch assertions and exercise the eight-transition December 6 successor and its source/receipt/predecessor refusals.
# Modified 2026 by Hitesh Soliwal and contributors: exercise the twenty-one-transition December 7 successor and its refusals; earlier epochs keep their sealed postimages while current bytes are checked against the complete chain.
# Modified 2026 by Hitesh Soliwal and contributors: the standalone compile boundary reads imports; a test needing a provider-only class or jdk.test.lib stays with its product test job.
"""Prove current collections manifest custody and reject ambiguous donation JSON."""
import contextlib
import copy
import hashlib
import importlib.util
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("verify_donation", HERE / "verify_donation.py")
VERIFIER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(VERIFIER)


# The successor receipts after int size wrap, in chain order.
ADDITIVE_20261229_RECEIPTS = (
    VERIFIER._INT_SIZE_RECEIVER_20261229_RECEIPT,
    VERIFIER._INT_SIZE_VIEW_COMPLETION_SEAL[0],
    VERIFIER._EXACT_UPDATE_SOURCE_SEAL[0],
    VERIFIER._REFUSED_GROWTH_RECEIVER_20261229_RECEIPT,
)
# Their m3-donation.json records, in the same order, then each later step's record.
LATER_SUCCESSORS = ("int_size_source_successor_20261229",
                    "int_size_view_completion_source_successor_20270101",
                    "exact_update_source_successor_20270101",
                    "refused_growth_source_successor_20261229",
                    "min_cost_flow_source_successor_20261230",
                    "master_fix_custody_source_successor_20270101")


def new_successor_changes():
    """Exact new transition rows; prior receipt files remain immutable."""
    return [tuple(line.split("\t")) for receipt in (*ADDITIVE_20261229_RECEIPTS, VERIFIER._MIN_COST_FLOW_20261230_RECEIPT,
                                                    VERIFIER._MASTER_FIX_CUSTODY_20270101_RECEIPT)
            for line in receipt.read_text(encoding="utf-8").splitlines()]


def before_additive_20261229(path):
    """Unwind only an exact later postimage; unrecognized drift remains visible."""
    actual = VERIFIER.digest(VERIFIER.located(path))
    for recorded, inherited, received in reversed(new_successor_changes()):
        if recorded == path and received == actual and inherited != "ABSENT":
            actual = inherited
    return actual


def before_module_repairs(path):
    """The installed digest of path; for a row the module repair step refined, the digest that
    step started from (its own test checks the installed bytes against its receipt)."""
    actual = before_additive_20261229(path)
    for line in VERIFIER._MODULE_REPAIRS_20261218_RECEIPT.read_text(encoding="utf-8").splitlines():
        recorded, inherited, received = line.split("\t")
        if recorded == path and received == actual and inherited != "ABSENT":
            return inherited
    return actual


def before_int_size_wrap(path):
    """The installed digest of path; for a row the int size wrap step refined, the digest that
    step started from (its own test checks the installed bytes against its receipt)."""
    actual = VERIFIER.digest(VERIFIER.located(path))
    for seal in (VERIFIER._MASTER_FIX_CUSTODY_20270101_SEAL,
                 VERIFIER._MIN_COST_FLOW_20261230_SEAL, VERIFIER._REFUSED_GROWTH_RECEIVER_20261229_SEAL,
                 VERIFIER._EXACT_UPDATE_SOURCE_SEAL, VERIFIER._INT_SIZE_VIEW_COMPLETION_SEAL,
                 VERIFIER._INT_SIZE_RECEIVER_20261229_SEAL, VERIFIER._INT_SIZE_WRAP_20261220_SEAL):
        for line in seal[0].read_text(encoding="utf-8").splitlines():
            recorded, inherited, received = line.split("\t")
            if recorded == path and received == actual and inherited != "ABSENT":
                actual = inherited
                break
    return actual


def before_array_length_wrap(path):
    """The installed digest of path, unwound over the int size wrap step; for a row the array
    length wrap step refined, the digest that step started from."""
    actual = before_int_size_wrap(path)
    receipt = VERIFIER._ARRAY_LENGTH_WRAP_20261220_RECEIPT
    for line in receipt.read_text(encoding="utf-8").splitlines():
        recorded, inherited, received = line.split("\t")
        if recorded == path and received == actual and inherited != "ABSENT":
            return inherited
    return actual


def before_ceiling_count(path):
    """The installed digest of path, unwound over the array length wrap step; for a row the
    ceiling count step refined, the digest that step started from."""
    actual = before_array_length_wrap(path)
    receipt = VERIFIER._CEILING_COUNT_20261220_RECEIPT
    for line in receipt.read_text(encoding="utf-8").splitlines():
        recorded, inherited, received = line.split("\t")
        if recorded == path and received == actual and inherited != "ABSENT":
            return inherited
    return actual


class DonationPacketTest(unittest.TestCase):

    def test_standalone_compile_boundary(self):
        root = VERIFIER.REPO / "test/jdk/jdk/m3/collections"
        for name in ("providers/LinearListSetBounds.java", "providers/nested/Fixture.java",
                     "vavr/collection/BitSetPrefixAllocationTest.java"):
            self.assertTrue(VERIFIER.requires_collection_providers(root / name), name)
        for name in ("ObjectStreamTest.java", "providers2/Fixture.java",
                     "vavr/collection/OtherTest.java", "nested/BitSetPrefixAllocationTest.java"):
            self.assertFalse(VERIFIER.requires_collection_providers(root / name), name)

    def test_standalone_compile_boundary_reads_imports(self):
        # A test outside providers/ that needs a provider-only class or the jtreg test
        # library broke the standalone compile (5 tests, 36 javac errors, 2026-12-19).
        cases = {
            "import jdk.test.lib.process.ProcessTools;\n": True,
            "import jdk.test.lib.Asserts;\n": True,
            "import jdk.m3.collections.hppc.BitMixer;\n": True,
            "import static jdk.m3.collections.hppc.BitMixer.mix;\n": True,
            "import jdk.m3.collections.jctools.queues.*;\n": True,
            "import java.util.List;\nimport jdk.m3.collections.Address28;\n": False,
            "import jdk.m3.collections.*;\n": False,
            "// import jdk.test.lib.Asserts;\n * import jdk.m3.collections.hppc.BitMixer;\n": False,
            "import jdk.test.library.Other;\n": False,
        }
        with tempfile.TemporaryDirectory() as scratch:
            for index, (imports, expected) in enumerate(cases.items()):
                source = Path(scratch) / f"Case{index}.java"
                source.write_text(imports + f"public class Case{index} {{}}\n", encoding="utf-8")
                self.assertEqual(expected, VERIFIER.requires_collection_providers(source), imports)
        tests = VERIFIER.REPO / "test/jdk"
        for name in ("jdk/m3/collections/JctoolsPropertyTest.java",
                     "jdk/m3/collections/HppcSeedPropertyTest.java",
                     "jdk/m3/collections/GuavaCancellationPropertyTest.java",
                     "jdk/internal/m3/collections/OpsCommandLocaleTest.java",
                     "jdk/internal/m3/collections/PagedArrayExitTest.java"):
            self.assertTrue(VERIFIER.requires_collection_providers(tests / name), name)

    def test_provider_sources_have_product_test_owners(self):
        repo = VERIFIER.REPO
        root = repo / "test/jdk/jdk/m3/collections/providers"
        moves = (HERE / "qualification/provider-tests-20261123.tsv").read_text().splitlines()
        relocated = {repo / line.split("\t")[1] for line in moves if line and not line.startswith("#")}
        junit = (repo / "make/m3/collections/test-provider-junit.sh").read_text()
        jtreg = (repo / ".github/workflows/m3-object-stream-native-proof-20261118.yml").read_text()
        sources = set(root.rglob("*.java"))
        self.assertTrue(relocated and relocated <= sources, "Missing relocated provider sources")
        for source in sorted(sources - relocated):
            data = source.read_bytes()
            header = b"blob " + str(len(data)).encode("ascii") + b"\0"
            binding = f"'{source.name}:{hashlib.sha1(header + data).hexdigest()}'"
            owner = jtreg if b"@test" in data else junit
            self.assertTrue(binding in owner, f"Missing provider test binding: {source.name}")

    def test_current_packet_selects_a_sha256_sealed_manifest(self):
        packet = VERIFIER.read_donation_packet()
        self.assertEqual(
            "qualification/installed-source-enum-set-20261014.tsv",
            packet["installed_source_manifest"])
        self.assertEqual(
            "qualification/installed-source-enum-set-20261008.tsv",
            packet["historical_installed_source_manifest_20261008"])
        self.assertNotEqual(
            packet["installed_source_manifest"],
            packet["historical_installed_source_manifest_20261008"])
        manifest = HERE / packet["installed_source_manifest"]
        self.assertEqual(packet["installed_source_manifest_sha256"],
                         VERIFIER.digest(manifest))

    def test_current_successor_is_exact_additive(self):
        packet = VERIFIER.read_donation_packet()
        record = packet[packet["source_set_successor_current"]]
        bitmap = packet[VERIFIER._BITMAP_EXTERNAL_BITS_KEY]
        if "int_size_wrap_source_successor_20261220" in packet:
            _, previous = self.chain_through_bitmap_oracle()
            previous = VERIFIER.include_current_source_custody_successor_20261207(previous)
            previous = VERIFIER.include_native_route_source_successor_20261207(previous)
            previous = VERIFIER.include_filtered_map_projection_successor_20261212(previous)
            previous = VERIFIER.include_fenwick_lowbit_source_successor_20261214(previous)
            previous = VERIFIER.include_state_histogram_stride_source_successor_20261214(previous)
            self.assertEqual(previous + [(VERIFIER._BITMAP_EXTERNAL_BITS_SOURCE,
                                         VERIFIER._BITMAP_EXTERNAL_BITS_SHA256)],
                             VERIFIER.include_bitmap_external_bits_source_successor_20261216(previous, bitmap))
        if "successor_receipt" in record:
            self.assert_transition_receipt_successor(packet["source_set_successor_current"], record)
            return
        self.assertEqual(record["installed_manifest"], packet["installed_source_manifest"])
        old_path = HERE / record["predecessor_manifest"]
        self.assertEqual(record["predecessor_manifest_sha256"], VERIFIER.digest(old_path))
        old = old_path.read_text()
        new = (HERE / packet["installed_source_manifest"]).read_text()
        self.assertTrue(new.startswith(old))
        rows = [line.split("\t") for line in new[len(old):].splitlines()
                if line and not line.startswith("#")]
        self.assertEqual(record["added_sources"], [row[0] for row in rows])
        self.assertEqual(record["installed_rows"], record["predecessor_rows"] + len(rows))
        for path, expected in rows:
            self.assertTrue(path.startswith("m3/collections/src/") and path.endswith(".java"))
            self.assertEqual(64, len(expected))
            self.assertNotIn(path + "\t", old)

    def test_duplicate_selector_is_refused_even_if_values_match(self):
        packet = (HERE / "m3-donation.json").read_text()
        duplicate = packet.replace(
            '"historical_installed_source_manifest_20261008"',
            '"installed_source_manifest"', 1)
        self.assertNotEqual(duplicate, packet)
        with self.assertRaisesRegex(ValueError,
                                    "Duplicate donation metadata key: installed_source_manifest"):
            json.loads(duplicate, object_pairs_hook=VERIFIER.unique_json_object)

    def test_nested_duplicate_is_refused(self):
        with self.assertRaisesRegex(ValueError,
                                    "Duplicate donation metadata key: source"):
            json.loads('{"history": {"source": 1, "source": 2}}',
                       object_pairs_hook=VERIFIER.unique_json_object)

    def test_loader_refuses_drift_without_changing_file(self):
        with tempfile.TemporaryDirectory() as folder:
            source = Path(folder) / "donation.json"
            broken = '{"installed_source_manifest": "new.tsv", "installed_source_manifest": "old.tsv"}'
            source.write_text(broken)
            with self.assertRaisesRegex(ValueError,
                                        "Duplicate donation metadata key"):
                VERIFIER.read_donation_packet(source)
            self.assertEqual(broken, source.read_text())

    def assert_transition_receipt_successor(self, name, record):
        sealed_receipt, receipt_sha256, predecessor_sha256, transitions, result_rows, result_java = (
            VERIFIER.SOURCE_TRANSITION_SEALS[name])
        receipt_root = record.get("successor_receipt_root", "module")
        self.assertIn(receipt_root, ("module", "repository"))
        relative = Path(record["successor_receipt"])
        self.assertFalse(relative.is_absolute())
        self.assertNotIn("..", relative.parts)
        receipt = (VERIFIER.REPO if receipt_root == "repository" else HERE) / relative
        self.assertEqual(sealed_receipt, receipt)
        self.assertEqual(record["successor_receipt_sha256"], VERIFIER.digest(receipt))
        self.assertEqual(record["successor_receipt_sha256"], receipt_sha256)
        self.assertEqual(record["inherited_composed_manifest_sha256"],
                         predecessor_sha256)
        self.assertEqual(record["resulting_rows"], result_rows)
        self.assertEqual(record["exact_java_source_membership"], result_java)
        rows = [line.split(chr(9)) for line in receipt.read_text(encoding="utf-8").splitlines()]
        self.assertEqual(record["successor_rows"], len(rows))
        self.assertEqual(record["successor_rows"], transitions)
        for path, inherited, after in rows:
            self.assertTrue(path.startswith("m3/collections/"))
            self.assertTrue(after == "REMOVED" or len(after) == 64)
            self.assertTrue(inherited == "ABSENT" or len(inherited) == 64)
            self.assertFalse(inherited == "ABSENT" and after == "REMOVED")

    def test_source_transitions_admit_the_exact_receipt_and_refuse_drift(self):
        tab, newline = chr(9), chr(10)
        path = "m3/collections/src/main/java/jdk/m3/collections/A.java"
        added = "m3/collections/src/test/java/jdk/m3/collections/BTest.java"
        old, new, fresh, other = "a" * 64, "b" * 64, "c" * 64, "d" * 64

        def seal(rows):
            return hashlib.sha256("".join(p + tab + e + newline for p, e in rows).encode("utf-8")).hexdigest()

        text = path + tab + old + tab + new + newline + added + tab + "ABSENT" + tab + fresh + newline
        with tempfile.TemporaryDirectory() as directory:
            receipt = Path(directory) / "receipt.tsv"
            receipt.write_bytes(text.encode("utf-8"))
            sealed = VERIFIER.digest(receipt)
            prior = [(path, old)]
            self.assertEqual([(path, new), (added, fresh)], VERIFIER.admit_source_transitions(
                prior, "Unit", receipt, sealed, seal(prior), 2, 2, 2))
            drifted = [(path, other)]
            with self.assertRaisesRegex(SystemExit, "Unit inherited source preimage drift"):
                VERIFIER.admit_source_transitions(drifted, "Unit", receipt, sealed, seal(drifted), 2, 2, 2)
            with self.assertRaisesRegex(SystemExit, "Unit predecessor receipt chain drift"):
                VERIFIER.admit_source_transitions(prior, "Unit", receipt, sealed, seal(drifted), 2, 2, 2)
            receipt.write_bytes(text.replace(new, other).encode("utf-8"))
            with self.assertRaisesRegex(SystemExit, "Unit successor receipt missing, aliased or drifted"):
                VERIFIER.admit_source_transitions(prior, "Unit", receipt, sealed, seal(prior), 2, 2, 2)

    def test_removed_transition_retires_a_recorded_source_and_refuses_drift(self):
        tab, newline = chr(9), chr(10)
        kept = "m3/collections/src/main/java/jdk/m3/collections/A.java"
        gone = "m3/collections/src/main/java/jdk/m3/collections/M3Old.java"
        old, other = "a" * 64, "d" * 64

        def seal(rows):
            return hashlib.sha256("".join(p + tab + e + newline for p, e in rows).encode("utf-8")).hexdigest()

        with tempfile.TemporaryDirectory() as directory:
            receipt = Path(directory) / "receipt.tsv"
            receipt.write_bytes((gone + tab + old + tab + "REMOVED" + newline).encode("utf-8"))
            sealed = VERIFIER.digest(receipt)
            prior = [(kept, old), (gone, old)]
            self.assertEqual([(kept, old)], VERIFIER.admit_source_transitions(
                prior, "Unit", receipt, sealed, seal(prior), 1, 1, 1))
            drifted = [(kept, old), (gone, other)]
            with self.assertRaisesRegex(SystemExit, "Unit inherited source preimage drift"):
                VERIFIER.admit_source_transitions(drifted, "Unit", receipt, sealed, seal(drifted), 1, 1, 1)
            receipt.write_bytes((gone + tab + "ABSENT" + tab + "REMOVED" + newline).encode("utf-8"))
            with self.assertRaisesRegex(SystemExit, "Unit absent source cannot be removed"):
                VERIFIER.admit_source_transitions(prior, "Unit", receipt, VERIFIER.digest(receipt), seal(prior),
                                                  1, 1, 1)


    def test_current_source_custody_preserves_the_complete_predecessor_chain(self):
        packet = VERIFIER.read_donation_packet()
        record = packet["current_source_custody_successor_20261125"]
        self.assertEqual("SOURCE_CUSTODY_MAINTENANCE_ONLY", record["scope"])
        self.assertEqual("INSTALLED_AND_PROVIDER_ACCEPTANCE_NOT_ASSERTED",
                         record["qualification_status"])
        manifest = HERE / packet["installed_source_manifest"]
        rows = [line.split(chr(9)) for line in manifest.read_text().splitlines()
                if line and not line.startswith("#")]
        for step in (VERIFIER.include_filtered_view_successor,
                     VERIFIER.include_stored_representative_successor,
                     VERIFIER.include_path_mask_successor,
                     VERIFIER.include_object_state_offset_successor,
                     VERIFIER.include_tools4j_refinement_successor,
                     VERIFIER.include_superset_source_successor,
                     VERIFIER.include_master_source_successor,
                     VERIFIER.include_module_source_successor,
                     VERIFIER.include_current_context_source_successor,
                     VERIFIER.include_current_receiver_source_successor,
                     VERIFIER.include_current_probe_source_successor,
                     VERIFIER.include_longlane_required_native_source_successor):
            rows = step(rows)
        self.assertEqual(1957, len(rows))
        historical_rows = list(rows)
        result = VERIFIER.include_current_source_custody_successor(rows)
        self.assertEqual(historical_rows, rows)
        self.assertEqual(2207, len(result))
        self.assertEqual(2201, sum(path.endswith(".java") and "/src/" in path
                                   for path, _ in result))
        encoded = "".join(path + chr(9) + digest + chr(10)
                          for path, digest in result).encode("utf-8")
        self.assertEqual(record["resulting_composed_manifest_sha256"],
                         hashlib.sha256(encoded).hexdigest())
        self.assertEqual(record["full_verifier_source_successor"]["historical_sha256"],
                         VERIFIER._HISTORICAL_FULL_VERIFIER_SHA256_20261113)
        self.assertEqual(record["full_verifier_source_successor"]["current_sha256"],
                         VERIFIER._FULL_VERIFIER_SHA256)
        owner = VERIFIER.REPO / record["full_verifier_source_successor"]["path"]
        self.assertEqual(VERIFIER._FULL_VERIFIER_SHA256, VERIFIER.digest(owner))

    def chain_through_20261125(self):
        packet = VERIFIER.read_donation_packet()
        manifest = HERE / packet["installed_source_manifest"]
        rows = [line.split(chr(9)) for line in manifest.read_text().splitlines()
                if line and not line.startswith("#")]
        for step in (VERIFIER.include_filtered_view_successor,
                     VERIFIER.include_stored_representative_successor,
                     VERIFIER.include_path_mask_successor,
                     VERIFIER.include_object_state_offset_successor,
                     VERIFIER.include_tools4j_refinement_successor,
                     VERIFIER.include_superset_source_successor,
                     VERIFIER.include_master_source_successor,
                     VERIFIER.include_module_source_successor,
                     VERIFIER.include_current_context_source_successor,
                     VERIFIER.include_current_receiver_source_successor,
                     VERIFIER.include_current_probe_source_successor,
                     VERIFIER.include_longlane_required_native_source_successor,
                     VERIFIER.include_current_source_custody_successor):
            rows = step(rows)
        return packet, [tuple(row) for row in rows]

    def chain_through_linear_list_index_bounds(self):
        """Replay the unchanged predecessor of the December 6 custody successor."""
        packet, rows = self.chain_through_20261125()
        for step in (VERIFIER.include_current_source_custody_successor_20261205,
                     VERIFIER.include_linear_list_set_bounds_successor,
                     VERIFIER.include_conditional_remove_classfile_successor,
                     VERIFIER.include_linear_list_index_bounds_successor):
            rows = step(rows)
        return packet, rows

    def test_current_source_custody_20261205_extends_the_sealed_chain(self):
        packet, previous = self.chain_through_20261125()
        self.assertEqual("current_source_custody_successor_20261205",
                         packet["linear_list_set_bounds_successor"]["predecessor_successor"])
        record = packet["current_source_custody_successor_20261205"]
        self.assertEqual("SOURCE_CUSTODY_MAINTENANCE_ONLY", record["scope"])
        self.assertEqual("current_source_custody_successor_20261125", record["predecessor_successor"])
        self.assertEqual(packet["current_source_custody_successor_20261125"]
                         ["resulting_composed_manifest_sha256"],
                         record["inherited_composed_manifest_sha256"])
        self.assertEqual(2207, len(previous))
        result = VERIFIER.include_current_source_custody_successor_20261205(list(previous))
        self.assertEqual(2213, len(result))
        self.assertEqual(2207, sum(path.endswith(".java") and "/src/" in path for path, _ in result))
        received = dict(result)
        self.assertEqual(len(previous) - 8, sum(received.get(path) == digest for path, digest in previous))
        encoded = "".join(path + chr(9) + digest + chr(10) for path, digest in result).encode("utf-8")
        self.assertEqual(record["resulting_composed_manifest_sha256"], hashlib.sha256(encoded).hexdigest())
        self.assertEqual([path for path, _ in previous], [path for path, _ in result][:len(previous)])

    def test_linear_list_bounds_adds_only_the_installed_regression(self):
        packet, rows = self.chain_through_20261125()
        previous = VERIFIER.include_current_source_custody_successor_20261205(rows)
        record = packet["linear_list_set_bounds_successor"]
        self.assertEqual("linear_list_set_bounds_successor",
                         packet["conditional_remove_classfile_successor"]["predecessor_successor"])
        key = "m3/collections/src/test/java/jdk/m3/collections/providers/LinearListSetBounds.java"
        received = VERIFIER.include_linear_list_set_bounds_successor(previous)
        self.assertEqual([*previous, (key, VERIFIER.digest(VERIFIER.located(key)))], received)
        composed = "".join(f"{path}\t{value}\n" for path, value in received).encode("utf-8")
        self.assertEqual(record["resulting_composed_manifest_sha256"], hashlib.sha256(composed).hexdigest())
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            VERIFIER.include_linear_list_set_bounds_successor(received)

    def test_conditional_remove_refines_only_its_installed_test(self):
        packet, rows = self.chain_through_20261125()
        rows = VERIFIER.include_current_source_custody_successor_20261205(rows)
        prior = VERIFIER.include_linear_list_set_bounds_successor(rows)
        name = "conditional_remove_classfile_successor"
        self.assertEqual(name, packet["linear_list_index_bounds_successor"]["predecessor_successor"])
        key = "m3/collections/src/test/java/jdk/m3/collections/IntIntHashMapConditionalRemoveDifferentialTest.java"
        expected = before_module_repairs(key)
        self.assertNotEqual(dict(prior)[key], expected)
        received = VERIFIER.include_conditional_remove_classfile_successor(prior)
        self.assertEqual([(path, expected if path == key else digest) for path, digest in prior], received)
        composed = "".join(f"{path}\t{digest}\n" for path, digest in received).encode("utf-8")
        self.assertEqual(packet[name]["resulting_composed_manifest_sha256"], hashlib.sha256(composed).hexdigest())
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            VERIFIER.include_conditional_remove_classfile_successor(received)

    def test_linear_list_index_bounds_adds_only_the_installed_regression(self):
        packet, rows = self.chain_through_20261125()
        rows = VERIFIER.include_current_source_custody_successor_20261205(rows)
        rows = VERIFIER.include_linear_list_set_bounds_successor(rows)
        prior = VERIFIER.include_conditional_remove_classfile_successor(rows)
        name = "linear_list_index_bounds_successor"
        self.assertEqual(name, packet["current_source_custody_successor_20261206"]["predecessor_successor"])
        key = "m3/collections/src/test/java/jdk/m3/collections/providers/LinearListIndexBounds.java"
        self.assertNotIn(key, dict(prior))
        received = VERIFIER.include_linear_list_index_bounds_successor(prior)
        self.assertEqual([*prior, (key, VERIFIER.digest(VERIFIER.located(key)))], received)
        self.assertEqual(packet[name]["exact_java_source_membership"],
                         sum(path.endswith(".java") and "/src/" in path for path, _ in received))
        composed = "".join(f"{path}\t{digest}\n" for path, digest in received).encode("utf-8")
        self.assertEqual(packet[name]["resulting_composed_manifest_sha256"], hashlib.sha256(composed).hexdigest())
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            VERIFIER.include_linear_list_index_bounds_successor(received)
        with tempfile.TemporaryDirectory() as directory:
            tampered = Path(directory) / "receipt.tsv"
            tampered.write_bytes(VERIFIER._LINEAR_LIST_INDEX_BOUNDS_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                VERIFIER.include_linear_list_index_bounds_successor(prior, tampered)

    def test_current_source_custody_20261205_refuses_drift_and_admits_the_received_sources(self):
        _, previous = self.chain_through_20261125()
        historical_received = dict(VERIFIER.include_current_source_custody_successor_20261205(previous))
        _, latest_predecessor = self.chain_through_linear_list_index_bounds()
        custody_received = VERIFIER.include_current_source_custody_successor_20261206(latest_predecessor)
        current_received = dict(VERIFIER.include_current_source_custody_successor_20261207(
            VERIFIER.include_bitmap_snapshot_oracle_successor_20261206(custody_received)))
        receipt = VERIFIER._CUSTODY_20261205_RECEIPT
        entries = [line.split(chr(9)) for line in receipt.read_text(encoding="utf-8").splitlines()]
        recorded = dict(previous)
        later_receipts = (VERIFIER._CONCURRENT_OWNERS_20261217_RECEIPT,
                          VERIFIER._NATIVE_KERNELS_20261217_RECEIPT,
                          VERIFIER._MODULE_REPAIRS_20261218_RECEIPT,
                          VERIFIER._MODULE_REPAIRS_20261219_RECEIPT,
                          VERIFIER._UUID128_OFFSET_BOUNDS_20261219_RECEIPT,
                          VERIFIER._STREAM_PARTITION_COUNT_20261219_RECEIPT,
                          VERIFIER._CEILING_COUNT_20261220_RECEIPT,
                          VERIFIER._ARRAY_LENGTH_WRAP_20261220_RECEIPT,
                          VERIFIER._INT_SIZE_WRAP_20261220_RECEIPT,
                          *ADDITIVE_20261229_RECEIPTS)
        later = [line.split(chr(9)) for receipt in later_receipts
                 for line in receipt.read_text(encoding="utf-8").splitlines()]
        for path, inherited, after in later:
            if path in {entry[0] for entry in entries}:
                self.assertEqual(current_received[path], inherited)
                current_received[path] = after
        drifted = [path for path, inherited, _ in entries if inherited != "ABSENT"]
        self.assertEqual(8, len(drifted))
        self.assertIn("m3/collections/src/main/java/jdk/internal/m3/collections/ExpiringMapView.java", drifted)
        self.assertIn("m3/collections/src/main/java/jdk/m3/collections/ObjectStream.java", drifted)
        for path, inherited, after in entries:
            with self.subTest(path=path):
                source = VERIFIER.located(path)
                # Keep the exact December 5 epoch, including subsequently refined owners.
                self.assertEqual(after, historical_received[path])
                # Current bytes must match the complete, independently sealed successor chain.
                self.assertEqual(current_received[path], VERIFIER.digest(source))
                # ... which the 2026-11-25 chain alone refuses as installed-source drift.
                self.assertEqual(inherited, recorded.get(path, "ABSENT"))
                self.assertNotEqual(recorded.get(path), VERIFIER.digest(source))

        def seal(rows):
            return hashlib.sha256("".join(p + chr(9) + e + chr(10) for p, e in rows).encode("utf-8")).hexdigest()

        stale = "m3/collections/src/main/java/jdk/m3/collections/ObjectStream.java"
        counterfeit = [(path, "f" * 64 if path == stale else expected) for path, expected in previous]
        with self.assertRaisesRegex(SystemExit, "inherited source preimage drift: " + stale):
            VERIFIER.admit_source_transitions(
                counterfeit, "Current source custody 20261205", receipt,
                VERIFIER._CUSTODY_20261205_RECEIPT_SHA256, seal(counterfeit),
                VERIFIER._CUSTODY_20261205_TRANSITIONS, VERIFIER._CUSTODY_20261205_RESULT_ROWS,
                VERIFIER._CUSTODY_20261205_RESULT_JAVA)
        with self.assertRaisesRegex(SystemExit, "Current source custody 20261205 predecessor receipt chain drift"):
            VERIFIER.include_current_source_custody_successor_20261205(counterfeit)
        with tempfile.TemporaryDirectory() as directory:
            tampered = Path(directory) / receipt.name
            text = receipt.read_text(encoding="utf-8")
            tampered.write_text(text.replace(entries[0][2], "e" * 64, 1), encoding="utf-8")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                VERIFIER.include_current_source_custody_successor_20261205(list(previous), tampered)

    def chain_through_20261206(self):
        """Retain the exact eighteen-step predecessor of the bitmap oracle refinement."""
        packet, previous = self.chain_through_linear_list_index_bounds()
        return packet, VERIFIER.include_current_source_custody_successor_20261206(previous)

    def test_bitmap_snapshot_oracle_successor_preserves_every_previous_source_and_receipt(self):
        packet, previous = self.chain_through_20261206()
        name = "bitmap_snapshot_oracle_successor_20261206"
        record = packet[name]
        self.assertEqual(name, packet["current_source_custody_successor_20261207"]["predecessor_successor"])
        self.assertEqual("current_source_custody_successor_20261206", record["predecessor_successor"])
        self.assertEqual("SOURCE_CUSTODY_MAINTENANCE_ONLY", record["scope"])
        self.assertEqual("INSTALLED_AND_PROVIDER_ACCEPTANCE_NOT_ASSERTED", record["qualification_status"])
        self.assert_transition_receipt_successor(name, record)
        historical_receipts = {seal[0]: seal[0].read_bytes()
                               for key, seal in VERIFIER.SOURCE_TRANSITION_SEALS.items() if key != name}
        prior_snapshot = list(previous)
        result = VERIFIER.include_bitmap_snapshot_oracle_successor_20261206(previous)
        self.assertEqual(prior_snapshot, previous)
        self.assertEqual([path for path, _ in previous], [path for path, _ in result])
        self.assertEqual(2220, len(result))
        self.assertEqual(2214, sum(path.endswith(".java") and "/src/" in path for path, _ in result))
        key = "m3/collections/src/test/java/jdk/m3/collections/BitmapOrdinalSelectionSelfTest.java"
        before, after = dict(previous), dict(result)
        self.assertEqual({key}, {path for path in before if before[path] != after[path]})
        self.assertEqual("42adca4ce34ffc7d3af9a03b6caf72c337ef0bf75acf472380f6b050ce4d30c8", before[key])
        self.assertEqual("6b1e1fe26b0b657ec994475d526c7923b7ef3173dfe50a023a8fd03ec770628c", after[key])
        # The December 7 successor admits only this exact postimage before its additive consolidation;
        # the installed bytes must match the complete, independently sealed successor chain.
        current = dict(VERIFIER.include_current_source_custody_successor_20261207(list(result)))
        self.assertEqual(current[key], VERIFIER.digest(VERIFIER.located(key)))
        composed = hashlib.sha256("".join(f"{path}\t{value}\n" for path, value in result).encode()).hexdigest()
        self.assertEqual("72dc2b572c6a176f006baf9638d9729a7c4a15e63df1ba2d67716b74962851e4", composed)
        self.assertEqual(record["resulting_composed_manifest_sha256"], composed)
        for receipt, raw in historical_receipts.items():
            self.assertEqual(raw, receipt.read_bytes(), str(receipt))
        self.assertEqual("c84301f9dccd6aa17025441fda9de3ea5373503a3169adc0854be1f26278c040",
                         VERIFIER.digest(VERIFIER._CUSTODY_20261206_RECEIPT))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            VERIFIER.include_bitmap_snapshot_oracle_successor_20261206(result)

    def test_bitmap_snapshot_oracle_successor_refuses_predecessor_and_receipt_drift(self):
        _, previous = self.chain_through_20261206()
        receipt, receipt_sha, predecessor_sha, transitions, result_rows, result_java = (
            VERIFIER._BITMAP_SNAPSHOT_ORACLE_20261206_SEAL)
        raw = receipt.read_bytes()
        entries = [line.split("\t") for line in raw.decode("utf-8").splitlines()]
        self.assertEqual(1, len(entries))
        path, inherited, after = entries[0]
        self.assertEqual(dict(previous)[path], inherited)
        # Keep this epoch's sealed postimage; current bytes match the complete successor chain.
        current = dict(VERIFIER.include_current_source_custody_successor_20261207(
            VERIFIER.include_bitmap_snapshot_oracle_successor_20261206(previous)))
        self.assertEqual(current[path], VERIFIER.digest(VERIFIER.located(path)))
        self.assertNotEqual(inherited, after)
        counterfeit = [(key, "f" * 64 if key == path else value) for key, value in previous]
        with self.assertRaisesRegex(SystemExit, "Bitmap snapshot oracle 20261206 predecessor receipt chain drift"):
            VERIFIER.include_bitmap_snapshot_oracle_successor_20261206(counterfeit)
        counterfeit_sha = hashlib.sha256("".join(f"{key}\t{value}\n" for key, value in counterfeit).encode()).hexdigest()
        with self.assertRaisesRegex(SystemExit, "inherited source preimage drift: " + path):
            VERIFIER.admit_source_transitions(counterfeit, "Bitmap snapshot oracle 20261206",
                receipt, receipt_sha, counterfeit_sha, transitions, result_rows, result_java)
        with tempfile.TemporaryDirectory() as directory:
            tampered = Path(directory) / receipt.name
            tampered.write_bytes(raw.replace(after.encode(), b"e" * 64, 1))
            tampered_bytes = tampered.read_bytes()
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                VERIFIER.include_bitmap_snapshot_oracle_successor_20261206(previous, tampered)
            self.assertEqual(tampered_bytes, tampered.read_bytes())
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                VERIFIER.include_bitmap_snapshot_oracle_successor_20261206(previous, Path(directory) / "absent.tsv")
        self.assertEqual(raw, receipt.read_bytes())
        self.assertEqual(predecessor_sha, hashlib.sha256(
            "".join(f"{key}\t{value}\n" for key, value in previous).encode()).hexdigest())

    def test_current_source_custody_20261206_preserves_the_predecessor_and_exact_membership(self):
        packet, previous = self.chain_through_linear_list_index_bounds()
        name = "current_source_custody_successor_20261206"
        record = packet[name]
        self.assertEqual(name, packet["bitmap_snapshot_oracle_successor_20261206"]["predecessor_successor"])
        self.assertEqual("SOURCE_CUSTODY_MAINTENANCE_ONLY", record["scope"])
        self.assertEqual("INSTALLED_AND_PROVIDER_ACCEPTANCE_NOT_ASSERTED", record["qualification_status"])
        self.assertEqual("linear_list_index_bounds_successor", record["predecessor_successor"])
        self.assertEqual(packet["linear_list_index_bounds_successor"]["resulting_composed_manifest_sha256"],
                         record["inherited_composed_manifest_sha256"])
        self.assert_transition_receipt_successor(name, record)
        prior_snapshot = list(previous)
        result = VERIFIER.include_current_source_custody_successor_20261206(previous)
        self.assertEqual(prior_snapshot, previous)
        self.assertEqual(2215, len(previous))
        self.assertEqual(2220, len(result))
        self.assertEqual(2214, sum(path.endswith(".java") and "/src/" in path for path, _ in result))
        self.assertEqual([path for path, _ in previous], [path for path, _ in result[:len(previous)]])
        before, after = dict(previous), dict(result)
        main = "m3/collections/src/main/java/jdk/m3/collections/"
        tests = "m3/collections/src/test/java/jdk/m3/collections/"
        refined = {main + leaf for leaf in (
            "IntSparseSet.java", "LongBitmapFilterPlan.java", "PrimitiveDirectIntMap.java")}
        added = {tests + leaf for leaf in (
            "IntSparseSetMaxKeyTest.java", "LongBitmapFilterPlanDefensiveBitsTest.java",
            "M3OriginalOwnersParity.java", "M3OriginalOwnersParityTest.java",
            "PrimitiveDirectIntMapMaxKeyTest.java")}
        self.assertEqual(refined, {path for path in before if before[path] != after[path]})
        self.assertEqual(added, after.keys() - before.keys())
        self.assertFalse(before.keys() - after.keys())
        for path, expected in previous:
            if path not in refined:
                self.assertEqual(expected, after[path], path)
        composed = "".join(f"{path}\t{value}\n" for path, value in result).encode("utf-8")
        self.assertEqual("2bea1323c52579c4bab617873d352dea4a94679219dc00e386228af75ca56b9f",
                         hashlib.sha256(composed).hexdigest())
        self.assertEqual(record["resulting_composed_manifest_sha256"], hashlib.sha256(composed).hexdigest())
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            VERIFIER.include_current_source_custody_successor_20261206(result)

    def test_current_source_custody_20261206_refuses_predecessor_and_receipt_drift(self):
        _, previous = self.chain_through_linear_list_index_bounds()
        receipt, receipt_sha, predecessor_sha, transitions, result_rows, result_java = VERIFIER._CUSTODY_20261206_SEAL
        raw = receipt.read_bytes()
        entries = [line.split("\t") for line in raw.decode("utf-8").splitlines()]
        before = dict(previous)
        for path, inherited, after in entries:
            with self.subTest(path=path):
                self.assertEqual(inherited, before.get(path, "ABSENT"))
                self.assertEqual(after, before_module_repairs(path))
                self.assertNotEqual(before.get(path), after)
        stale = "m3/collections/src/main/java/jdk/m3/collections/IntSparseSet.java"
        counterfeit = [(path, "f" * 64 if path == stale else expected) for path, expected in previous]
        with self.assertRaisesRegex(SystemExit, "Current source custody 20261206 predecessor receipt chain drift"):
            VERIFIER.include_current_source_custody_successor_20261206(counterfeit)
        counterfeit_sha = hashlib.sha256("".join(f"{path}\t{value}\n" for path, value in counterfeit).encode()).hexdigest()
        with self.assertRaisesRegex(SystemExit, "inherited source preimage drift: " + stale):
            VERIFIER.admit_source_transitions(counterfeit, "Current source custody 20261206",
                receipt, receipt_sha, counterfeit_sha, transitions, result_rows, result_java)
        with tempfile.TemporaryDirectory() as directory:
            tampered = Path(directory) / receipt.name
            tampered.write_bytes(raw.replace(entries[0][2].encode(), b"e" * 64, 1))
            tampered_bytes = tampered.read_bytes()
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                VERIFIER.include_current_source_custody_successor_20261206(previous, tampered)
            self.assertEqual(tampered_bytes, tampered.read_bytes())
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                VERIFIER.include_current_source_custody_successor_20261206(previous, Path(directory) / "absent.tsv")
        self.assertEqual(raw, receipt.read_bytes())
        self.assertEqual(predecessor_sha, hashlib.sha256(
            "".join(f"{path}\t{value}\n" for path, value in previous).encode()).hexdigest())

    def chain_through_bitmap_oracle(self):
        """Retain the exact nineteen-step predecessor of the December 7 custody successor."""
        packet, previous = self.chain_through_20261206()
        return packet, VERIFIER.include_bitmap_snapshot_oracle_successor_20261206(previous)

    DECEMBER_7_REFINED = frozenset((
        "m3/collections/src/main/java/jdk/internal/m3/collections/FilteredLists.java",
        "m3/collections/src/main/java/jdk/internal/m3/collections/LongLfuCache.java",
        "m3/collections/src/main/java/jdk/internal/m3/collections/MaskViewportKernel.java",
        "m3/collections/src/main/java/jdk/internal/m3/collections/packed/PackedLongMaskPage.java",
        "m3/collections/src/main/java/jdk/m3/collections/IndexMaskWindow.java",
        "m3/collections/src/main/java/jdk/m3/collections/LongLongIndexedSortedView.java",
        "m3/collections/src/test/java/jdk/internal/m3/collections/FilteredListsOwnerSetContract.java",
        "m3/collections/src/test/java/jdk/internal/m3/collections/MaskViewportCheckedJniContract.java",
        "m3/collections/src/test/java/jdk/internal/m3/collections/NativeFiveLibrarySdkNoVendorTest.java",
        "m3/collections/src/test/java/jdk/m3/collections/BitmapOrdinalSelectionSelfTest.java",
        "m3/collections/src/test/java/jdk/m3/collections/FilteredCursorStateNativeProof.java",
        "m3/collections/src/test/java/jdk/m3/collections/FilteredNavigableFacadeSelfTest.java",
        "m3/collections/src/test/java/jdk/m3/collections/FilteredSortedContractGate20261029.java",
        "m3/collections/src/test/java/jdk/m3/collections/FilteredSortedEdgesContract.java",
        "m3/collections/src/test/java/jdk/m3/collections/LongBitmapFilterPlanTrustedSelectionTest.java",
        "m3/collections/src/test/java/jdk/m3/collections/LongIndexProjectionUnionTest.java",
    ))
    DECEMBER_7_ADDED = frozenset((
        "m3/collections/src/test/java/jdk/m3/collections/IndexMaskWindowTwoMaskTest.java",
        "m3/collections/src/test/java/jdk/m3/collections/LongBitmapFilteredSortedWindowTest.java",
        "m3/collections/src/test/java/jdk/m3/collections/LongLfuCacheClearTest.java",
        "m3/collections/src/test/java/jdk/m3/collections/LongLongIndexedSortedMaskWindow.java",
        "m3/collections/src/test/java/jdk/m3/collections/packed/PackedLongMaskPageDenseWordTest.java",
    ))

    def test_current_source_custody_20261207_preserves_the_predecessor_and_exact_membership(self):
        packet, previous = self.chain_through_bitmap_oracle()
        name = "current_source_custody_successor_20261207"
        record = packet[name]
        self.assertEqual(name, packet["native_route_source_successor_20261207"]["predecessor_successor"])
        self.assertEqual("SOURCE_CUSTODY_MAINTENANCE_ONLY", record["scope"])
        self.assertEqual("INSTALLED_AND_PROVIDER_ACCEPTANCE_NOT_ASSERTED", record["qualification_status"])
        self.assertEqual("bitmap_snapshot_oracle_successor_20261206", record["predecessor_successor"])
        self.assertEqual(packet["bitmap_snapshot_oracle_successor_20261206"]["resulting_composed_manifest_sha256"],
                         record["inherited_composed_manifest_sha256"])
        self.assert_transition_receipt_successor(name, record)
        historical_receipts = {seal[0]: seal[0].read_bytes()
                               for key, seal in VERIFIER.SOURCE_TRANSITION_SEALS.items() if key != name}
        prior_snapshot = list(previous)
        result = VERIFIER.include_current_source_custody_successor_20261207(previous)
        self.assertEqual(prior_snapshot, previous)
        self.assertEqual(2220, len(previous))
        self.assertEqual(2225, len(result))
        self.assertEqual(2219, sum(path.endswith(".java") and "/src/" in path for path, _ in result))
        self.assertEqual([path for path, _ in previous], [path for path, _ in result[:len(previous)]])
        before, after = dict(previous), dict(result)
        self.assertEqual(self.DECEMBER_7_REFINED, {path for path in before if before[path] != after[path]})
        self.assertEqual(self.DECEMBER_7_ADDED, after.keys() - before.keys())
        self.assertFalse(before.keys() - after.keys())
        for path, expected in previous:
            if path not in self.DECEMBER_7_REFINED:
                self.assertEqual(expected, after[path], path)
        for path in self.DECEMBER_7_REFINED | self.DECEMBER_7_ADDED:
            self.assertEqual(after[path], before_module_repairs(path), path)
        bitmap = "m3/collections/src/test/java/jdk/m3/collections/BitmapOrdinalSelectionSelfTest.java"
        self.assertEqual("6b1e1fe26b0b657ec994475d526c7923b7ef3173dfe50a023a8fd03ec770628c", before[bitmap])
        self.assertEqual("da477506c196b997b18752be2d60d6b350e113ca343890410970af5c7b9e1a39", after[bitmap])
        changes = {change["path"]: (change["before_sha256"], change["after_sha256"])
                   for change in record["source_changes"]}
        self.assertEqual(len(changes), len(record["source_changes"]))
        self.assertEqual({path: (before.get(path, "ABSENT"), after[path])
                          for path in self.DECEMBER_7_REFINED | self.DECEMBER_7_ADDED}, changes)
        for change in record["source_changes"]:
            self.assertTrue(change["commits"], change["path"])
            self.assertEqual(change["located"], VERIFIER.located(change["path"]).relative_to(VERIFIER.REPO).as_posix())
        composed = "".join(f"{path}\t{value}\n" for path, value in result).encode("utf-8")
        self.assertEqual("dbfb4d3e20ddb931a7aa9ac32c7235728efc80c36e8cc7ba46453bde7e77316e",
                         hashlib.sha256(composed).hexdigest())
        self.assertEqual(record["resulting_composed_manifest_sha256"], hashlib.sha256(composed).hexdigest())
        for receipt, raw in historical_receipts.items():
            self.assertEqual(raw, receipt.read_bytes(), str(receipt))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            VERIFIER.include_current_source_custody_successor_20261207(result)

    def test_current_source_custody_20261207_refuses_predecessor_and_receipt_drift(self):
        _, previous = self.chain_through_bitmap_oracle()
        receipt, receipt_sha, predecessor_sha, transitions, result_rows, result_java = VERIFIER._CUSTODY_20261207_SEAL
        raw = receipt.read_bytes()
        entries = [line.split("\t") for line in raw.decode("utf-8").splitlines()]
        self.assertEqual(21, len(entries))
        before = dict(previous)
        for path, inherited, after in entries:
            with self.subTest(path=path):
                self.assertEqual(inherited, before.get(path, "ABSENT"))
                self.assertEqual(after, before_module_repairs(path))
                self.assertNotEqual(before.get(path), after)
        stale = "m3/collections/src/main/java/jdk/internal/m3/collections/FilteredLists.java"
        counterfeit = [(path, "f" * 64 if path == stale else expected) for path, expected in previous]
        with self.assertRaisesRegex(SystemExit, "Current source custody 20261207 predecessor receipt chain drift"):
            VERIFIER.include_current_source_custody_successor_20261207(counterfeit)
        counterfeit_sha = hashlib.sha256("".join(f"{path}\t{value}\n" for path, value in counterfeit).encode()).hexdigest()
        with self.assertRaisesRegex(SystemExit, "inherited source preimage drift: " + stale):
            VERIFIER.admit_source_transitions(counterfeit, "Current source custody 20261207",
                receipt, receipt_sha, counterfeit_sha, transitions, result_rows, result_java)
        occupied = "m3/collections/src/test/java/jdk/m3/collections/LongLfuCacheClearTest.java"
        squatted = [*previous, (occupied, "f" * 64)]
        squatted_sha = hashlib.sha256("".join(f"{path}\t{value}\n" for path, value in squatted).encode()).hexdigest()
        with self.assertRaisesRegex(SystemExit, "occupied source admission: " + occupied):
            VERIFIER.admit_source_transitions(squatted, "Current source custody 20261207",
                receipt, receipt_sha, squatted_sha, transitions, result_rows + 1, result_java + 1)
        with tempfile.TemporaryDirectory() as directory:
            tampered = Path(directory) / receipt.name
            tampered.write_bytes(raw.replace(entries[0][2].encode(), b"e" * 64, 1))
            tampered_bytes = tampered.read_bytes()
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                VERIFIER.include_current_source_custody_successor_20261207(previous, tampered)
            self.assertEqual(tampered_bytes, tampered.read_bytes())
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                VERIFIER.include_current_source_custody_successor_20261207(previous, Path(directory) / "absent.tsv")
        self.assertEqual(raw, receipt.read_bytes())
        self.assertEqual(predecessor_sha, hashlib.sha256(
            "".join(f"{path}\t{value}\n" for path, value in previous).encode()).hexdigest())

    def test_source_transitions_refuse_resealed_membership_counterfeits(self):
        path = "m3/collections/src/main/java/jdk/m3/collections/A.java"
        added = "m3/collections/src/test/java/jdk/m3/collections/BTest.java"
        old, new, fresh = "a" * 64, "b" * 64, "c" * 64
        prior = [(path, old)]
        predecessor = hashlib.sha256((path + chr(9) + old + chr(10)).encode()).hexdigest()
        cases = (
            ("duplicate", [(path, old, new), (path, new, fresh)], 2, 1, 1,
             "duplicate or out-of-scope"),
            ("outside-root", [("test/Outside.java", "ABSENT", fresh)], 1, 2, 2,
             "duplicate or out-of-scope"),
            ("occupied", [(path, "ABSENT", fresh)], 1, 2, 2,
             "occupied source admission"),
            ("unchanged", [(path, old, old)], 1, 1, 1,
             "unchanged source is not a transition"),
            ("wrong-row-count", [(path, old, new)], 2, 1, 1,
             "must declare exactly"),
            ("wrong-result-membership", [(added, "ABSENT", fresh)], 1, 3, 2,
             "exact current source membership drift"),
            ("wrong-java-membership", [(added, "ABSENT", fresh)], 1, 2, 1,
             "exact current source membership drift"),
            ("malformed", [(path, old, new, "extra")], 1, 1, 1,
             "malformed source transition"),
        )
        with tempfile.TemporaryDirectory() as directory:
            receipt = Path(directory) / "receipt.tsv"
            for label, entries, count, result_rows, result_java, refusal in cases:
                with self.subTest(label=label):
                    text = "".join(chr(9).join(row) + chr(10) for row in entries)
                    receipt.write_text(text, encoding="utf-8")
                    before = receipt.read_bytes()
                    with self.assertRaisesRegex(SystemExit, refusal):
                        VERIFIER.admit_source_transitions(
                            prior, "Closed membership", receipt, VERIFIER.digest(receipt),
                            predecessor, count, result_rows, result_java)
                    self.assertEqual([(path, old)], prior)
                    self.assertEqual(before, receipt.read_bytes())

class SourceAuditTest(unittest.TestCase):
    """Keep historical consumers stable while checking every current source."""

    @classmethod
    def setUpClass(cls):
        spec = importlib.util.spec_from_file_location(
            "installed_source_drift_audit", HERE / "qualification/installed_source_drift_audit.py")
        cls.audit = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(cls.audit)

    def test_historical_chain_retains_the_mat_proof_identity(self):
        rows = self.audit.exact_rows()
        self.assertEqual(1957, len(rows))
        self.assertEqual(12, len(self.audit.TRANSITIONS))
        text = "".join(path + "\t" + digest + "\n" for path, digest in rows)
        self.assertEqual("10a8b59ab6bf9d48365e89f38c03c244b301ad5e9488d0a8864442b3a2697425",
                         hashlib.sha256(text.encode("utf-8")).hexdigest())

    def test_current_chain_admits_the_complete_source_inventory(self):
        rows = self.audit.current_rows()
        self.assertEqual(2270, len(rows))
        self.assertEqual(2264, sum(path.endswith(".java") and "/src/" in path for path, _ in rows))
        for path, expected in rows:
            self.assertEqual(("FILE", expected), self.audit.guarded_source(path), path)

    def test_previous_epoch_refuses_the_eight_actual_master_source_changes(self):
        audit = self.audit
        previous = audit.exact_rows()
        previous_steps = len(audit.TRANSITIONS)
        for name, step in audit.CURRENT_TRANSITIONS:
            if name == "current_source_custody_successor_20261206":
                break
            previous = getattr(audit.verifier, step)(previous)
            previous_steps += 1
        self.assertEqual(17, previous_steps)
        custody = audit.verifier.include_current_source_custody_successor_20261206(previous)
        oracle = audit.verifier.include_bitmap_snapshot_oracle_successor_20261206(custody)
        current = audit.current_rows()
        self.assertEqual(43, len(audit.TRANSITIONS) + len(audit.CURRENT_TRANSITIONS))
        observed = {}
        for path, _ in current:
            kind, actual = audit.guarded_source(path)
            self.assertEqual("FILE", kind, path)
            observed[path] = actual
        actual_java = {audit.verifier.recorded(path) for path in (HERE / "src").rglob("*.java")}
        for root in audit.verifier.MOVED_JAVA_ROOTS:
            actual_java.update(audit.verifier.recorded(path)
                               for path in (audit.verifier.REPO / root).rglob("*.java"))
        main = "m3/collections/src/main/java/jdk/m3/collections/"
        tests = "m3/collections/src/test/java/jdk/m3/collections/"
        original_master_drifts = {main + leaf for leaf in (
            "IntSparseSet.java", "LongBitmapFilterPlan.java", "PrimitiveDirectIntMap.java")}
        added = {tests + leaf for leaf in (
            "IntSparseSetMaxKeyTest.java", "LongBitmapFilterPlanDefensiveBitsTest.java",
            "M3OriginalOwnersParity.java", "M3OriginalOwnersParityTest.java",
            "PrimitiveDirectIntMapMaxKeyTest.java")}
        bitmap = tests + "BitmapOrdinalSelectionSelfTest.java"
        # Each earlier epoch must still reject all and only its subsequent refinements.
        later_refined = DonationPacketTest.DECEMBER_7_REFINED | {
            main + "FilteredMaps.java", tests + "DeepFilterCompositionProof.java",
            "m3/collections/src/main/java/jdk/m3/collections/range/LongFenwickTree.java",
            "m3/collections/src/main/java/jdk/internal/m3/collections/sketch/StateMaskHistogram.java",
            self.CATALOG_SELF_TEST, self.ELIAS_FANO_LIST} | {
            path for path, inherited, _ in self.concurrent_owner_changes() + self.native_kernel_changes()
            + self.module_repair_changes()
            + self.module_repair_20261219_changes()
            + self.uuid128_offset_bounds_changes()
            + self.stream_partition_count_changes()
            + self.ceiling_count_changes()
            + self.array_length_wrap_changes()
            + self.int_size_wrap_changes() + new_successor_changes() if inherited != "ABSENT"}
        later_added = DonationPacketTest.DECEMBER_7_ADDED | {
            tests + "LongLongIndexedSortedNativeRouteTest.java",
            tests + "LongBitmapExternalBitsReceiverTest.java",
            tests + "providers/EclipseFactoryLookupTest.java", self.ELIAS_FANO_TEST, self.REFERENCE_RING,
            *self.NATIVE_KERNEL_TESTS, *self.MODULE_REPAIR_TESTS,
            *self.MODULE_REPAIR_20261219_TESTS, *self.STREAM_PARTITION_COUNT_TESTS,
            *self.CEILING_COUNT_TESTS, *self.INT_SIZE_WRAP_TESTS}
        later_added |= {path for path, inherited, _ in new_successor_changes() if inherited == "ABSENT"}
        # The module repair step also refines tests that the December 6 step or a later one
        # added; every epoch drifts only on the rows it holds.
        packet = audit.verifier.read_donation_packet()
        later_refined = set(later_refined)
        later_added = set(later_added)
        for name in LATER_SUCCESSORS:
            for change in packet[name]["source_changes"]:
                where = later_added if change["before_sha256"] == "ABSENT" else later_refined
                where.add(change["path"])
        repaired_added = later_refined & (added | later_added)
        later_refined -= repaired_added
        held = later_refined | (repaired_added & added)
        self.assertIn(bitmap, later_refined)
        self.assertFalse(original_master_drifts & later_refined)
        refused = audit.audit(previous, observed, actual_java)
        actual_drifts = {row["path"] for row in refused["source_digest_drift"]}
        self.assertEqual(original_master_drifts, actual_drifts - later_refined)
        self.assertEqual(original_master_drifts | later_refined, actual_drifts)
        self.assertEqual(3 + len(later_refined), len(refused["source_digest_drift"]))
        self.assertEqual(added | later_added, set(refused["java_unlisted_in_receipts"]))
        self.assertFalse(refused["missing_paths"])
        self.assertFalse(refused["java_declared_not_in_source_roots"])
        # The eighteen-step epoch remains historical: beyond the later successor, nothing drifts.
        self.assertEqual("2bea1323c52579c4bab617873d352dea4a94679219dc00e386228af75ca56b9f",
                         hashlib.sha256("".join(f"{path}\t{value}\n" for path, value in custody).encode()).hexdigest())
        custody_refused = audit.audit(custody, observed, actual_java)
        self.assertEqual(held, {row["path"] for row in custody_refused["source_digest_drift"]})
        self.assertIn({
            "path": bitmap,
            "expected": "42adca4ce34ffc7d3af9a03b6caf72c337ef0bf75acf472380f6b050ce4d30c8",
            "actual": "da477506c196b997b18752be2d60d6b350e113ca343890410970af5c7b9e1a39"
        }, custody_refused["source_digest_drift"])
        self.assertEqual(later_added, set(custody_refused["java_unlisted_in_receipts"]))
        for key in ("missing_paths", "java_declared_not_in_source_roots"):
            self.assertFalse(custody_refused[key], key)
        # The nineteen-step oracle epoch keeps its sealed test postimage and refuses only the later changes.
        self.assertEqual("72dc2b572c6a176f006baf9638d9729a7c4a15e63df1ba2d67716b74962851e4",
                         hashlib.sha256("".join(f"{path}\t{value}\n" for path, value in oracle).encode()).hexdigest())
        self.assertEqual("42adca4ce34ffc7d3af9a03b6caf72c337ef0bf75acf472380f6b050ce4d30c8", dict(custody)[bitmap])
        self.assertEqual("6b1e1fe26b0b657ec994475d526c7923b7ef3173dfe50a023a8fd03ec770628c", dict(oracle)[bitmap])
        oracle_refused = audit.audit(oracle, observed, actual_java)
        self.assertEqual(sorted((path, dict(oracle)[path], observed[path]) for path in held),
                         [(row["path"], row["expected"], row["actual"])
                          for row in oracle_refused["source_digest_drift"]])
        self.assertEqual(later_added, set(oracle_refused["java_unlisted_in_receipts"]))
        for key in ("missing_paths", "java_declared_not_in_source_roots"):
            self.assertFalse(oracle_refused[key], key)
        accepted = audit.audit(current, observed, actual_java)
        for key in ("source_digest_drift", "java_unlisted_in_receipts", "missing_paths",
                    "java_declared_not_in_source_roots"):
            self.assertFalse(accepted[key], key)
        # Change only an isolated copy; the real source tree and its receipt stay immutable.
        keys = (main + "IntSparseSet.java", tests + "IntSparseSetMaxKeyTest.java", bitmap,
                "m3/collections/src/main/java/jdk/internal/m3/collections/FilteredLists.java",
                tests + "LongLfuCacheClearTest.java", tests + "LongBitmapExternalBitsReceiverTest.java")
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "source.java"
            for key in keys:
                with self.subTest(key=key):
                    raw = audit.verifier.located(key).read_bytes()
                    altered.write_bytes(raw + b"\n")
                    changed = dict(observed)
                    changed[key] = audit.verifier.digest(altered)
                    drift = audit.audit(current, changed, actual_java)
                    self.assertEqual([{"path": key, "expected": observed[key], "actual": changed[key]}],
                                     drift["source_digest_drift"])
                    self.assertEqual(raw, audit.verifier.located(key).read_bytes())

    def native_route_rows(self):
        audit = self.audit
        rows = audit.exact_rows()
        for name, step in audit.CURRENT_TRANSITIONS:
            rows = getattr(audit.verifier, step)(rows)
            if name == "native_route_source_successor_20261207":
                return rows
        self.fail("missing native route predecessor")

    def test_filtered_projection_preserves_membership_and_rejects_receipt_drift(self):
        audit = self.audit
        previous = self.native_route_rows()
        apply = audit.verifier.include_filtered_map_projection_successor_20261212
        current = apply(previous)
        manifest = "".join(f"{path}\t{value}\n" for path, value in current)
        self.assertEqual("77a9a4a9b9507f128710212af351cea62be3355ee437f699164e5a74f81b36a0",
                         hashlib.sha256(manifest.encode("utf-8")).hexdigest())
        self.assertEqual([k for k, _ in previous], [k for k, _ in current])
        expected = {
            "m3/collections/src/main/java/jdk/m3/collections/FilteredMaps.java": (
                "a4b69742a8ae7e808beff9dd57e7cf5f5dc350bbf81c95ebae1f3bdf4158a029",
                "cb28d1efd1a0d0ed478b1704c5e5d45e584a44ba85fb26a72176a09c800d6e14"),
            "m3/collections/src/test/java/jdk/m3/collections/DeepFilterCompositionProof.java": (
                "ce492fa4029b163f076829f660808e315a182e2aa79562dd0bd5e00c26bf6f96",
                "2ef6247c90f243ac8b849b11a3259a8a8e133422195ebbbc3582f6c81b9584de"),
        }
        actual = {k: (a, b) for (k, a), (_, b) in zip(previous, current) if a != b}
        self.assertEqual(expected, actual)
        for key, (_, digest) in expected.items():
            self.assertEqual(("FILE", digest), audit.guarded_source(key))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "receipt.tsv"
            receipt = audit.verifier._PROJECTION_RECEIPT
            altered.write_bytes(receipt.read_bytes().replace(b"FilteredMaps", b"FilteredSets"))
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)

    def test_fenwick_successor_preserves_membership_and_refuses_drift(self):
        audit = self.audit
        previous = audit.verifier.include_filtered_map_projection_successor_20261212(self.native_route_rows())
        current = self.rows_before_catalog_owners()
        apply = audit.verifier.include_fenwick_lowbit_source_successor_20261214
        final = current[:-2]
        current = apply(previous)
        self.assertEqual(final, audit.verifier.include_state_histogram_stride_source_successor_20261214(current))
        self.assertEqual([path for path, _ in previous], [path for path, _ in current])
        path = "m3/collections/src/main/java/jdk/m3/collections/range/LongFenwickTree.java"
        old = "8675751a420dd5d7f10e10aa957655915d681cf0e42d21e0695d9b6c5e9787aa"
        new = "fac7dfd026a969e45b44da3869edbd204cebc29a77409c26619a946961afd6d9"
        changes = {item: (a, b) for (item, a), (_, b) in zip(previous, current) if a != b}
        self.assertEqual({path: (old, new)}, changes)
        later = audit.verifier.read_donation_packet()["exact_update_source_successor_20270101"]["source_changes"]
        (final,) = [change for change in later if change["path"] == path]
        self.assertEqual(new, final["before_sha256"])
        self.assertEqual(final["after_sha256"], dict(audit.current_rows())[path])
        self.assertEqual(("FILE", final["after_sha256"]), audit.guarded_source(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(audit.verifier._FENWICK_20261214_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)

    def test_exact_update_successor_matches_terminal_product_sources(self):
        audit = self.audit
        packet = audit.verifier.read_donation_packet()
        old = packet["int_size_source_successor_20261229"]
        branch = packet["exact_update_source_successor_20270101"]
        terminal = dict(audit.current_rows(through="exact_update_source_successor_20270101"))
        # A later step that refines one of these files starts from exactly this step's digest.
        later = {}
        for name in LATER_SUCCESSORS[LATER_SUCCESSORS.index("exact_update_source_successor_20270101") + 1:]:
            for change in packet[name]["source_changes"]:
                later.setdefault(change["path"], change["before_sha256"])
        self.assertEqual(28, old["successor_rows"])
        self.assertEqual(3, packet["int_size_view_completion_source_successor_20270101"]["successor_rows"])
        self.assertEqual(6, branch["successor_rows"])
        (historical,) = [entry for entry in old["source_changes"]
                         if entry["path"].endswith("/LongSqrtDecomposition.java")]
        (updated,) = [entry for entry in branch["source_changes"] if entry["path"] == historical["path"]]
        self.assertEqual(historical["after_sha256"], updated["before_sha256"])
        for change in branch["source_changes"]:
            path, final = change["path"], change["after_sha256"]
            self.assertEqual(final, terminal[path])
            if path in later:
                self.assertEqual(final, later[path], path)
            else:
                self.assertEqual(("FILE", final), audit.guarded_source(path))
        for name in LATER_SUCCESSORS:
            with self.subTest(name=name):
                damaged = copy.deepcopy(packet)
                damaged[name]["resulting_composed_manifest_sha256"] = "0" * 64
                with mock.patch.object(audit.verifier, "read_donation_packet", return_value=damaged):
                    with self.assertRaisesRegex(ValueError, "current source result metadata drift"):
                        audit.current_rows()

    def test_histogram_successor_preserves_membership_and_refuses_drift(self):
        audit = self.audit
        previous = audit.verifier.include_fenwick_lowbit_source_successor_20261214(
            audit.verifier.include_filtered_map_projection_successor_20261212(self.native_route_rows()))
        current = self.rows_before_catalog_owners()[:-2]
        apply = audit.verifier.include_state_histogram_stride_source_successor_20261214
        self.assertEqual(current, apply(previous))
        self.assertEqual([path for path, _ in previous], [path for path, _ in current])
        path = "m3/collections/src/main/java/jdk/internal/m3/collections/sketch/StateMaskHistogram.java"
        old = "039ab590fc9b099df0609a08ebd6b41553bcc0c94ff492cf82acc297ac424f53"
        new = "ae3ecf4c88d9b01324289d605c07e97396f645df067dd4349014ef15de9911a7"
        changes = {item: (a, b) for (item, a), (_, b) in zip(previous, current) if a != b}
        self.assertEqual({path: (old, new)}, changes)
        self.assertEqual(("FILE", new), audit.guarded_source(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(audit.verifier._HISTOGRAM_20261214_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)


    def test_bitmap_external_bits_exact_addition_and_refusal(self):
        audit = self.audit
        verifier = audit.verifier
        previous = self.native_route_rows()
        for step in ("filtered_map_projection_successor_20261212",
                     "fenwick_lowbit_source_successor_20261214",
                     "state_histogram_stride_source_successor_20261214"):
            previous = getattr(verifier, "include_" + step)(previous)
        prior = list(previous)
        current = self.rows_before_catalog_owners()[:-1]
        key = "m3/collections/src/test/java/jdk/m3/collections/LongBitmapExternalBitsReceiverTest.java"
        digest = "b5033c4eaf5e0424c03247c75998df3d13cbec54ee2249c6f79a387406eaf621"
        apply = verifier.include_bitmap_external_bits_source_successor_20261216
        packet = verifier.read_donation_packet()
        record = packet[verifier._BITMAP_EXTERNAL_BITS_KEY]
        self.assertEqual(prior + [(key, digest)], current)
        self.assertEqual(current, apply(previous, record))
        self.assertEqual(prior, previous)
        self.assertEqual(("FILE", digest), audit.guarded_source(key))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current, record)
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(prior[:-1] + [(prior[-1][0], "0" * 64)], record)
        for field, value in (("path", key + ".unknown"), ("before_sha256", digest),
                             ("after_sha256", "0" * 64), ("located", "unknown.java"),
                             ("blob", "0" * 40), ("receiver_preimage_commit", "0" * 40),
                             ("receiver_preimage_blob", "0" * 40),
                             ("receiver_preimage_sha256", "0" * 64)):
            with self.subTest(field=field):
                changed = copy.deepcopy(record)
                changed["source_changes"][0][field] = value
                with self.assertRaisesRegex(SystemExit, "source reference drift"):
                    apply(previous, changed)
        for field, value in (("inherited_rows", 2225), ("resulting_rows", 2226),
                             ("successor_rows", True), ("added_rows", 1.0),
                             ("exact_java_source_membership", 2220),
                             ("predecessor_successor", "native_route_source_successor_20261207"),
                             ("inherited_composed_manifest_sha256", "0" * 64),
                             ("resulting_composed_manifest_sha256", "0" * 64)):
            with self.subTest(field=field):
                changed = copy.deepcopy(packet)
                changed[verifier._BITMAP_EXTERNAL_BITS_KEY][field] = value
                with mock.patch.object(verifier, "read_donation_packet", return_value=changed):
                    with self.assertRaises((ValueError, SystemExit)):
                        audit.current_rows()
        declared = {path for path, _ in current if path.endswith(".java") and "/src/" in path}
        observed = dict(current)
        self.assertEqual([key], audit.audit(previous, observed, declared)["java_unlisted_in_receipts"])
        self.assertFalse(audit.audit(current, observed, declared)["java_unlisted_in_receipts"])

    def test_factory_lookup_successor_adds_one_test_and_refuses_drift(self):
        audit = self.audit
        current = self.rows_before_catalog_owners()
        previous = current[:-1]
        path = "m3/collections/src/test/java/jdk/m3/collections/providers/EclipseFactoryLookupTest.java"
        digest = "437cbce190e935f183ab716a4096359576e00d84f52828e6de2edcd37ac7afb4"
        apply = audit.verifier.include_factory_lookup_source_successor_20261216
        self.assertEqual(2227, len(previous))
        self.assertEqual((path, digest), current[-1])
        self.assertEqual(current, apply(previous))
        self.assertEqual(("FILE", digest), audit.guarded_source(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(audit.verifier._FACTORY_LOOKUP_20261216_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)

    INT_SIZE_WRAP_TESTS = [
        "m3/collections/src/test/java/jdk/internal/m3/collections/PassMetricsSumTest.java",
        "m3/collections/src/test/java/jdk/m3/collections/PackedBooleanCapacityTest.java"]

    def int_size_wrap_changes(self):
        """The rows of the int size wrap receipt: path, inherited digest, received digest."""
        text = self.audit.verifier._INT_SIZE_WRAP_20261220_RECEIPT.read_text(encoding="utf-8")
        return [tuple(line.split("\t")) for line in text.splitlines()]

    def rows_at_int_size_wrap(self):
        """Keep the historical test readback distinct from the live receipt chain."""
        verifier = self.audit.verifier
        rows = dict(self.audit.current_rows())
        for seal in (verifier._MASTER_FIX_CUSTODY_20270101_SEAL,
                     verifier._MIN_COST_FLOW_20261230_SEAL, verifier._REFUSED_GROWTH_RECEIVER_20261229_SEAL,
                     verifier._EXACT_UPDATE_SOURCE_SEAL, verifier._INT_SIZE_VIEW_COMPLETION_SEAL,
                     verifier._INT_SIZE_RECEIVER_20261229_SEAL):
            for line in seal[0].read_text(encoding="utf-8").splitlines():
                path, inherited, received = line.split("	")
                self.assertEqual(received, rows[path], path)
                if inherited == "ABSENT":
                    del rows[path]
                else:
                    rows[path] = inherited
        return list(rows.items())

    def rows_before_int_size_wrap(self):
        """The current rows before four classes stopped their int sizes and lengths wrapping."""
        inherited = {path: before for path, before, _ in self.int_size_wrap_changes()}
        rows = self.rows_at_int_size_wrap()
        count = len(self.INT_SIZE_WRAP_TESTS)
        self.assertEqual(self.INT_SIZE_WRAP_TESTS, [path for path, _ in rows[-count:]])
        return [(path, inherited.get(path, digest)) for path, digest in rows[:-count]]

    def test_int_size_wrap_successor_admits_its_rows_and_refuses_drift(self):
        audit = self.audit
        current = self.rows_at_int_size_wrap()
        previous = self.rows_before_int_size_wrap()
        received = {path: digest for path, _, digest in self.int_size_wrap_changes()}
        apply = audit.verifier.include_int_size_wrap_source_successor_20261220
        self.assertEqual(2248, len(previous))
        self.assertEqual(6, len(received))
        self.assertEqual(received, dict(row for row in current if row not in previous))
        self.assertEqual(current, apply(previous))
        for path, digest in received.items():
            self.assertEqual(("FILE", digest), audit.guarded_source(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        receipt = audit.verifier._INT_SIZE_WRAP_20261220_RECEIPT
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(receipt.read_bytes() + b"\n")
            refusal = "successor receipt missing, aliased or drifted"
            with self.assertRaisesRegex(SystemExit, refusal):
                apply(previous, altered)

    def test_two_additive_20261229_successors_admit_only_the_exact_current_rows(self):
        audit = self.audit
        rows = audit.current_rows(through="int_size_wrap_source_successor_20261220")
        self.assertEqual(2250, len(rows))
        # Refused growth was rebased after exact update on 2027-01-01 (it was sealed over int size).
        expected_counts = (2257, 2257, 2260, 2262)
        expected_hashes = (
            "6fae321cd071c7e4e2dc4a5e1ab2db53cc0c9106f830d9f67942b0c323e0ad60",
            "463df4998d2d7e960f7096306e0d6bb7f1f276762282f5e71b76c6b878b2aeef",
            "a7ed46d77ff9b29dc98d4b4e814b7212a68836f81ec2938e4c5fd1f189a61f2f",
            "24a7dd53143613e3f2a07a2fda4e07ed8b673a4d7dac7b60859affc0d4b0d545",
        )
        steps = (
            audit.verifier.include_int_size_source_successor_20261229,
            audit.verifier.include_int_size_view_completion_source_successor_20270101,
            audit.verifier.include_exact_update_source_successor_20270101,
            audit.verifier.include_refused_growth_source_successor_20261229,
        )
        touched = set()
        for step, receipt, count, expected_hash in zip(steps, ADDITIVE_20261229_RECEIPTS, expected_counts, expected_hashes):
            before = rows
            rows = step(before)
            self.assertEqual(count, len(rows))
            self.assertEqual(expected_hash, hashlib.sha256("".join(p + "\t" + h + "\n" for p, h in rows).encode()).hexdigest())
            for path, inherited, after in (line.split("\t") for line in receipt.read_text(encoding="utf-8").splitlines()):
                self.assertEqual(dict(before).get(path, "ABSENT"), inherited)
                self.assertEqual(dict(rows)[path], after)
                touched.add(path)
            with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
                step(rows)
            with tempfile.TemporaryDirectory() as directory:
                drifted = Path(directory) / "tampered.tsv"
                drifted.write_bytes(receipt.read_bytes() + b"\n")
                with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                    step(before, drifted)
        self.assertEqual(rows, audit.current_rows(through="refused_growth_source_successor_20261229"))
        # A file two steps refined is on disk at the later step's digest only. A file that a later
        # step refines again starts that step at exactly this digest (that step's test reads the disk).
        final = dict(rows)
        packet = audit.verifier.read_donation_packet()
        later = {}
        for name in LATER_SUCCESSORS[LATER_SUCCESSORS.index("refused_growth_source_successor_20261229") + 1:]:
            for change in packet[name]["source_changes"]:
                later.setdefault(change["path"], change["before_sha256"])
        for path in sorted(touched):
            if path in later:
                self.assertEqual(final[path], later[path], path)
            else:
                self.assertEqual(("FILE", final[path]), audit.guarded_source(path), path)

    def test_min_cost_flow_successor_admits_only_its_exact_transition(self):
        audit = self.audit
        prior = audit.current_rows(through="refused_growth_source_successor_20261229")
        current = audit.current_rows(through="min_cost_flow_source_successor_20261230")
        self.assertEqual(2262, len(prior))
        self.assertEqual(2263, len(current))
        # The Flow receiver postimage reached master with refused growth (rebased 2027-01-01),
        # so this step only adds the convergence test.
        flow = "m3/collections/src/main/java/jdk/m3/collections/graph/LongMinCostFlow.java"
        self.assertEqual("9747105aa68030f384ebd36df53aac6d039ca31e8f2dbc5a4d9310104e05ff30", dict(prior)[flow])
        self.assertEqual(("FILE", dict(current)[flow]), audit.guarded_source(flow))
        receipt = audit.verifier._MIN_COST_FLOW_20261230_RECEIPT
        changes = [tuple(line.split("\t")) for line in receipt.read_text(encoding="utf-8").splitlines()]
        self.assertEqual(1, len(changes))
        self.assertEqual({"m3/collections/src/test/java/jdk/m3/collections/LongMinCostFlowConvergenceTest.java"},
                         {path for path, _, _ in changes})
        for path, inherited, after in changes:
            self.assertEqual(dict(prior).get(path, "ABSENT"), inherited)
            self.assertEqual((path, after), (path, dict(current)[path]))
            self.assertEqual(("FILE", after), audit.guarded_source(path))
        self.assertEqual("9516e1e2a6b9fbfbf81ef4d1b89839c0f7ddc84390e45bf1cfb625d491d7164e",
                         hashlib.sha256("".join(p+"\t"+h+"\n" for p,h in current).encode()).hexdigest())
        apply = audit.verifier.include_min_cost_flow_source_successor_20261230
        self.assertEqual(current, apply(prior))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(receipt.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(prior, altered)

    def test_master_fix_custody_successor_admits_its_exact_transitions(self):
        audit = self.audit
        prior = audit.current_rows(through="min_cost_flow_source_successor_20261230")
        current = audit.current_rows()
        self.assertEqual(2263, len(prior))
        self.assertEqual(2270, len(current))
        self.assertEqual(2264, sum(path.endswith(".java") and "/src/" in path for path, _ in current))
        # Fixes merged on master without a receipt step (#3717 and five earlier ones): the six
        # refined owners and the seven tests they added, at their exact master bytes.
        main = "m3/collections/src/main/java/jdk/"
        test = "m3/collections/src/test/java/jdk/m3/collections/"
        receipt = audit.verifier._MASTER_FIX_CUSTODY_20270101_RECEIPT
        changes = [tuple(line.split("\t")) for line in receipt.read_text(encoding="utf-8").splitlines()]
        self.assertEqual(13, len(changes))
        self.assertEqual({main + "m3/collections/PrimitiveMpmcRingBuffer.java",
                          main + "m3/collections/PrimitiveSpmcRingBuffer.java",
                          main + "m3/collections/range/LongDifferenceArray.java",
                          main + "m3/collections/range/LongSegmentTree.java",
                          main + "internal/m3/collections/LongLfuCache.java",
                          test + "ProgressiveSignalEvidenceContract.java"},
                         {path for path, inherited, _ in changes if inherited != "ABSENT"})
        self.assertEqual({test + "LongDifferenceArrayBoundaryTest.java", test + "LongLfuCacheRefusalTest.java",
                          test + "PrimitiveMpmcDrainTypeTest.java", test + "PrimitiveSpmcDrainTypeSelfTest.java",
                          test + "PrimitiveSpmcDrainTypeTest.java", test + "range/LongSegmentTreeFailureAtomicTest.java",
                          test + "range/LongSegmentTreeOrderTest.java"},
                         {path for path, inherited, _ in changes if inherited == "ABSENT"})
        # #3717 refined the LongLfuCache postimage that refused growth admitted.
        self.assertEqual("63e594feddcdc666dc0aaa469218939124612ca7adc83b1bdf765acabed37b72",
                         dict(prior)[main + "internal/m3/collections/LongLfuCache.java"])
        for path, inherited, after in changes:
            self.assertEqual(dict(prior).get(path, "ABSENT"), inherited, path)
            self.assertEqual(after, dict(current)[path], path)
            self.assertEqual(("FILE", after), audit.guarded_source(path), path)
        self.assertEqual("d45ceda2ccd4d2675c1b4281580be4c81c69ecc4e69ce74a463c08867f06b27c",
                         hashlib.sha256("".join(p+"\t"+h+"\n" for p,h in current).encode()).hexdigest())
        packet = audit.verifier.read_donation_packet()
        record = packet["master_fix_custody_source_successor_20270101"]
        self.assertEqual("master_fix_custody_source_successor_20270101", packet["source_set_successor_current"])
        self.assertEqual("SOURCE_CUSTODY_MAINTENANCE_ONLY", record["scope"])
        self.assertEqual((13, 6, 7, 0), (record["successor_rows"], record["refined_rows"],
                                         record["added_rows"], record["removed_rows"]))
        # The record names each receipt row in order, where it is installed and the master commits
        # that made its bytes, so a wrong digest, location or commit in the packet fails here.
        self.assertEqual(changes, [(change["path"], change["before_sha256"], change["after_sha256"])
                                   for change in record["source_changes"]])
        for change in record["source_changes"]:
            self.assertEqual(change["located"],
                             audit.verifier.located(change["path"]).relative_to(audit.verifier.REPO).as_posix(),
                             change["path"])
        self.assertEqual({
            main + "m3/collections/PrimitiveMpmcRingBuffer.java": ["9f9d2cb1b786970e5c3c7191010ea33a0119197a"],
            main + "m3/collections/PrimitiveSpmcRingBuffer.java": ["a043f17f2ede1f07d0bcbbe7c8eb61c5650f9abb",
                                                                   "4191f52a47d9f919e2bd5c35c0a1bfc7bdc2506a"],
            main + "m3/collections/range/LongDifferenceArray.java": ["a06268b2b865d836b0961d8ff1bec7b443edfe2d"],
            main + "m3/collections/range/LongSegmentTree.java": ["e306f6767db9f7db544229a032083c83965834f8",
                                                                 "764ec614f6561ef87f9e89fca924cc2350b2cf37"],
            main + "internal/m3/collections/LongLfuCache.java": ["6d9d4374661a3a6a76416a5762bae86ca3c1d028"],
            test + "ProgressiveSignalEvidenceContract.java": ["0eb166e916cbc8747fdbca0f15ed641ef0669b57"],
            test + "LongDifferenceArrayBoundaryTest.java": ["a06268b2b865d836b0961d8ff1bec7b443edfe2d"],
            test + "LongLfuCacheRefusalTest.java": ["de258405eda55f932f3b161f9d208b7def32d2f5"],
            test + "PrimitiveMpmcDrainTypeTest.java": ["9f9d2cb1b786970e5c3c7191010ea33a0119197a"],
            test + "PrimitiveSpmcDrainTypeSelfTest.java": ["a043f17f2ede1f07d0bcbbe7c8eb61c5650f9abb",
                                                           "4191f52a47d9f919e2bd5c35c0a1bfc7bdc2506a",
                                                           "aee15e41942acd597aa540edf8422eb34da6b494"],
            test + "PrimitiveSpmcDrainTypeTest.java": ["a043f17f2ede1f07d0bcbbe7c8eb61c5650f9abb",
                                                       "aee15e41942acd597aa540edf8422eb34da6b494"],
            test + "range/LongSegmentTreeFailureAtomicTest.java": ["2fb5c025572bd956ec8e6bffd6b281c335d0a98b"],
            test + "range/LongSegmentTreeOrderTest.java": ["e306f6767db9f7db544229a032083c83965834f8",
                                                           "445056622198b081c3777cbb29903c7d82189da2"],
        }, {change["path"]: change["commits"] for change in record["source_changes"]})
        apply = audit.verifier.include_master_fix_custody_source_successor_20270101
        self.assertEqual(current, apply(prior))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(receipt.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(prior, altered)

    def guarded_before_array_length_wrap(self, path):
        """guarded_source, a digest the array length wrap step refined unwound to its start."""
        kind, actual = self.audit.guarded_source(path)
        return kind, before_array_length_wrap(path) if kind == "FILE" else actual

    def array_length_wrap_changes(self):
        """The rows of the array length wrap receipt: path, inherited digest, received digest."""
        text = self.audit.verifier._ARRAY_LENGTH_WRAP_20261220_RECEIPT.read_text(encoding="utf-8")
        return [tuple(line.split("\t")) for line in text.splitlines()]

    def rows_before_array_length_wrap(self):
        """The current rows before ArrayTable and putAllSorted refused wrapped array lengths."""
        inherited = {path: before for path, before, _ in self.array_length_wrap_changes()}
        rows = self.rows_before_int_size_wrap()
        return [(path, inherited.get(path, digest)) for path, digest in rows]

    def test_array_length_wrap_successor_admits_its_rows_and_refuses_drift(self):
        audit = self.audit
        current = self.rows_before_int_size_wrap()
        previous = self.rows_before_array_length_wrap()
        received = {path: digest for path, _, digest in self.array_length_wrap_changes()}
        apply = audit.verifier.include_array_length_wrap_source_successor_20261220
        self.assertEqual(2248, len(previous))
        self.assertEqual(2, len(received))
        self.assertEqual([path for path, _ in previous], [path for path, _ in current])
        self.assertEqual(received, dict(row for row in current if row not in previous))
        self.assertEqual(current, apply(previous))
        for path, digest in received.items():
            self.assertEqual(("FILE", digest), audit.guarded_source(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        receipt = audit.verifier._ARRAY_LENGTH_WRAP_20261220_RECEIPT
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(receipt.read_bytes() + b"\n")
            refusal = "successor receipt missing, aliased or drifted"
            with self.assertRaisesRegex(SystemExit, refusal):
                apply(previous, altered)

    CEILING_COUNT_TESTS = [
        "m3/collections/src/test/java/jdk/internal/m3/collections/CeilingCountTest.java"]

    def guarded_before_ceiling_count(self, path):
        """guarded_source, with a digest the ceiling count step refined unwound to its start."""
        kind, actual = self.audit.guarded_source(path)
        return kind, before_ceiling_count(path) if kind == "FILE" else actual

    def ceiling_count_changes(self):
        """The rows of the ceiling count receipt: path, inherited digest, received digest."""
        text = self.audit.verifier._CEILING_COUNT_20261220_RECEIPT.read_text(encoding="utf-8")
        return [tuple(line.split("\t")) for line in text.splitlines()]

    def rows_before_ceiling_count(self):
        """The current rows before five int ceiling counts stopped wrapping below zero."""
        inherited = {path: before for path, before, _ in self.ceiling_count_changes()}
        rows = self.rows_before_array_length_wrap()
        count = len(self.CEILING_COUNT_TESTS)
        self.assertEqual(self.CEILING_COUNT_TESTS, [path for path, _ in rows[-count:]])
        return [(path, inherited.get(path, digest)) for path, digest in rows[:-count]]

    def test_ceiling_count_successor_admits_its_rows_and_refuses_drift(self):
        audit = self.audit
        current = self.rows_before_array_length_wrap()
        previous = self.rows_before_ceiling_count()
        received = {path: digest for path, _, digest in self.ceiling_count_changes()}
        apply = audit.verifier.include_ceiling_count_source_successor_20261220
        self.assertEqual(2247, len(previous))
        self.assertEqual(6, len(received))
        self.assertEqual(received, dict(row for row in current if row not in previous))
        self.assertEqual(current, apply(previous))
        for path, digest in received.items():
            self.assertEqual(("FILE", digest), self.guarded_before_array_length_wrap(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        receipt = audit.verifier._CEILING_COUNT_20261220_RECEIPT
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(receipt.read_bytes() + b"\n")
            refusal = "successor receipt missing, aliased or drifted"
            with self.assertRaisesRegex(SystemExit, refusal):
                apply(previous, altered)

    STREAM_PARTITION_COUNT_TESTS = [
        "m3/collections/src/test/java/jdk/internal/m3/collections/StreamSequencesPartitionTest.java"]

    def stream_partition_count_changes(self):
        """The rows of the partition count receipt: path, inherited digest, received digest."""
        receipt = self.audit.verifier._STREAM_PARTITION_COUNT_20261219_RECEIPT
        return [tuple(line.split("\t")) for line in receipt.read_text(encoding="utf-8").splitlines()]

    def rows_before_stream_partition_count(self):
        """The current rows before StreamSequences.partition counted chunks by the elements left."""
        inherited = {path: before for path, before, _ in self.stream_partition_count_changes()}
        rows = self.rows_before_ceiling_count()
        count = len(self.STREAM_PARTITION_COUNT_TESTS)
        self.assertEqual(self.STREAM_PARTITION_COUNT_TESTS, [path for path, _ in rows[-count:]])
        return [(path, inherited.get(path, digest)) for path, digest in rows[:-count]]

    def test_stream_partition_count_successor_admits_its_rows_and_refuses_drift(self):
        audit = self.audit
        current = self.rows_before_ceiling_count()
        previous = self.rows_before_stream_partition_count()
        received = {path: digest for path, _, digest in self.stream_partition_count_changes()}
        apply = audit.verifier.include_stream_partition_count_source_successor_20261219
        self.assertEqual(2246, len(previous))
        self.assertEqual(2, len(received))
        self.assertEqual(received, dict(row for row in current if row not in previous))
        self.assertEqual(current, apply(previous))
        for path, digest in received.items():
            self.assertEqual(("FILE", digest), audit.guarded_source(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(audit.verifier._STREAM_PARTITION_COUNT_20261219_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)

    def uuid128_offset_bounds_changes(self):
        """The rows of the Uuid128 offset bounds receipt: path, inherited digest, received digest."""
        receipt = self.audit.verifier._UUID128_OFFSET_BOUNDS_20261219_RECEIPT
        return [tuple(line.split("\t")) for line in receipt.read_text(encoding="utf-8").splitlines()]

    def rows_before_uuid128_offset_bounds(self):
        """The current rows before Uuid128 bounded the offset of its binary read and write."""
        inherited = {path: before for path, before, _ in self.uuid128_offset_bounds_changes()}
        rows = self.rows_before_stream_partition_count()
        return [(path, inherited.get(path, digest)) for path, digest in rows]

    def test_uuid128_offset_bounds_successor_admits_its_rows_and_refuses_drift(self):
        audit = self.audit
        current = self.rows_before_stream_partition_count()
        previous = self.rows_before_uuid128_offset_bounds()
        received = {path: digest for path, _, digest in self.uuid128_offset_bounds_changes()}
        apply = audit.verifier.include_uuid128_offset_bounds_source_successor_20261219
        self.assertEqual(2246, len(previous))
        self.assertEqual(2, len(received))
        self.assertEqual(received, dict(row for row in current if row not in previous))
        self.assertEqual(current, apply(previous))
        for path, digest in received.items():
            self.assertEqual(("FILE", digest), audit.guarded_source(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(audit.verifier._UUID128_OFFSET_BOUNDS_20261219_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)

    MODULE_REPAIR_20261219_TESTS = [
        "m3/collections/src/test/java/jdk/internal/m3/collections/PagedArrayExitTest.java"]

    def module_repair_20261219_changes(self):
        """The rows of the 2026-12-19 receipt: path, inherited digest, received digest."""
        receipt = self.audit.verifier._MODULE_REPAIRS_20261219_RECEIPT
        return [tuple(line.split("\t")) for line in receipt.read_text(encoding="utf-8").splitlines()]

    def rows_before_module_repairs_20261219(self):
        """The current rows before the module repairs of December 19."""
        inherited = {path: before for path, before, _ in self.module_repair_20261219_changes()}
        rows = self.rows_before_uuid128_offset_bounds()
        count = len(self.MODULE_REPAIR_20261219_TESTS)
        self.assertEqual(self.MODULE_REPAIR_20261219_TESTS, [path for path, _ in rows[-count:]])
        return [(path, inherited.get(path, digest)) for path, digest in rows[:-count]]

    def test_module_repair_20261219_successor_admits_its_rows_and_refuses_drift(self):
        audit = self.audit
        current = self.rows_before_uuid128_offset_bounds()
        previous = self.rows_before_module_repairs_20261219()
        received = {path: digest for path, _, digest in self.module_repair_20261219_changes()}
        apply = audit.verifier.include_module_repair_source_successor_20261219
        self.assertEqual(2245, len(previous))
        self.assertEqual(2, len(received))
        self.assertEqual(received, dict(row for row in current if row not in previous))
        self.assertEqual(current, apply(previous))
        for path, digest in received.items():
            self.assertEqual(("FILE", digest), audit.guarded_source(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(audit.verifier._MODULE_REPAIRS_20261219_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)

    def guarded_before_module_repairs(self, path):
        """guarded_source, with a digest the module repair step refined unwound to its start."""
        kind, actual = self.audit.guarded_source(path)
        return kind, before_module_repairs(path) if kind == "FILE" else actual

    MODULE_REPAIR_TESTS = [
        "m3/collections/src/test/java/jdk/internal/m3/collections/" + leaf for leaf in (
            "BatchProcessorCloseTest.java", "ExternalSortLinkTest.java", "LazyResetTest.java",
            "OpsCommandLocaleTest.java", "PoolAndSortWriteFailureTest.java",
            "ThreadNamesTest.java", "UnpairedSurrogateTextTest.java")] + [
        "m3/collections/src/test/java/jdk/m3/collections/" + leaf for leaf in (
            "FilteredEntryMembershipOracleTest.java", "GuavaCancellationPropertyTest.java",
            "HppcSeedPropertyTest.java", "JctoolsPropertyTest.java", "LibraryLoadDenied.java",
            "ResidencyReentryTest.java")]

    def module_repair_changes(self):
        """The rows of the module repair receipt: path, inherited digest, received digest."""
        receipt = self.audit.verifier._MODULE_REPAIRS_20261218_RECEIPT
        return [tuple(line.split("\t")) for line in receipt.read_text(encoding="utf-8").splitlines()]

    def rows_before_module_repairs(self):
        """The current rows before the module repairs of December 17 and 18."""
        inherited = {path: before for path, before, _ in self.module_repair_changes()}
        rows = self.rows_before_module_repairs_20261219()
        count = len(self.MODULE_REPAIR_TESTS)
        self.assertEqual(self.MODULE_REPAIR_TESTS, [path for path, _ in rows[-count:]])
        return [(path, inherited.get(path, digest)) for path, digest in rows[:-count]]

    def test_module_repair_successor_admits_its_rows_and_refuses_drift(self):
        audit = self.audit
        current = self.rows_before_module_repairs_20261219()
        previous = self.rows_before_module_repairs()
        received = {path: digest for path, _, digest in self.module_repair_changes()}
        apply = audit.verifier.include_module_repair_source_successor_20261218
        self.assertEqual(2232, len(previous))
        self.assertEqual(610, len(received))
        self.assertEqual(received, dict(row for row in current if row not in previous))
        self.assertEqual(current, apply(previous))
        for path, digest in received.items():
            kind, observed = audit.guarded_source(path)
            if kind == "FILE":
                observed = before_additive_20261229(path)
            self.assertEqual(("FILE", digest), (kind, observed), path)
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(audit.verifier._MODULE_REPAIRS_20261218_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)

    NATIVE_KERNEL_TESTS = [
        "m3/collections/src/test/java/jdk/internal/m3/collections/NativeArrayCopyFailure.java",
        "m3/collections/src/test/java/jdk/internal/m3/collections/NativeSecondReadRace.java"]

    def native_kernel_changes(self):
        """The rows of the native kernel receipt: path, inherited digest, received digest."""
        receipt = self.audit.verifier._NATIVE_KERNELS_20261217_RECEIPT
        return [tuple(line.split("\t")) for line in receipt.read_text(encoding="utf-8").splitlines()]

    def rows_before_native_kernels(self):
        """The current rows before the native kernels checked the values they use."""
        inherited = {path: before for path, before, _ in self.native_kernel_changes()}
        rows = self.rows_before_module_repairs()
        count = len(self.NATIVE_KERNEL_TESTS)
        self.assertEqual(self.NATIVE_KERNEL_TESTS, [path for path, _ in rows[-count:]])
        return [(path, inherited.get(path, digest)) for path, digest in rows[:-count]]

    def test_native_kernel_successor_admits_its_rows_and_refuses_drift(self):
        audit = self.audit
        current = self.rows_before_module_repairs()
        previous = self.rows_before_native_kernels()
        received = {path: digest for path, _, digest in self.native_kernel_changes()}
        apply = audit.verifier.include_native_kernel_source_successor_20261217
        self.assertEqual(2230, len(previous))
        self.assertEqual(3, len(received))
        self.assertEqual(received, dict(row for row in current if row not in previous))
        self.assertEqual(current, apply(previous))
        for path, digest in received.items():
            self.assertEqual(("FILE", digest), audit.guarded_source(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(audit.verifier._NATIVE_KERNELS_20261217_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)

    REFERENCE_RING = "m3/collections/src/main/java/jdk/m3/collections/concurrent/ReferenceRing.java"

    def concurrent_owner_changes(self):
        """The rows of the 2026-12-17 receipt: path, inherited digest, received digest."""
        receipt = self.audit.verifier._CONCURRENT_OWNERS_20261217_RECEIPT
        return [tuple(line.split("\t")) for line in receipt.read_text(encoding="utf-8").splitlines()]

    def rows_before_concurrent_owners(self):
        """The current rows before the concurrent owners received their implementations."""
        inherited = {path: before for path, before, _ in self.concurrent_owner_changes()}
        rows = self.rows_before_native_kernels()
        self.assertEqual(self.REFERENCE_RING, rows[-1][0])
        return [(path, inherited.get(path, digest)) for path, digest in rows[:-1]]

    def test_concurrent_owner_successor_admits_its_rows_and_refuses_drift(self):
        audit = self.audit
        current = self.rows_before_native_kernels()
        previous = self.rows_before_concurrent_owners()
        received = {path: digest for path, _, digest in self.concurrent_owner_changes()}
        apply = audit.verifier.include_concurrent_owner_source_successor_20261217
        self.assertEqual(2229, len(previous))
        self.assertEqual(68, len(received))
        self.assertEqual(received, dict(row for row in current if row not in previous))
        self.assertEqual(current, apply(previous))
        # Five of these sources were repaired again; the module repair step continues from them.
        repaired = {path: (before, after) for path, before, after in self.module_repair_changes()}
        self.assertEqual(5, len(received.keys() & repaired.keys()))
        for path, digest in received.items():
            if path in repaired:
                self.assertEqual(digest, repaired[path][0], path)
                digest = repaired[path][1]
            self.assertEqual(("FILE", digest), self.guarded_before_ceiling_count(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(audit.verifier._CONCURRENT_OWNERS_20261217_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)

    ELIAS_FANO_LIST = "m3/collections/src/main/java/jdk/m3/collections/packed/EliasFanoLongList.java"
    ELIAS_FANO_TEST = "m3/collections/src/test/java/jdk/m3/collections/packed/EliasFanoTerminalValueTest.java"

    def rows_before_elias_terminal(self):
        """The current rows before the Elias-Fano list reads its last value directly."""
        before = "9a51c676901a858adb594ab1fd2504ea196744501501b512313da1d34fa49be9"
        rows = self.rows_before_concurrent_owners()
        self.assertEqual(self.ELIAS_FANO_TEST, rows[-1][0])
        return [(path, before if path == self.ELIAS_FANO_LIST else digest) for path, digest in rows[:-1]]

    def test_elias_terminal_successor_refines_one_source_and_adds_its_test(self):
        audit = self.audit
        current = self.rows_before_concurrent_owners()
        previous = self.rows_before_elias_terminal()
        source = (self.ELIAS_FANO_LIST, "92fa813341c9ce793e2baa2a969ddc378ceb5eaac2dcb0a0eea0d5cfe9f9ebf8")
        test = (self.ELIAS_FANO_TEST, "91b110c61934fb33de107c95686663c3e263db9e1c856a56bba6a36cfa838372")
        apply = audit.verifier.include_elias_fano_terminal_source_successor_20261216
        self.assertEqual(2228, len(previous))
        self.assertEqual([source, test], [row for row in current if row not in previous])
        self.assertEqual(current, apply(previous))
        for path, digest in (source, test):
            self.assertEqual(("FILE", digest), self.guarded_before_ceiling_count(path))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(audit.verifier._ELIAS_TERMINAL_20261216_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)

    CATALOG_SELF_TEST = "m3/collections/src/test/java/jdk/internal/m3/collections/CollectionSdkCatalogSelfTest.java"

    def rows_before_catalog_owners(self):
        """The current rows with the digest the catalogue self-test had before its own step."""
        before = "a5609e4e2481ba702bcf80a78d45b0ee0aa5857a824ee8596eaac13de5672132"
        return [(path, before if path == self.CATALOG_SELF_TEST else digest)
                for path, digest in self.rows_before_elias_terminal()]

    def test_catalog_owner_successor_refines_one_test_and_refuses_drift(self):
        audit = self.audit
        current = self.rows_before_elias_terminal()
        previous = self.rows_before_catalog_owners()
        digest = "0721324aba37b55d140042b8a7a682c577eefe750eed677d10b7a8c2a63d5eb6"
        apply = audit.verifier.include_catalog_owner_packages_source_successor_20261216
        self.assertEqual([path for path, _ in previous], [path for path, _ in current])
        self.assertEqual([(self.CATALOG_SELF_TEST, digest)], [row for row in current if row not in previous])
        self.assertEqual(current, apply(previous))
        self.assertEqual(("FILE", digest), audit.guarded_source(self.CATALOG_SELF_TEST))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            apply(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "tampered.tsv"
            altered.write_bytes(audit.verifier._CATALOG_OWNERS_20261216_RECEIPT.read_bytes() + b"\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                apply(previous, altered)

    def test_native_route_source_successor_adds_one_source_and_refuses_a_wrong_predecessor(self):
        audit = self.audit
        current = self.native_route_rows()
        previous = current[:-1]
        self.assertEqual(2225, len(previous))
        self.assertEqual(("m3/collections/src/test/java/jdk/m3/collections/LongLongIndexedSortedNativeRouteTest.java", "3afef7e6abdb888ce95151e099bc29a6c36d07845ffc3ab26bf2980087c9c3e4"), current[-1])
        self.assertEqual(current, audit.verifier.include_native_route_source_successor_20261207(previous))
        self.assertEqual(("FILE", "3afef7e6abdb888ce95151e099bc29a6c36d07845ffc3ab26bf2980087c9c3e4"), audit.guarded_source(current[-1][0]))
        with self.assertRaisesRegex(SystemExit, "predecessor receipt chain drift"):
            audit.verifier.include_native_route_source_successor_20261207(current)
        with tempfile.TemporaryDirectory() as directory:
            altered = Path(directory) / "unsealed.tsv"
            altered.write_text("unsealed\n")
            with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                audit.verifier.include_native_route_source_successor_20261207(previous, altered)

    def test_current_chain_refuses_stale_or_changed_packet(self):
        audit = self.audit
        packet = audit.verifier.read_donation_packet()
        oracle = "bitmap_snapshot_oracle_successor_20261206"
        final = "current_source_custody_successor_20261207"
        changes = (
            (None, "source_set_successor_current", "conditional_remove_classfile_successor"),
            (None, "source_set_successor_current", "linear_list_index_bounds_successor"),
            (None, "source_set_successor_current", "current_source_custody_successor_20261206"),
            (None, "source_set_successor_current", oracle),
            (None, "source_set_successor_current", "native_route_source_successor_20261207"),
            (None, "source_set_successor_current", "filtered_map_projection_successor_20261212"),
            (None, "source_set_successor_current", "fenwick_lowbit_source_successor_20261214"),
            (None, "source_set_successor_current", "state_histogram_stride_source_successor_20261214"),
            (None, "source_set_successor_current", "bitmap_external_bits_source_successor_20261216"),
            (None, "source_set_successor_current", "factory_lookup_source_successor_20261216"),
            (None, "source_set_successor_current", "catalog_owner_packages_source_successor_20261216"),
            (None, "source_set_successor_current", "elias_fano_terminal_source_successor_20261216"),
            (None, "source_set_successor_current", "concurrent_owner_source_successor_20261217"),
            (None, "source_set_successor_current", "native_kernel_source_successor_20261217"),
            (None, "source_set_successor_current", "module_repair_source_successor_20261218"),
            (None, "source_set_successor_current", "module_repair_source_successor_20261219"),
            (None, "source_set_successor_current", "uuid128_offset_bounds_source_successor_20261219"),
            (None, "source_set_successor_current",
             "stream_partition_count_source_successor_20261219"),
            (None, "source_set_successor_current", "ceiling_count_source_successor_20261220"),
            (None, "source_set_successor_current", "array_length_wrap_source_successor_20261220"),
            ("int_size_wrap_source_successor_20261220", "resulting_composed_manifest_sha256",
             "0" * 64),
            ("array_length_wrap_source_successor_20261220", "resulting_composed_manifest_sha256",
             "0" * 64),
            ("ceiling_count_source_successor_20261220", "resulting_composed_manifest_sha256",
             "0" * 64),
            ("stream_partition_count_source_successor_20261219", "resulting_composed_manifest_sha256", "0" * 64),
            ("uuid128_offset_bounds_source_successor_20261219", "resulting_composed_manifest_sha256", "0" * 64),
            ("module_repair_source_successor_20261219", "resulting_composed_manifest_sha256", "0" * 64),
            ("module_repair_source_successor_20261218", "resulting_composed_manifest_sha256", "0" * 64),
            ("native_kernel_source_successor_20261217", "resulting_composed_manifest_sha256", "0" * 64),
            ("concurrent_owner_source_successor_20261217", "resulting_composed_manifest_sha256", "0" * 64),
            ("elias_fano_terminal_source_successor_20261216", "resulting_composed_manifest_sha256", "0" * 64),
            ("catalog_owner_packages_source_successor_20261216", "resulting_composed_manifest_sha256", "0" * 64),
            ("factory_lookup_source_successor_20261216", "resulting_composed_manifest_sha256", "0" * 64),
            ("fenwick_lowbit_source_successor_20261214", "resulting_composed_manifest_sha256", "0" * 64),
            ("state_histogram_stride_source_successor_20261214", "resulting_composed_manifest_sha256", "0" * 64),
            ("filtered_map_projection_successor_20261212", "successor_rows", 1),
            ("filtered_map_projection_successor_20261212", "successor_receipt_sha256", "0" * 64),
            ("filtered_map_projection_successor_20261212", "resulting_composed_manifest_sha256", "0" * 64),
            (None, "installed_source_manifest", None),
            (None, "installed_source_manifest", 7),
            (None, "installed_source_manifest", []),
            (oracle, "predecessor_successor", "current_source_custody_successor_20261205"),
            (oracle, "successor_receipt_sha256", "a" * 64),
            (oracle, "inherited_composed_manifest_sha256", "a" * 64),
            (oracle, "resulting_composed_manifest_sha256", "a" * 64),
            (oracle, "resulting_rows", 2215),
            (oracle, "exact_java_source_membership", 2209),
            (final, "predecessor_successor", "current_source_custody_successor_20261206"),
            (final, "successor_receipt", "test/jdk/jdk/m3/collections/installed-source-successor-20261206.tsv"),
            (final, "successor_receipt_sha256", "a" * 64),
            (final, "successor_rows", 20),
            (final, "inherited_rows", 2215),
            (final, "inherited_composed_manifest_sha256", "a" * 64),
            (final, "resulting_composed_manifest_sha256", "a" * 64),
            (final, "resulting_rows", 2220),
            (final, "exact_java_source_membership", 2214),
        )
        for record, field, value in changes:
            with self.subTest(field=field):
                changed = copy.deepcopy(packet)
                target = changed[record] if record else changed
                target[field] = value
                with mock.patch.object(audit.verifier, "read_donation_packet", return_value=changed):
                    with self.assertRaises((ValueError, SystemExit)):
                        audit.current_rows()

    def test_current_cli_refuses_metadata_changes_during_inventory(self):
        audit = self.audit
        packet = audit.verifier.read_donation_packet()
        changed = copy.deepcopy(packet)
        changed["source_set_successor_current"] = "conditional_remove_classfile_successor"
        for reads in ((packet, changed, changed), (packet, packet, packet, changed)):
            with self.subTest(reads=len(reads)):
                with mock.patch.object(audit.verifier, "read_donation_packet", side_effect=reads):
                    with mock.patch.object(sys, "argv", ["audit", "--current"]):
                        stdout, stderr = io.StringIO(), io.StringIO()
                        with contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
                            status = audit.main()
                        self.assertEqual(2, status)
                        self.assertEqual("", stdout.getvalue())
                        self.assertIn("M3_COLLECTION_SOURCE_INVENTORY_REFUSED", stderr.getvalue())

    def test_current_chain_refuses_omitted_or_reordered_successors(self):
        audit = self.audit
        steps = audit.CURRENT_TRANSITIONS
        cases = (steps[:-1], steps[1:], steps[:1] + steps[2:],
                 (steps[1], steps[0]) + steps[2:])
        for changed in cases:
            with self.subTest(steps=changed):
                with mock.patch.object(audit, "CURRENT_TRANSITIONS", changed):
                    with self.assertRaises((ValueError, SystemExit)):
                        audit.current_rows()

    def test_current_chain_refuses_tampered_receipts(self):
        audit = self.audit
        original = audit.verifier.include_conditional_remove_classfile_successor
        receipt = audit.verifier._CONDITIONAL_REMOVE_RECEIPT
        with tempfile.TemporaryDirectory() as directory:
            changed = Path(directory) / receipt.name
            changed.write_bytes(receipt.read_bytes() + b"unqualified change\n")
            with mock.patch.object(audit.verifier, "include_conditional_remove_classfile_successor",
                                   side_effect=lambda rows: original(rows, changed)):
                with self.assertRaisesRegex(SystemExit, "successor receipt missing, aliased or drifted"):
                    audit.current_rows()

    def test_current_cli_refuses_changed_missing_extra_and_aliased_sources(self):
        audit = self.audit
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            collections = root / "m3/collections"
            source = collections / "src/main/java/A.java"
            source.parent.mkdir(parents=True)
            original = b"class A {}\n"
            source.write_bytes(original)
            identity = source.relative_to(root).as_posix()
            rows = [(identity, hashlib.sha256(original).hexdigest())]
            extra = source.with_name("B.java")
            outside = root / "alias.java"
            outside.write_bytes(original)
            cases = ("good", "changed", "missing", "extra", "aliased")
            with contextlib.ExitStack() as patches:
                patches.enter_context(mock.patch.object(audit, "COLLECTIONS", collections))
                patches.enter_context(mock.patch.object(audit, "current_rows", return_value=rows))
                patches.enter_context(mock.patch.object(audit.verifier, "REPO", root))
                patches.enter_context(mock.patch.object(audit.verifier, "MOVED_JAVA_ROOTS", ()))
                patches.enter_context(mock.patch.object(audit.verifier, "located", side_effect=lambda p: root / p))
                patches.enter_context(mock.patch.object(audit.verifier, "recorded",
                                                       side_effect=lambda p: p.relative_to(root).as_posix()))
                patches.enter_context(mock.patch.object(sys, "argv", ["audit", "--current"]))
                for case in cases:
                    with self.subTest(case=case):
                        source.unlink(missing_ok=True)
                        extra.unlink(missing_ok=True)
                        source.write_bytes(original)
                        if case == "changed":
                            source.write_bytes(original + b"// drift\n")
                        if case == "missing":
                            source.unlink()
                        if case == "extra":
                            extra.write_text("class B {}\n", encoding="utf-8")
                        if case == "aliased":
                            source.unlink()
                            source.symlink_to(outside)
                        stdout = io.StringIO()
                        with contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(io.StringIO()):
                            status = audit.main()
                        report = json.loads(stdout.getvalue())
                        self.assertEqual(0 if case == "good" else 1, status)
                        self.assertEqual("PASS" if case == "good" else "HOLD", report["status"])
                        if case == "aliased":
                            self.assertEqual([identity], report["aliased_paths"])


if __name__ == "__main__":
    unittest.main()
