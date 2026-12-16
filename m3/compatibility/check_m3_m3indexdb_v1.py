#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Fail closed unless the M3IndexDB V1 compatibility mirror matches its Synexia source pin."""

from __future__ import annotations

import csv
import hashlib
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PIN = Path(__file__).with_name("m3-m3indexdb-v1-pin.tsv")
RESIDUE = Path(__file__).with_name("m3-canonical-residue-gitblobs.tsv")
# M3DB lives in java.base since 2026-11-18 and M3JDK is its canonical owner (owner decision 55). The move changed
# the package line and the type name of the two sources and nothing else, so the pins still bind every other byte.
LEGACY = ROOT / "src/java.base/share/classes/jdk/m3/db/SemanticFingerprint.java"
LEGACY_NAMES = (("package jdk.m3.db;", "package jdk.m3.indexdb;"),
                ("SemanticFingerprint", "M3IndexDbSemanticFingerprint"))
CANONICAL = ROOT / "src/java.base/share/classes/jdk/internal/m3/db/LegacyFingerprint.java"
CANONICAL_NAMES = (("package jdk.internal.m3.db;", "package jdk.internal.m3.mindex.db;"),
                   ("LegacyFingerprint", "M3IndexDbFingerprintV1"))
LEGACY_BLOB = "428658eb8565f77f8e450a98e24e90a3837a2215"
HEX40 = re.compile(r"^[0-9a-f]{40}$")


def pinned_blob(path: Path, names: tuple[tuple[str, str], ...]) -> str:
    """Git blob of the source with its package line and type name as they were before the move."""
    text = path.read_bytes().decode("utf-8")
    (package, pinned_package), (name, pinned_name) = names
    if text.count(package) != 1 or pinned_name in text:
        raise ValueError("M3IndexDB V1 source no longer has its moved names: " + path.name)
    text = text.replace(package, pinned_package)
    data = re.sub(r"\b" + name + r"\b", pinned_name, text).encode("utf-8")
    header = f"blob {len(data)}\0".encode("ascii")
    return hashlib.sha1(header + data).hexdigest()


def load_pin() -> dict[str, str]:
    with PIN.open(encoding="utf-8", newline="") as handle:
        reader = csv.DictReader(handle, delimiter="\t")
        expected = [
            "schema",
            "canonical_repository",
            "canonical_revision",
            "canonical_class",
            "canonical_path",
            "canonical_git_blob",
            "canonical_manifest_path",
            "canonical_manifest_git_blob",
            "license",
            "state",
        ]
        if reader.fieldnames != expected:
            raise ValueError("invalid M3IndexDB V1 pin header")
        rows = list(reader)

    if len(rows) != 1:
        raise ValueError("M3IndexDB V1 pin must contain exactly one row")
    row = rows[0]
    if any(not row[field] for field in expected):
        raise ValueError("blank M3IndexDB V1 pin field")
    if row["schema"] != "M3JDK21_SYNEXIA_INDEXDB_V1_PIN_V1":
        raise ValueError("invalid M3IndexDB V1 pin schema")
    if row["canonical_repository"] != "hsoliwal/com.synexia":
        raise ValueError("unexpected canonical repository")
    if not HEX40.fullmatch(row["canonical_revision"]):
        raise ValueError("invalid canonical revision")
    if row["canonical_class"] != "com.synexia.mindex.db.M3IndexDbFingerprintV1":
        raise ValueError("unexpected canonical V1 class")
    if row["canonical_path"] != (
        "synexia-mindex/db/src/main/java/com/synexia/mindex/db/"
        "M3IndexDbFingerprintV1.java"
    ):
        raise ValueError("unexpected canonical V1 path")
    if not HEX40.fullmatch(row["canonical_git_blob"]):
        raise ValueError("invalid canonical V1 Git blob")
    if row["canonical_manifest_path"] != (
        "synexia-openrewrite-recipes/CANONICAL_RECIPE_HOME.tsv"
    ):
        raise ValueError("unexpected canonical ownership manifest")
    if not HEX40.fullmatch(row["canonical_manifest_git_blob"]):
        raise ValueError("invalid canonical ownership manifest blob")
    if row["license"] != "Apache-2.0":
        raise ValueError("M3IndexDB V1 compatibility must remain Apache-2.0")
    if row["state"] != "PINNED_COMPATIBILITY_SOURCE":
        raise ValueError("invalid M3IndexDB V1 pin state")
    return row


def require_product_owner() -> None:
    """The residue list names sources that M3JDK does not own; the M3DB sources must not return to it."""
    with RESIDUE.open(encoding="utf-8", newline="") as handle:
        rows = list(csv.DictReader(handle, delimiter="\t"))
    if not rows or any(not row["path"] for row in rows):
        raise ValueError("canonical residue list is empty or malformed")
    if any("indexdb" in row["path"] or "/m3/db/" in row["path"] for row in rows):
        raise ValueError("M3IndexDB V1 source returned to the canonical residue list")


def main(argv: list[str]) -> int:
    if len(argv) != 1:
        print("usage: check_m3_m3indexdb_v1.py", file=sys.stderr)
        return 2

    pin = load_pin()
    if not LEGACY.is_file() or pinned_blob(LEGACY, LEGACY_NAMES) != LEGACY_BLOB:
        raise ValueError("historical M3IndexDB V1 source drift")
    if not CANONICAL.is_file() or pinned_blob(CANONICAL, CANONICAL_NAMES) != pin["canonical_git_blob"]:
        raise ValueError("Synexia M3IndexDB V1 mirror drift")
    require_product_owner()

    print(
        "M3_M3INDEXDB_V1_PIN_PASS "
        f"revision={pin['canonical_revision']} "
        f"blob={pin['canonical_git_blob']}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
