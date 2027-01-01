#!/usr/bin/env python3
# Copyright 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
"""Self-tests of package_gate.py on synthetic trees: unchanged passes, removals pass, and each kind of sprawl fails."""
import argparse
import os
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import package_gate as g  # noqa: E402

BASE = [
    "m3/search/pom.xml", "m3/search/src/main/java/jdk/m3/search/Kmp.java",
    "m3/arrays/pom.xml", "m3/arrays/src/main/java/jdk/m3/arrays/Ints.java",
    "m3/collections/implementations/a/pom.xml", "m3/collections/implementations/a/src/main/java/jdk/m3/collections/apache/A.java",
    "m3/collections/implementations/b/pom.xml", "m3/collections/implementations/b/src/main/java/jdk/m3/collections/apache/B.java",
    "m3/search/qualification/x/recipe/src/main/java/jdk/m3/search/Copy.java",
    "m3/vendor/third_party/lib-1.0/src/main/java/org/lib/L.java",
    "src/java.base/share/classes/jdk/internal/m3/zip/M3Codec.java",
]
baseline = "\n".join(g.baseline_rows(BASE))
checks = 0


def expect(paths, kinds, label):
    global checks
    bad, _, _ = g.check(paths, baseline)
    got = sorted(row.split("\t")[0] for row in bad)
    assert got == sorted(kinds), f"{label}: {got}"
    checks += 1


expect(BASE, [], "unchanged tree")
expect([p for p in BASE if "/arrays/" not in p], [], "removed module")
expect(BASE + ["m3/search/src/main/java/jdk/m3/search/Bmh.java"], [], "new class in an existing package")
expect(BASE + ["m3/tooling/search/pom.xml", "m3/tooling/search/src/main/java/jdk/m3/tooling/search/S.java"],
       ["NEW_ROOT", "NEW_PACKAGE"], "new module with a new package")
expect(BASE + ["m3/search/src/main/java/jdk/m3/search/sorted/S.java"], ["NEW_PACKAGE"], "new package in an existing root")
expect(BASE + ["m3/tooling/x/pom.xml", "m3/tooling/x/src/main/java/jdk/m3/search/S.java"],
       ["NEW_ROOT", "SPLIT_GROWS"], "existing package split into a new root")
expect(BASE + ["m3/collections/implementations/c/pom.xml",
               "m3/collections/implementations/c/src/main/java/jdk/m3/collections/apache/C.java"],
       ["NEW_ROOT", "SPLIT_GROWS"], "an existing split grows")
expect(BASE + ["m3/vendor/third_party/lib-2.0/src/main/java/org/lib/L.java"], ["NEW_ROOT"], "new vendored version")
expect(BASE + ["m3/arrays/qualification/y/recipe/src/main/java/jdk/m3/zzz/Copy.java"], ["NEW_ROOT"],
       "new evidence copy root (a root, not a product package)")
expect(BASE + ["m3/search/src/main/java/jdk/m3/search/M3Bmh.java"], ["NEW_PREFIXED_TYPE"], "new M3-prefixed type")
expect(BASE + ["test/jdk/jdk/internal/m3/zip/M3CodecTest.java"], ["NEW_PREFIXED_TYPE"], "new prefixed test type")
expect(BASE + ["src/jdk.m3.collections/providers/classes/jdk/m3/collections/guava/base/M3Joiner.java"],
       ["NEW_PREFIXED_TYPE"], "new prefixed type in the provider root of a JDK module")
expect([p for p in BASE if not p.endswith("M3Codec.java")]
       + ["src/java.base/share/classes/jdk/internal/m3/zip/Codec.java"], [], "legacy prefixed type renamed")
expect(BASE + ["src/java.base/share/classes/java/lang/M3StringFacts.java"], [], "M3 prefix outside M3 packages kept")
expect(BASE + ["m3/search/src/main/java/jdk/m3/search/recipe/M3Agent.java"], ["NEW_PACKAGE", "NEW_PREFIXED_TYPE"],
       "prefixed type in a package named like an evidence segment")
