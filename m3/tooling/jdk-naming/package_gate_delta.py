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


def resolve_tree(revision):
    """Resolve a commit or tree once so that later reads use the same snapshot."""
    return subprocess.check_output(
        ['git', 'rev-parse', '--verify', '--end-of-options', revision + '^{tree}']
    ).decode('ascii').strip()


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('--base-tree', required=True, help='Git commit/tree of target branch')
    parser.add_argument('--head-tree', required=True, help='Git commit/tree of PR merge result')
    parser.add_argument('--baseline', default=str(gate.HERE / 'PACKAGE_BASELINE.tsv'))
    args = parser.parse_args()
    if args.base_tree == args.head_tree:
        parser.error('base and candidate refs must be distinct')
    # The admission baseline is a protected, reviewed contract. Candidate edits to
    # that file cannot silently forgive newly introduced packages or prefixes.
    pinned_path = 'm3/tooling/jdk-naming/PACKAGE_BASELINE.tsv'
    try:
        # Read policy and path inventory from the very same two trees.
        base_tree = resolve_tree(args.base_tree)
        head_tree = resolve_tree(args.head_tree)
        old_bytes = subprocess.check_output(['git', 'cat-file', 'blob', f'{base_tree}:{pinned_path}'])
        head_bytes = subprocess.check_output(['git', 'cat-file', 'blob', f'{head_tree}:{pinned_path}'])
        if old_bytes != head_bytes or old_bytes != Path(args.baseline).read_bytes():
            print('PACKAGE_LAYOUT_DELTA refused: frozen baseline changed; separate approval required')
            return 2
        old_baseline = old_bytes.decode('utf-8')
        base = gate.read_paths(argparse.Namespace(paths=None, tree=base_tree))
        head = gate.read_paths(argparse.Namespace(paths=None, tree=head_tree))
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        print(f'PACKAGE_LAYOUT_DELTA refused: baseline or pathname inventory unavailable: {exc}', file=sys.stderr)
        return 2
    new, existing, resolved = delta(base, head, old_baseline)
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
