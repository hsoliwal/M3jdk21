#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
# SPDX-License-Identifier: Apache-2.0
"""Read-only inventory of the existing M3 collection donation source-receipt chain.

Uses the unchanged original donor/transition admissions in verify_donation.py.
The script does not create successor receipts, rewrite source, update hashes,
suppress failing JNI tests, or issue an installed-module PASS.
"""
import argparse
import hashlib
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
COLLECTIONS = HERE.parent
sys.path.insert(0, str(COLLECTIONS))
import verify_donation as verifier  # noqa: E402


TRANSITIONS = (
    "include_filtered_view_successor",
    "include_stored_representative_successor",
    "include_path_mask_successor",
    "include_object_state_offset_successor",
    "include_tools4j_refinement_successor",
    "include_superset_source_successor",
    "include_master_source_successor",
    "include_module_source_successor",
    "include_current_context_source_successor",
    "include_current_receiver_source_successor",
    "include_current_probe_source_successor",
    "include_longlane_required_native_source_successor",
)

CURRENT_TRANSITIONS = (
    ("current_source_custody_successor_20261125", "include_current_source_custody_successor"),
    ("current_source_custody_successor_20261205", "include_current_source_custody_successor_20261205"),
    ("linear_list_set_bounds_successor", "include_linear_list_set_bounds_successor"),
    ("conditional_remove_classfile_successor", "include_conditional_remove_classfile_successor"),
    ("linear_list_index_bounds_successor", "include_linear_list_index_bounds_successor"),
    ("current_source_custody_successor_20261206", "include_current_source_custody_successor_20261206"),
    ("bitmap_snapshot_oracle_successor_20261206", "include_bitmap_snapshot_oracle_successor_20261206"),
    ("current_source_custody_successor_20261207", "include_current_source_custody_successor_20261207"),
    ("native_route_source_successor_20261207", "include_native_route_source_successor_20261207"),
    ("filtered_map_projection_successor_20261212", "include_filtered_map_projection_successor_20261212"),
    ("fenwick_lowbit_source_successor_20261214", "include_fenwick_lowbit_source_successor_20261214"),
    ("state_histogram_stride_source_successor_20261214", "include_state_histogram_stride_source_successor_20261214"),
    (verifier._BITMAP_EXTERNAL_BITS_KEY, "include_bitmap_external_bits_source_successor_20261216"),
    ("factory_lookup_source_successor_20261216", "include_factory_lookup_source_successor_20261216"),
    ("catalog_owner_packages_source_successor_20261216", "include_catalog_owner_packages_source_successor_20261216"),
    ("elias_fano_terminal_source_successor_20261216", "include_elias_fano_terminal_source_successor_20261216"),
    ("concurrent_owner_source_successor_20261217", "include_concurrent_owner_source_successor_20261217"),
    ("native_kernel_source_successor_20261217", "include_native_kernel_source_successor_20261217"),
    ("module_repair_source_successor_20261218", "include_module_repair_source_successor_20261218"),
    ("module_repair_source_successor_20261219", "include_module_repair_source_successor_20261219"),
    ("uuid128_offset_bounds_source_successor_20261219", "include_uuid128_offset_bounds_source_successor_20261219"),
    ("stream_partition_count_source_successor_20261219", "include_stream_partition_count_source_successor_20261219"),
    ("ceiling_count_source_successor_20261220", "include_ceiling_count_source_successor_20261220"),
    ("array_length_wrap_source_successor_20261220",
     "include_array_length_wrap_source_successor_20261220"),
    ("int_size_wrap_source_successor_20261220",
     "include_int_size_wrap_source_successor_20261220"),
    ("int_size_source_successor_20261229", "include_int_size_source_successor_20261229"),
    ("int_size_view_completion_source_successor_20270101", "include_int_size_view_completion_source_successor_20270101"),
    ("exact_update_source_successor_20270101", "include_exact_update_source_successor_20270101"),
    ("refused_growth_source_successor_20261229", "include_refused_growth_source_successor_20261229"),
    ("min_cost_flow_source_successor_20261230", "include_min_cost_flow_source_successor_20261230"),
    ("master_fix_custody_source_successor_20270101", "include_master_fix_custody_source_successor_20270101"),
)


