#!/usr/bin/env python3
# Copyright 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
"""PACKAGE_LAYOUT_GATE v1: no new package or module-root sprawl in M3jdk21.

The rule (user decision 2026-11-08): new code joins one of the existing packages and module roots; a new package, a
new source root or a package split across more source roots needs the user's approval, given as a reviewed change
to PACKAGE_BASELINE.tsv next to this script.

Source root = the directory before /src/main/java/ of a Java main source. Kinds:
  VENDOR  under m3/vendor/;
  COPY    a path segment names recipe/qualification custody, fixtures, intakes, evidence, tasks, before/after/out
          images, receiving, retained variants, resources, proofs or snapshots (evidence copies, not product);
  REAL    carries its own pom.xml or module-info.java;
  LOOSE   anything else.
Product packages are the packages of REAL and LOOSE roots.

  package_gate.py baseline [--tree REV | --paths FILE]   print the baseline of a tree
  --paths uses one literal UTF-8 path per line. Use --paths-format size for SIZE SPACE PATH
  records, or --paths-format nul for unquoted git ls-files -z output.
  package_gate.py check    [--tree REV | --paths FILE] [--baseline FILE]
check fails (exit 1) on: a source root (any kind) absent from the baseline; a product package absent from the
baseline; a product package declared by more source roots than the baseline allows (SPLIT rows; an unlisted package
allows one); an M3-prefixed type file inside an M3 package absent from the baseline (PREFIXED rows; the
user's 2026-11-08 rule, renamed by rename_types.py). Removals always pass. Prints one row per violation and a summary line."""
import argparse
import collections
import re
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
COPY = re.compile(r"/(recipe-custody|custody|fixtures?|test-fixtures|intakes?|evidence|tasks|before|after|out|inverse|"
                  r"receiving|retained-variants|candidate|qualified|resources|proof|baseline|postimages?|preimages?|"
                  r"donor|donors-src|snapshots?|golden|expected|samples?|qualification|recipes?)/")
SOURCE = re.compile(r"^(.*)/src/main/java/(.+)/([^/]+)\.java$")
# A type file M3<Name>.java inside an M3 package (main, test or JDK module sources), outside copies and vendor.
# A JDK module has its own sources in share/classes and the provider sources it carries in providers/classes.
PREFIXED = re.compile(r"^(?:.*/src/(?:main|test)/java/|src/[^/]+/(?:share|providers)/classes/|test/jdk/)"
                      r"jdk/(?:internal/)?m3/"
                      r"(?:[\w/]*/)?M3[A-Z][A-Za-z0-9]*\.java$")
# The source root of a type file: the copy segments are read above it only, since below it the directories are
# packages (jdk.m3.tooling.recipe.agent, jdk.m3.graphics.resources are product, not evidence).
SOURCE_ROOT = re.compile(r"^(.*?/src/(?:main|test)/java/|src/[^/]+/(?:share|providers)/classes/|test/jdk/)")


def prefixed(paths):
    """Paths of M3-prefixed type files inside M3 packages (the user's 2026-11-08 rule: no product prefix there)."""
    return sorted(p for p in paths if PREFIXED.match(p) and not p.startswith("m3/vendor/")
                  and not COPY.search("/" + SOURCE_ROOT.match(p).group(1)))


def layout(paths):
    """{root: kind}, {product package: set(roots)} of one tree."""
    present = set(paths)
    pkgs = collections.defaultdict(set)
    for p in paths:
        m = SOURCE.match(p)
        if m and m.group(3) not in ("module-info", "package-info"):
            pkgs[m.group(1)].add(m.group(2).replace("/", "."))
    kinds = {}
    for root in pkgs:
        if root.startswith("m3/vendor/"):
            kinds[root] = "VENDOR"
        elif COPY.search("/" + root + "/"):
            kinds[root] = "COPY"
        elif f"{root}/pom.xml" in present or f"{root}/src/main/java/module-info.java" in present:
            kinds[root] = "REAL"
        else:
            kinds[root] = "LOOSE"
    product = collections.defaultdict(set)
    for root, ps in pkgs.items():
        if kinds[root] in ("REAL", "LOOSE"):
            for p in ps:
                product[p].add(root)
    return kinds, product