expect(BASE + ["m3/search/qualification/x/recipe/src/main/java/jdk/m3/search/M3Copy.java"], [],
       "prefixed type in an evidence copy root")
# Exercise the actual Git plumbing, not only synthetic strings. Git's default
# quotePath setting escapes non-ASCII bytes; those quoted names used to vanish
# from SOURCE and PREFIXED matching. A space is also a legal path component.
with tempfile.TemporaryDirectory() as directory:
    old_cwd = Path.cwd()
    try:
        os.chdir(directory)
        def git(*args):
            subprocess.run(["git", *args], check=True, capture_output=True)
        git("init", "-q")
        git("config", "core.quotePath", "true")
        git("-c", "user.name=Test", "-c", "user.email=test@example.invalid",
            "commit", "-qm", "empty", "--allow-empty")
        args = argparse.Namespace(paths=None, tree="HEAD")
        assert g.read_paths(args) == [], "empty tree has no phantom path"
        checks += 1
        root = "m3/新規 module"
        added = [f"{root}/pom.xml", f"{root}/src/main/java/jdk/m3/newpkg/M3Type.java"]
        for name in added:
            path = Path(name)
            path.parent.mkdir(parents=True, exist_ok=True)
            path.touch()
        git("add", ".")
        git("-c", "user.name=Test", "-c", "user.email=test@example.invalid",
            "commit", "-qm", "unicode root")
        for quote in ("true", "false"):
            git("config", "core.quotePath", quote)
            paths = g.read_paths(args)
            assert sorted(paths) == sorted(added), f"quoted Git paths: {paths!r}"
            bad, kinds, _ = g.check(paths, "")
            assert kinds == {root: "REAL"}, kinds
            assert sorted(row.split("\t")[0] for row in bad) == [
                "NEW_PACKAGE", "NEW_PREFIXED_TYPE", "NEW_ROOT"], bad
            checks += 1
        # Walking from a nested directory must neither omit nor rebase paths.
        for nested in (Path("m3"), Path(root)):
            os.chdir(Path(directory) / nested)
            try:
                observed = g.read_paths(args)
                if observed != paths:
                    raise AssertionError(f"tree scope changed in {nested}: {observed!r}")
                checks += 1
            finally:
                os.chdir(directory)
        # A manifest must preserve the same root, package, and prefix decisions as a Git tree.
        manifest = Path("paths.txt")
        extra = ["123 root/src/main/java/jdk/m3/search/A.java",
                 "m3/vendor/lib name/src/main/java/jdk/m3/vendor/M3Ignored.java",
                 "m3/fixture/copy dir/src/main/java/jdk/m3/copy/M3Ignored.java",
                 " leading and trailing ", "m3/line\u2028separator"]
        expected = added + extra
        args = argparse.Namespace(paths=manifest)
        manifest.write_bytes(("\r\n".join(expected) + "\r\n\r\n").encode())
        assert g.read_paths(args) == expected
        assert g.check(g.read_paths(args), "") == g.check(expected, "")
        checks += 1
        for mode, data in (("size", "".join("123 " + p + "\n" for p in expected)),
                           ("nul", "\0".join(expected) + "\0")):
            args.paths_format = mode
            manifest.write_bytes(data.encode())
            assert g.read_paths(args) == expected, mode
            checks += 1
        for mode, data in (("size", b"not-a-size path"), ("size", b"12 "), ("plain", b"a\0b"),
                           ("nul", b"truncated")):
            args.paths_format = mode
            manifest.write_bytes(data)
            try:
                g.read_paths(args)
            except ValueError:
                checks += 1
            else:
                raise AssertionError(f"accepted malformed {mode} manifest")
    finally:
        os.chdir(old_cwd)
print(f"PACKAGE_LAYOUT_GATE_SELF_TEST checks={checks} PASS")
