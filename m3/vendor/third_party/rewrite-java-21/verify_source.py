#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Check the pinned, unchanged donor and its optional built legal resources."""
import hashlib
import json
from pathlib import Path
import sys
import zipfile


def main():
    owner = Path(__file__).resolve().parent
    root = owner.parents[3]  # repository root: the pins are m3/vendor/third_party/<donor>/...
    manifest = json.loads((owner / "PROVENANCE.json").read_text(encoding="utf-8"))
    for item in manifest["files"]:
        source = root / item["repository"]
        actual = hashlib.sha256(source.read_bytes()).hexdigest()
        if actual != item["sha256"]:
            raise SystemExit("Donor bytes changed: " + item["repository"])
    expected = {
        root / item["repository"]
        for item in manifest["files"]
        if item["kind"] == "unmodified-production"
    }
    # Generated, delomboked and filtered sources are recorded under kinds of their own.
    sources = owner / "src/main/java"
    recorded = {root / item["repository"] for item in manifest["files"]}
    if set(sources.rglob("*.java")) != {
            path for path in recorded if path.suffix == ".java" and path.is_relative_to(sources)}:
        raise SystemExit("Production donor inventory changed")
    receipt = {"revision": manifest["version"], "exact_files": len(manifest["files"]),
               "exact_production_files": len(expected)}
    if len(sys.argv) > 1:
        artifact = Path(sys.argv[1])
        with zipfile.ZipFile(artifact) as jar:
            for name in ("LICENSE", "THIRD_PARTY_NOTICES.md", "PROVENANCE.json"):
                if jar.read("META-INF/third-party/rewrite-java-21/" + name) != (owner / name).read_bytes():
                    raise SystemExit("Packaged legal/provenance bytes changed: " + name)
            if "M3jdk21-Source-Inline: no upstream Automatic-Module-Name" not in jar.read("META-INF/MANIFEST.MF").decode():
                raise SystemExit("Automatic module identity changed")
        receipt["artifact_sha256"] = hashlib.sha256(artifact.read_bytes()).hexdigest()
    print(json.dumps(receipt, sort_keys=True))


if __name__ == "__main__":
    main()