def read_paths(args):
    if args.paths:
        # A space, including one after leading digits, is a legal part of a path.
        # Do not infer metadata from the spelling of a filename.
        mode = getattr(args, "paths_format", "plain")
        raw = Path(args.paths).read_bytes().decode("utf-8")
        if mode == "nul":
            if raw and not raw.endswith("\0"):
                raise ValueError("expected NUL-terminated paths")
            return [path for path in raw.split("\0") if path]
        if "\0" in raw:
            raise ValueError("NUL in path list, use --paths-format nul")
        paths = []
        for number, line in enumerate(raw.split("\n"), 1):
            line = line.removesuffix("\r")
            if not line.strip():
                continue
            if mode == "size":
                size, _, line = line.partition(" ")
                if not re.fullmatch(r"[0-9]+", size) or not line:
                    raise ValueError(f"expected SIZE SPACE PATH at line {number}")
            paths.append(line)
        return paths
    # -z disables Git's C-style path quoting and preserves literal path boundaries.
    # The contract covers the whole selected tree, even when called from a subdirectory.
    out = subprocess.run(["git", "ls-tree", "--full-tree", "-r", "-z", "--name-only", args.tree],
                         capture_output=True, check=True)
    return [p for p in out.stdout.decode("utf-8").split("\0") if p]


def baseline_rows(paths):
    kinds, product = layout(paths)
    rows = [f"ROOT\t{r}\t{kinds[r]}" for r in sorted(kinds)]
    rows += [f"PACKAGE\t{p}" for p in sorted(product)]
    rows += [f"SPLIT\t{p}\t{len(rs)}" for p, rs in sorted(product.items()) if len(rs) > 1]
    rows += [f"PREFIXED\t{p}" for p in prefixed(paths)]
    return rows


def check(paths, baseline):
    roots, packages, split, legacy = set(), set(), {}, set()
    for line in baseline.splitlines():
        cols = line.split("\t")
        if cols[0] == "ROOT":
            roots.add(cols[1])
        elif cols[0] == "PACKAGE":
            packages.add(cols[1])
        elif cols[0] == "SPLIT":
            split[cols[1]] = int(cols[2])
        elif cols[0] == "PREFIXED":
            legacy.add(cols[1])
    kinds, product = layout(paths)
    bad = [f"NEW_ROOT\t{r}\t{kinds[r]}" for r in sorted(kinds) if r not in roots]
    bad += [f"NEW_PACKAGE\t{p}\t{' '.join(sorted(product[p]))}" for p in sorted(product) if p not in packages]
    bad += [f"SPLIT_GROWS\t{p}\t{len(rs)}>{split.get(p, 1)}\t{' '.join(sorted(rs))}"
            for p, rs in sorted(product.items()) if len(rs) > split.get(p, 1)]
    bad += [f"NEW_PREFIXED_TYPE\t{p}" for p in prefixed(paths) if p not in legacy]
    return bad, kinds, product


def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("mode", choices=("baseline", "check"))
    ap.add_argument("--tree", default="HEAD")
    ap.add_argument("--paths", help="UTF-8 manifest of literal paths, one per line by default")
    ap.add_argument("--paths-format", choices=("plain", "size", "nul"),
                    help="plain paths, size-prefixed records, or git ls-files -z output")
    ap.add_argument("--baseline", default=str(HERE / "PACKAGE_BASELINE.tsv"))
    args = ap.parse_args()
    if args.paths_format and not args.paths:
        ap.error("--paths-format requires --paths")
    try:
        paths = read_paths(args)
    except ValueError as error:
        ap.error(str(error))
    if args.mode == "baseline":
        print("\n".join(baseline_rows(paths)))
        return 0
    bad, kinds, product = check(paths, Path(args.baseline).read_text(encoding="utf-8"))
    for row in bad:
        print(row)
    counts = collections.Counter(kinds.values())
    print(f"PACKAGE_LAYOUT_GATE violations={len(bad)} roots={len(kinds)} real={counts['REAL']} loose={counts['LOOSE']} "
          f"copy={counts['COPY']} vendor={counts['VENDOR']} product_packages={len(product)} "
          f"split_packages={sum(1 for rs in product.values() if len(rs) > 1)}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
