#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
"""Verify the original JDK-8309665 transition and the inspected live successor.

The original receipt remains immutable. Scratch reconstruction verifies the
two exact historical transitions; no repository source is rewritten.
"""
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[4]
SOURCE = "src/java.base/share/classes/java/util/Arrays.java"
MAPPING = "m3/docs/name-mapping.json"
PLAN = "m3/tooling/name-contract/name-plan.json"
COMPANION = "src/jdk.m3.collections/share/classes/jdk/m3/arrays/M3Arrays.java"
OLD_BLOB = "2347e48700de1d26f630b348554ea9db3b4db25b"
NEW_BLOB = "c5412776d202bc6fb36a3a9e65ba35437a98cbef"
OLD_SHA = "e81e711d52fee23756fd0bf8e48c27ff0fe971419f4bb1c25ec1aa5ebc203a88"
NEW_SHA = "0ba39f0b1a0be0c1e8040f778253ea41b5342f34b39786be64988f8b31d12c73"
MAP_BLOB = "6bbdbdec9f1930b8282ac3d2d7693b99e036f465"
PATCH_BLOB = "90b87926492054fc4ac5107e6f52cb6b93cc9e38"
COMPANION_BLOB = "4145c7d2ec231f27cf05eea351521550800a8e0d"
OLD_COMMIT = "669a949d192345acefcfc5e9bb0b3724174d270c"
NEW_COMMIT = "3a8e844c6866b8d8c28c08fae2a35bdd2ca1985f"
CURRENT_COMMIT = "b9cc756f726de31af10652b5583d9bba58ba27b2"
CURRENT_BLOB = "23fcda31d0678a09caee8d458a7caeff12abec24"
CURRENT_SHA = "d05ab40d783e91cd608ffd76892f141bef38a82c0e105b67c4a6ee2f01faeb4f"
# V1 (companion at the pre-move m3/arrays path) is kept byte-identical as lineage of V2.
V1_RECEIPT = HERE.parent / "release-preparation/arrays-live-successor.json"
V1_RECEIPT_BLOB = "d6b8f82d1c73c1ead895cf4786d9cebf067aefb1"
V1_RECEIPT_SHA = "0fe3254fcbdd23a358a5176a8594a465ce7807b28c8202aa7465a62db4db4fab"
CURRENT_RECEIPT = HERE.parent / "release-preparation/arrays-live-successor-v2.json"
CURRENT_RECEIPT_BLOB = "b28cf5fd243ca9883c22a4d3291dc9779f9437da"
CURRENT_RECEIPT_SHA = "8eb4cb45cda28664fc8caecc5ce67f56eed8377c7474338570b4dd6f55fed6c7"
COMPANION_RECEIPT = CURRENT_RECEIPT.with_name("arrays-companion-named-defaults-v3.json")
COMPANION_RECEIPT_BLOB = "3fb4238e274c1eeb48669911f1242a929b1874c1"
COMPANION_RECEIPT_SHA = "d5c06cb624482cfa61e3f58396f323d91817754e23f5d66491e1ee1792bb8d1b"
COMPANION_PATCH = CURRENT_RECEIPT.with_name("arrays-companion-named-defaults.patch.txt")
CURRENT_PATCH = CURRENT_RECEIPT.with_name("arrays-live-successor.patch.txt")
CURRENT_PATCH_BLOB = "fcc0e7620897279855999df1e5143f6e1792c21a"
CURRENT_PATCH_SHA = "38eecd500e05afedb6c64d9a177961ad9ded7b3b2cd2bb2636bdb34aa9a9a28c"


def git_blob(data):
    return hashlib.sha1(b"blob " + str(len(data)).encode("ascii") + b"\0" + data).hexdigest()


def pinned(data, blob, digest=None):
    if git_blob(data) != blob or (digest is not None and hashlib.sha256(data).hexdigest() != digest):
        raise ValueError("source/patch/authority identity drift")


