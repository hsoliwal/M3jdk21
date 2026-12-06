# SPDX-License-Identifier: Apache-2.0
"""Parity driver (lane T2) for cpu_pattern_synthesis_compile: one lane-P2 job JSON on stdin
({"spec", "catalog", "roots"}) -> two compact JSON lines: synthesize() plan, then
{"leaf_atoms", "min_cover_all"} (lane P2's oracle surface). Exceptions propagate (exit status 1)."""
import json
import sys

import cpu_pattern_catalog
import cpu_pattern_synthesis_compile as syn


def compact(value):
    return json.dumps(value, ensure_ascii=False, separators=(",", ":"))


if __name__ == "__main__":
    job = json.loads(sys.stdin.read())
    cpu_pattern_catalog.set_catalog(job["catalog"])
    roots = job.get("roots", [])
    sys.stdout.reconfigure(encoding="utf-8")
    plan = syn.synthesize(job["spec"], roots)
    leaf_atoms = syn.leaf_atom_map(roots)
    provided = set().union(*leaf_atoms.values()) if leaf_atoms else set()
    extra = {"leaf_atoms": {k: sorted(v) for k, v in leaf_atoms.items()},
             "min_cover_all": syn._min_cover(provided, leaf_atoms)}
    print(compact(plan))
    print(compact(extra))