def exact_rows():
    """Replay the same historical source chain and refusal order as the real verifier."""
    packet = verifier.read_donation_packet()
    name = packet.get(
        "installed_source_manifest", "qualification/installed-source-enum-set-20261008.tsv"
    )
    relative = Path(name)
    if (relative.is_absolute() or ".." in relative.parts or
            "\\" in name or not name.startswith("qualification/")):
        raise ValueError("unsafe installed source-manifest location")
    manifest = COLLECTIONS / relative
    if (not manifest.is_file() or manifest.is_symlink() or
            verifier.digest(manifest) != packet["installed_source_manifest_sha256"]):
        raise ValueError("historical installed manifest custody drift")
    rows = []
    for line in manifest.read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("#"):
            parts = line.split("\t")
            if len(parts) != 2:
                raise ValueError("malformed installed source receipt")
            rows.append((parts[0], parts[1]))
    for name in TRANSITIONS:
        rows = getattr(verifier, name)(rows)
    if len(rows) != len({path for path, _ in rows}):
        raise ValueError("duplicate source in historical receipt chain")
    for path, digest in rows:
        relative = Path(path)
        if (relative.is_absolute() or ".." in relative.parts or
                "\\" in path or not path.startswith("m3/collections/") or
                len(digest) != 64 or any(c not in "0123456789abcdef" for c in digest)):
            raise ValueError("unsafe source identity in sealed receipt chain: " + path)
    return rows


def current_rows(packet=None, through=None):
    """Replay all approved successors; optional historical prefix does not skip terminal checks."""
    if packet is None:
        packet = verifier.read_donation_packet()
    if (not isinstance(packet, dict) or
            packet.get("source_set_successor_current") != CURRENT_TRANSITIONS[-1][0]):
        raise ValueError("current source successor selector drift")
    if not isinstance(packet.get("installed_source_manifest",
                                 "qualification/installed-source-enum-set-20261008.tsv"), str):
        raise ValueError("malformed current source manifest location")
    rows = exact_rows()
    previous = "longlane_required_native_source_successor_20261113"
    composed = hashlib.sha256("".join(path + "\t" + digest + "\n"
                                      for path, digest in rows).encode("utf-8")).hexdigest()
    selected = None
    for name, step in CURRENT_TRANSITIONS:
        record = packet[name]
        if not isinstance(record, dict):
            raise ValueError("malformed current source successor: " + name)
        if name == verifier._BITMAP_EXTERNAL_BITS_KEY:
            # The new terminal addition is stored in the existing packet rather
            # than introducing a new public receipt file. Its dedicated verifier
            # checks the complete record, exact predecessor and resulting membership.
            if record.get("predecessor_successor") != previous:
                raise ValueError("current source predecessor metadata drift: " + name)
            rows = getattr(verifier, step)(rows, record)
            composed = hashlib.sha256("".join(path + "\t" + digest + "\n"
                                              for path, digest in rows).encode("utf-8")).hexdigest()
            if name == through:
                selected = list(rows)
            previous = name
            continue
        receipt, receipt_sha, inherited_sha, transitions, result_rows, result_java = (
            verifier.SOURCE_TRANSITION_SEALS[name])
        if (record["predecessor_successor"] != previous or
                record["inherited_rows"] != len(rows) or
                record["inherited_composed_manifest_sha256"] != composed or
                composed != inherited_sha):
            raise ValueError("current source predecessor metadata drift: " + name)
        if (record["successor_receipt_root"] != "repository" or
                record["successor_receipt"] != receipt.relative_to(verifier.REPO).as_posix() or
                record["successor_receipt_sha256"] != receipt_sha or
                record["successor_rows"] != transitions or
                record["resulting_rows"] != result_rows or
                record["exact_java_source_membership"] != result_java):
            raise ValueError("current source receipt metadata drift: " + name)
        rows = getattr(verifier, step)(rows)
        composed = hashlib.sha256("".join(path + "\t" + digest + "\n"
                                          for path, digest in rows).encode("utf-8")).hexdigest()
        java_rows = sum(path.endswith(".java") and "/src/" in path for path, _ in rows)
        if (composed != record["resulting_composed_manifest_sha256"] or
                len(rows) != result_rows or java_rows != result_java):
            raise ValueError("current source result metadata drift: " + name)
        if name == through:
            selected = list(rows)
        previous = name
    if verifier.read_donation_packet() != packet:
        raise ValueError("current source packet changed during replay")
    if through is not None:
        if selected is None:
            raise ValueError("unknown historical successor")
        return selected
    return rows


