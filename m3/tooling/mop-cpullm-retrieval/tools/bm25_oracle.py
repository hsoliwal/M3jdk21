# SPDX-License-Identifier: Apache-2.0
"""Parity oracle driver for the Java port of cpu_bm25_retrieve.py.

Run from the owner's folder (the module is imported from the current directory, never modified):
    cd <tools-cpullm> && python -B <this file> CASES.json OUT.jsonl
Writes one canonical JSON line per case, the same structure as RetrievalCli bm25-parity.
"""
import json
import os
import sys

sys.path.insert(0, os.getcwd())
import cpu_bm25_retrieve as m  # noqa: E402


def canon(v):
    return json.dumps(v, ensure_ascii=False, sort_keys=True, separators=(",", ":"), allow_nan=False)


def err(e):
    return "%s: %s" % (type(e).__name__, e)


def run_case(case):
    out = {"id": case["id"]}
    index = None
    try:
        index = m.build_bm25_index(case["chunks"])
        out["build"] = {"index": index, "index_sha256": m.bm25_index_sha256(index)}
    except Exception as e:  # noqa: BLE001 - parity records the owner's exception text
        out["build"] = {"error": err(e)}
    out["search"] = []
    results = []
    for s in case.get("searches", []):
        if index is None:
            break
        try:
            res = m.search_bm25(index, s["query"], s["limit"]) if "limit" in s else m.search_bm25(index, s["query"])
            out["search"].append({"results": res})
            results.append(res)
        except Exception as e:  # noqa: BLE001
            out["search"].append({"error": err(e)})
            results.append([])
    out["expand"] = []
    for x in case.get("expand", []):
        try:
            if "hits" in x:
                hits = x["hits"]
            else:
                hits = results[x["from_search"]] if len(results) > x["from_search"] else []
            out["expand"].append({"chunks": m.expand_retrieval_context(case["chunks"], hits, x["max_chars"])})
        except Exception as e:  # noqa: BLE001
            out["expand"].append({"error": err(e)})
    return out


def main():
    with open(sys.argv[1], encoding="utf-8") as f:
        cases = json.load(f)
    with open(sys.argv[2], "wb") as o:
        for case in cases:
            o.write((canon(run_case(case)) + "\n").encode("utf-8"))


if __name__ == "__main__":
    main()
