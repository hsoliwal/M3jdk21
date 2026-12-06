# SPDX-License-Identifier: Apache-2.0
"""Parity driver (lane T2) for cpu_rag_multidoc_synthesize.synthesize(): stdin JSON spans -> one JSON line.

argv: [min_score [conflict_tol]] (defaults 0.1 0.2, the function's own defaults). Same call shape as lane
P1's RAG_DRIVER. Run by the oracle (cwd tools-cpullm, PYTHONPATH tools-cpullm) and transpiled with the
module for the Java side."""
import json
import sys

from cpu_rag_multidoc_synthesize import synthesize

if __name__ == "__main__":
    spans = json.loads(sys.stdin.read())
    min_score = float(sys.argv[1]) if len(sys.argv) > 1 else 0.1
    conflict_tol = float(sys.argv[2]) if len(sys.argv) > 2 else 0.2
    sys.stdout.reconfigure(encoding="utf-8")
    print(json.dumps(synthesize(spans, min_score=min_score, conflict_tol=conflict_tol),
                     ensure_ascii=False, sort_keys=True))