def guarded_source(path):
    """Use the original module-move resolver and refuse aliased source components."""
    result = verifier.located(path)
    try:
        relative = result.relative_to(verifier.REPO)
    except ValueError as error:
        raise ValueError("escaped collection source: " + path) from error
    current = verifier.REPO
    for part in relative.parts:
        current = current / part
        if current.is_symlink() or getattr(current, "is_junction", lambda: False)():
            return "ALIEN_ALIAS", None
    if not result.is_file():
        return "MISSING", None
    return "FILE", hashlib.sha256(result.read_bytes()).hexdigest()


def audit(expected, observed_hashes, actual_java):
    """Pure deterministic comparison; no disk writes or weakened acceptance."""
    expected = dict(expected)
    declared = {path for path in expected if path.endswith(".java") and "/src/" in path}
    missing = sorted(path for path in expected if path not in observed_hashes)
    changed = sorted(
        (path, expected[path], observed_hashes[path])
        for path in expected.keys() & observed_hashes.keys()
        if expected[path] != observed_hashes[path]
    )
    unlisted = sorted(actual_java - declared)
    unobserved = sorted(declared - actual_java)
    return {
        "expected": len(expected),
        "declared_java": len(declared),
        "observed": len(observed_hashes),
        "missing_paths": missing,
        "missing_source_preimages": [
            {"path": path, "sha256": expected[path]} for path in missing
        ],
        "source_digest_drift": [
            {"path": p, "expected": e, "actual": a} for p, e, a in changed
        ],
        "java_unlisted_in_receipts": unlisted,
        "java_declared_not_in_source_roots": unobserved,
    }


def mat_prefix_review_candidates(unobserved, unlisted):
    """Candidates only: never infer equivalent Java behavior from matching names.

    This reports matching parent-path + Mat-prefix removal, without changing
    the original source identities or authorizing any successor receipt.
    """
    current = set(unlisted)
    suggestions = []
    for original in sorted(unobserved):
        parent, separator, leaf = original.rpartition("/")
        if not separator or not leaf.startswith("Mat") or len(leaf) <= 3:
            continue
        candidate = parent + "/" + leaf[3:]
        if candidate in current:
            suggestions.append({"historical": original, "candidate": candidate,
                                "identity": "UNVERIFIED_SOURCE_SEMANTICS"})
    return suggestions


def unlisted_postimages(paths, read_digest):
    """Capture actual SHA-256 for source-review candidates without admitting them."""
    records = []
    for path in sorted(paths):
        category, digest = read_digest(path)
        if (category != "FILE" or digest is None or len(digest) != 64
                or any(c not in "0123456789abcdef" for c in digest)):
            raise ValueError("unlisted Java source is missing, aliased, or unreadable: " + path)
        records.append({"path": path, "sha256": digest})
    return records