def read(file):
    if not file.is_file() or file.is_symlink():
        raise ValueError("missing or symlinked source: " + str(file))
    return file.read_bytes()


def _reverse_exact_patch(current, patch, source=SOURCE):
    with tempfile.TemporaryDirectory(prefix="m3-jdk-8309665-") as name:
        root = Path(name)
        file = root / source
        file.parent.mkdir(parents=True)
        file.write_bytes(current)
        diff = root / "jdk-8309665.patch.txt"
        diff.write_bytes(patch)
        for checking in (True, False):
            args = ["git", "apply", "--reverse"]
            if checking:
                args.append("--check")
            args.append(str(diff))
            run = subprocess.run(args, cwd=root, text=True, capture_output=True,
                                 check=False, timeout=30)
            if run.returncode:
                raise ValueError("historic OpenJDK patch cannot reverse: " + run.stderr)
        return file.read_bytes()


def reverse_patch(current, patch):
    pinned(current, NEW_BLOB, NEW_SHA)
    pinned(patch, PATCH_BLOB)
    restored = _reverse_exact_patch(current, patch)
    pinned(restored, OLD_BLOB, OLD_SHA)
    return restored


def reconstruct_source_chain(current, successor_patch, original_patch):
    pinned(current, CURRENT_BLOB, CURRENT_SHA)
    pinned(successor_patch, CURRENT_PATCH_BLOB, CURRENT_PATCH_SHA)
    historical = _reverse_exact_patch(current, successor_patch)
    pinned(historical, NEW_BLOB, NEW_SHA)
    original = reverse_patch(historical, original_patch)
    return historical, original


def verify_companion(record, successor_bytes, live, patch, current_receipt):
    pinned(successor_bytes, COMPANION_RECEIPT_BLOB, COMPANION_RECEIPT_SHA)
    successor = json.loads(successor_bytes)
    if (successor["schema"] != "M3_ARRAYS_RELEASE_COMPANION_SUCCESSOR_V3"
            or successor["predecessor"] != {
                "path": CURRENT_RECEIPT.relative_to(ROOT).as_posix(),
                "blob": CURRENT_RECEIPT_BLOB, "sha256": CURRENT_RECEIPT_SHA}
            or successor["source"] != {"commit": CURRENT_COMMIT, "blob": CURRENT_BLOB}
            or successor["patch"]["path"] != COMPANION_PATCH.relative_to(ROOT).as_posix()):
        raise ValueError("companion successor lineage altered")
    previous = successor["previous_target"]
    live_target = successor["current_target"]
    if {k: v for k, v in previous.items() if k != "commit"} != current_receipt["companion"]:
        raise ValueError("prior companion receipt altered")

    def select(rows, spec):
        matches = [r for r in rows if r.get("path") == COMPANION
                   and r.get("commit") == spec["commit"]]
        keys = ("path", "module", "symbol", "commit", "sha256")
        if (len(matches) != 1 or tuple(matches[0].get(k) for k in keys) != tuple(spec[k] for k in keys)
                or matches[0].get("git_blob_sha1") != spec["blob"]):
            raise ValueError("companion mapping identity drift")

    select(record["targets"], live_target)
    select(record["lineage"]["previous_targets"], previous)
    if (sum(r.get("path") == COMPANION for r in record["targets"]) != 1
            or record["sync"].get("source_revision") != CURRENT_COMMIT
            or record["sync"].get("target_revision") != live_target["commit"]):
        raise ValueError("companion/sync changed")
    pinned(live, live_target["blob"], live_target["sha256"])
    pinned(patch, successor["patch"]["blob"], successor["patch"]["sha256"])
    restored = _reverse_exact_patch(live, patch, COMPANION)
    pinned(restored, previous["blob"], previous["sha256"])
    if restored == live:
        raise ValueError("no actual companion transition")


