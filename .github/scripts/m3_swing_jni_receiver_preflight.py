#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Read-only exact-preimage admission gate for the Synexia Swing JNI recipe.

This is NOT a recipe executor and does not write receiver production files.
It checks the current M3JDK21 target tree against the source-sealed preimages
of com.synexia.m3jdk.AstBuildReverse20261017, dataset
swing-image-layers-jni-20261118, whose actual OpenRewrite and installed
java.desktop qualification must still run independently.
"""

from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path

LIB_OWNER = "make/modules/java.desktop/Lib.gmk"
LIB_PREIMAGE_SHA256 = "d1239537885456905ce53f1f00213831d716914deaf3929ea88d9d572a6f88ec"
MISSING_RECEIVER_TARGETS = (
    "src/java.desktop/share/classes/javax/swing/JImageLayers.java",
    "src/java.desktop/share/classes/sun/swing/M3ImageComposite.java",
    "src/java.desktop/share/native/libm3widget/M3ImageComposite.c",
    "test/jdk/javax/swing/JImageLayers/ImageLayersHeadfulTest.java",
    "test/jdk/javax/swing/JImageLayers/ImageLayersTest.java",
    "test/jdk/javax/swing/JImageLayers/LayerDamageTest.java",
)
SOURCE_COMMIT = "d4b5fc03cce020ecc9695dbaeeb9a08145eec29f"
RECIPE = "com.synexia.m3jdk.AstBuildReverse20261017"
DATASET = "swing-image-layers-jni-20261118"


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def evaluate(root: Path, expected_lib_sha: str = LIB_PREIMAGE_SHA256) -> dict:
    """Check exact source preimages; never create, delete or change files."""
    root = root.resolve()
    lib = root / LIB_OWNER
    lib_safe = lib.is_file() and not lib.is_symlink()
    actual_sha = sha256_file(lib) if lib_safe else None
    occupied = [p for p in MISSING_RECEIVER_TARGETS
                if (root / p).exists() or (root / p).is_symlink()]
    lib_matches = actual_sha == expected_lib_sha
    preimages_pass = lib_matches and not occupied
    return {
        "schema": "M3_SWING_JNI_RECEIVER_EXACT_PREIMAGE_V1",
        "result": "PREIMAGE_PASS" if preimages_pass else "PREIMAGE_REFUSE",
        "recipe": RECIPE,
        "dataset": DATASET,
        "source_pinned_baseline": SOURCE_COMMIT,
        "lib_gmk_path": LIB_OWNER,
        "expected_lib_sha256": expected_lib_sha,
        "observed_lib_sha256": actual_sha,
        "lib_owner_present_regular_file": lib_safe,
        "absent_receiver_targets_expected": len(MISSING_RECEIVER_TARGETS),
        "absent_receiver_targets_verified": [
            p for p in MISSING_RECEIVER_TARGETS if p not in occupied
        ],
        "occupied_or_symlinked_receiver_targets": occupied,
        "all_seven_preimages_match": preimages_pass,
        "product_sources_written": False,
        "canonical_maven_openrewrite": "NOT_RUN",
        "source_built_java_desktop": "NOT_RUN",
        "jni_jtreg": "NOT_RUN",
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path.cwd(),
                        help="actual M3JDK21 checkout; never a donor checkout")
    parser.add_argument("--receipt", type=Path,
                        help="optional JSON output path, preferably outside checkout")
    args = parser.parse_args()
    report = evaluate(args.root)
    rendered = json.dumps(report, indent=2, sort_keys=True) + "\n"
    if args.receipt is not None:
        args.receipt.parent.mkdir(parents=True, exist_ok=True)
        args.receipt.write_text(rendered, encoding="utf-8")
    print(rendered, end="")
    return 0 if report["all_seven_preimages_match"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