def self_test():
    rows = [("m3/collections/src/main/java/jdk/a/Foo.java", "a" * 64),
            ("m3/collections/src/main/c/a.c", "b" * 64)]
    declared = {rows[0][0]}
    good = audit(rows, dict(rows), declared)
    assert not any(good[key] for key in (
        "missing_paths", "source_digest_drift", "java_unlisted_in_receipts",
        "java_declared_not_in_source_roots"))
    changed = audit(rows, {rows[0][0]: "c" * 64}, set())
    assert changed["missing_paths"] == [rows[1][0]]
    assert changed["missing_source_preimages"] == [
        {"path": rows[1][0], "sha256": "b" * 64}]
    assert changed["source_digest_drift"] == [
        {"path": rows[0][0], "expected": "a" * 64, "actual": "c" * 64}]
    assert changed["java_declared_not_in_source_roots"] == [rows[0][0]]
    new = audit(rows, dict(rows), declared | {"m3/collections/src/main/java/New.java"})
    assert new["java_unlisted_in_receipts"] == [
        "m3/collections/src/main/java/New.java"]
    mat_pair = mat_prefix_review_candidates(
        ["m3/collections/src/main/java/jdk/internal/m3/collections/mat/MatFoo.java"],
        ["m3/collections/src/main/java/jdk/internal/m3/collections/mat/Foo.java"])
    assert len(mat_pair) == 1 and mat_pair[0]["identity"] == "UNVERIFIED_SOURCE_SEMANTICS"
    assert not mat_prefix_review_candidates(
        ["m3/collections/src/main/java/jdk/internal/m3/collections/mat/MatFoo.java"],
        ["m3/collections/src/test/java/jdk/internal/m3/collections/mat/Foo.java"])
    fake = unlisted_postimages(
        ["m3/collections/src/main/java/Foo.java"],
        lambda path: ("FILE", "d" * 64))
    assert fake == [{"path": "m3/collections/src/main/java/Foo.java",
                     "sha256": "d" * 64}]
    try:
        unlisted_postimages(
            ["m3/collections/src/main/java/Foo.java"],
            lambda path: ("ALIEN_ALIAS", None))
        raise AssertionError("aliased unlisted source accepted")
    except ValueError:
        pass
    print("M3_COLLECTION_SOURCE_AUDIT_SELF_TEST_PASS cases=8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--current", action="store_true",
                        help="compare the approved current successor ledger with installed sources")
    args = parser.parse_args()
    if args.self_test:
        self_test()
        return 0
    try:
        packet = verifier.read_donation_packet() if args.current else None
        rows = current_rows(packet) if args.current else exact_rows()
        observed = {}
        aliases = []
        missing = []
        for path, _ in rows:
            category, digest = guarded_source(path)
            if category == "FILE":
                observed[path] = digest
            elif category == "ALIEN_ALIAS":
                aliases.append(path)
            else:
                missing.append(path)
        actual_java = {
            verifier.recorded(path)
            for path in (COLLECTIONS / "src").rglob("*.java")
        }
        for root in verifier.MOVED_JAVA_ROOTS:
            actual_java.update(
                verifier.recorded(path)
                for path in (verifier.REPO / root).rglob("*.java")
            )
        report = audit(rows, observed, actual_java)
        if report["missing_paths"] != sorted(missing + aliases):
            raise ValueError("source inventory discrepancy")
        report["aliased_paths"] = sorted(aliases)
        report["candidate_mat_prefix_renames"] = mat_prefix_review_candidates(
            report["java_declared_not_in_source_roots"],
            report["java_unlisted_in_receipts"])
        report["unlisted_java_postimages"] = unlisted_postimages(
            report["java_unlisted_in_receipts"], guarded_source)
        report["source_receipt_chain"] = list(TRANSITIONS)
        if args.current:
            report["source_receipt_chain"].extend(step for _, step in CURRENT_TRANSITIONS)
            report["source_set_successor_current"] = CURRENT_TRANSITIONS[-1][0]
            report["composed_manifest_sha256"] = hashlib.sha256(
                "".join(path + "\t" + digest + "\n" for path, digest in rows).encode("utf-8")
            ).hexdigest()
        report["source_manifest_sha256"] = (packet if args.current else verifier.read_donation_packet())[
            "installed_source_manifest_sha256"]
        counts = {
            "source_digest_drift": len(report["source_digest_drift"]),
            "source_missing_or_aliased": len(report["missing_paths"]),
            "java_unlisted_in_receipts": len(report["java_unlisted_in_receipts"]),
            "java_declared_not_in_source_roots": len(
                report["java_declared_not_in_source_roots"])
        }
        report["counts"] = counts
        report["status"] = "PASS" if not any(counts.values()) else "HOLD"
        if args.current and verifier.read_donation_packet() != packet:
            raise ValueError("current source packet changed during source audit")
        print(json.dumps(report, indent=2, sort_keys=True))
        print("M3_COLLECTION_SOURCE_INVENTORY_" + report["status"] +
              " " + " ".join(k + "=" + str(v) for k, v in counts.items()),
              file=sys.stderr)
        return 0 if report["status"] == "PASS" else 1
    except (ValueError, OSError, KeyError, SystemExit) as error:
        print("M3_COLLECTION_SOURCE_INVENTORY_REFUSED: " + str(error),
              file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
