#!/usr/bin/env python3
# Copyright 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
"""Compare candidate and base against one frozen package baseline, refusing new violations.

This is a pull-request admission gate, NOT a replacement for a full release
certification gate. Preexisting violations remain visible and still fail the
original package_gate.py check in direct/release mode.
"""
import argparse
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import package_gate as gate


def delta(base_paths, candidate_paths, pinned_baseline):
    """Return (introduced, preexisting, resolved) exact violations under one policy."""
    prior, _, _ = gate.check(base_paths, pinned_baseline)
    current, _, _ = gate.check(candidate_paths, pinned_baseline)
    prior_set = set(prior)
    current_set = set(current)
    return (sorted(current_set - prior_set), sorted(current_set & prior_set),
            sorted(prior_set - current_set))


def tree_id(ref):
    """Resolve each commit or tree once for policy and path reads."""
    return subprocess.check_output(
        ['git', 'rev-parse', '--verify', '--end-of-options', ref + '^{tree}'],
        stderr=subprocess.PIPE, text=True).strip()


def baseline_blob(tree):
    """Read the frozen policy from the requested tree, independent of checkout."""
    return subprocess.check_output(
        ['git', 'cat-file', 'blob', tree + ':m3/tooling/jdk-naming/PACKAGE_BASELINE.tsv'],
        stderr=subprocess.PIPE)


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('--base-tree', required=True, help='Git commit/tree of target branch')
    parser.add_argument('--head-tree', required=True, help='Git commit/tree of PR merge result')
    parser.add_argument('--baseline', default=str(gate.HERE / 'PACKAGE_BASELINE.tsv'),
                        help='local baseline file, required to match both tree blobs byte for byte')
    args = parser.parse_args()
    if args.base_tree == args.head_tree:
        parser.error('base and candidate refs must be distinct')
    # The admission baseline is a protected, reviewed contract. Candidate edits to
    # that file cannot silently forgive newly introduced packages or prefixes.
    try:
        base_tree = tree_id(args.base_tree)
        head_tree = tree_id(args.head_tree)
        frozen = baseline_blob(base_tree)
        candidate = baseline_blob(head_tree)
        local = Path(args.baseline).read_bytes()
    except (OSError, subprocess.CalledProcessError):
        print('PACKAGE_LAYOUT_DELTA refused: cannot read both trees and local baseline')
        return 2
    if frozen != candidate or frozen != local:
        print('PACKAGE_LAYOUT_DELTA refused: frozen baseline changed; separate approval required')
        return 2
    try:
        policy = frozen.decode('utf-8')
    except UnicodeDecodeError:
        print('PACKAGE_LAYOUT_DELTA refused: baseline must be UTF-8')
        return 2
    base = gate.read_paths(argparse.Namespace(paths=None, tree=base_tree))
    head = gate.read_paths(argparse.Namespace(paths=None, tree=head_tree))
    new, existing, resolved = delta(base, head, policy)
    for row in new:
        print('INTRODUCED\t' + row)
    for row in existing:
        print('PREEXISTING\t' + row)
    for row in resolved:
        print('RESOLVED\t' + row)
    print(f'PACKAGE_LAYOUT_DELTA introduced={len(new)} preexisting={len(existing)} '
          f'resolved={len(resolved)} full_release_gate_required=1')
    return 1 if new else 0


if __name__ == '__main__':
    raise SystemExit(main())