def verify(root=ROOT):
    mapping = read(root / MAPPING)
    plan = json.loads(read(root / PLAN))
    if plan.get("authority") != MAPPING or plan.get("authority_blob") != git_blob(mapping):
        raise ValueError("name plan authority differs")
    current_receipt_bytes = read(CURRENT_RECEIPT)
    pinned(current_receipt_bytes, CURRENT_RECEIPT_BLOB, CURRENT_RECEIPT_SHA)
    current_receipt = json.loads(current_receipt_bytes)
    v1_bytes = read(V1_RECEIPT)
    pinned(v1_bytes, V1_RECEIPT_BLOB, V1_RECEIPT_SHA)
    if current_receipt.get("supersedes", {}) != {
            **current_receipt.get("supersedes", {}), "path": "m3/tooling/name-contract/receipts/"
            "release-preparation/arrays-live-successor.json", "blob": V1_RECEIPT_BLOB, "sha256": V1_RECEIPT_SHA}:
        raise ValueError("successor receipt lineage altered")
    if (current_receipt["schema"] != "M3_ARRAYS_RELEASE_SOURCE_SUCCESSOR_V2"
            or current_receipt["source_commit"] != CURRENT_COMMIT
            or current_receipt["current_blob"] != CURRENT_BLOB
            or current_receipt["current_sha256"] != CURRENT_SHA
            or current_receipt["patch_blob"] != CURRENT_PATCH_BLOB):
        raise ValueError("current source receipt altered")
    records = json.loads(mapping)["migration"]["records"]
    matched = [x for x in records if x.get("id") == "m3.arrays.api-companion"]
    if len(matched) != 1:
        raise ValueError("companion relation duplicated/missing")
    record = matched[0]
    owners = [x for x in record["sources"] if x.get("path") == SOURCE]
    older = [x for x in record["lineage"]["previous_sources"] if x.get("path") == SOURCE]
    if len(owners) != 1:
        raise ValueError("current source ambiguous")
    previous = []
    for expected_blob in (NEW_BLOB, OLD_BLOB):
        matches = [row for row in older if row.get("git_blob_sha1") == expected_blob]
        if len(matches) != 1:
            raise ValueError("historical source ambiguous or missing")
        previous.append(matches[0])
    for row, commit, blob, digest in ((owners[0], CURRENT_COMMIT, CURRENT_BLOB, CURRENT_SHA),
                                     (previous[0], NEW_COMMIT, NEW_BLOB, NEW_SHA),
                                     (previous[1], OLD_COMMIT, OLD_BLOB, OLD_SHA)):
        if (row.get("commit"), row.get("git_blob_sha1"), row.get("sha256"),
                row.get("module"), row.get("symbol")) != (
                commit, blob, digest, "java.base", "java.util.Arrays"):
            raise ValueError("original or successor source pin mismatches")
    verify_companion(record, read(COMPANION_RECEIPT), read(root / COMPANION),
                     read(COMPANION_PATCH), current_receipt)
    receipt = json.loads(read(HERE / "RECEIPT.json"))
    if (receipt["schema"] != "M3_ARRAYS_JDK8309665_SOURCE_SUCCESSOR_V1"
            or receipt["old"]["blob"] != OLD_BLOB
            or receipt["current"]["blob"] != NEW_BLOB
            or receipt["map"]["new_blob"] != MAP_BLOB
            or receipt["jdk_patch_blob"] != PATCH_BLOB):
        raise ValueError("source receipt altered")
    current = read(root / SOURCE)
    historical, original = reconstruct_source_chain(
        current, read(CURRENT_PATCH), read(HERE / "jdk-8309665.patch.txt"))
    if current == historical or historical == original:
        raise ValueError("no actual JDK successor transition")
    return "M3_ARRAYS_JDK8309665_SUCCESSOR_PASS original=1 historical=1 current=1 patches=2 companion=1 companion_patches=1"


if __name__ == "__main__":
    try:
        print(verify())
    except (ValueError, OSError, KeyError, subprocess.SubprocessError) as error:
        print("M3_ARRAYS_JDK8309665_REFUSED: " + str(error), file=sys.stderr)
        sys.exit(1)
