# SPDX-License-Identifier: Apache-2.0
"""Parity driver (lane T2) for cpu_bm25_retrieve: one job JSON on stdin
({"chunks", "queries": [{"query", "limit"}], "max_chars"}) -> the index sha256, the tokens of the first
chunk, then per query the ranked hits and the expanded context (compact sorted JSON lines).
Exceptions propagate (exit status 1)."""
import json
import sys

import cpu_bm25_retrieve as bm


def compact(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


if __name__ == "__main__":
    job = json.loads(sys.stdin.read())
    sys.stdout.reconfigure(encoding="utf-8")
    index = bm.build_bm25_index(job["chunks"])
    print(bm.bm25_index_sha256(index))
    if job["chunks"]:
        print(compact(bm.tokenize(job["chunks"][0]["text"])))
    for q in job["queries"]:
        hits = bm.search_bm25(index, q["query"], q.get("limit", 20))
        print(compact(hits))
        print(compact(bm.expand_retrieval_context(job["chunks"], hits, job.get("max_chars", 1000))))
