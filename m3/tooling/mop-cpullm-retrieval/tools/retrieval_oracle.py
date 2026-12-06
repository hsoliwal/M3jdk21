# SPDX-License-Identifier: Apache-2.0
"""Parity oracle driver for the Java port of cpullm_retrieval.sqlite_search (CpuLLM Next runtime).

Run from the owner's runtime folder (modules imported from the current directory, never modified):
    cd <SYNEXIA_CPULLM_*/runtime> && python -B <this file> CASES.json DB_DIR OUT.jsonl
For each case the owner's cpullm_next._create_index writes DB_DIR/<id>.sqlite; every search is the owner's
sqlite_search on it. One canonical JSON line per case (same structure as RetrievalCli retrieval-parity).
"""
import json
import os
import sys
from pathlib import Path

sys.path.insert(0, os.getcwd())
import cpullm_next  # noqa: E402
import cpullm_nlp  # noqa: E402
import cpullm_retrieval  # noqa: E402


def canon(v):
    return json.dumps(v, ensure_ascii=False, sort_keys=True, separators=(",", ":"), allow_nan=False)


def err(e):
    return "%s: %s" % (type(e).__name__, e)


def run_case(case, db_dir):
    out = {"id": case["id"]}
    if case.get("status"):
        out["nlp_status"] = cpullm_nlp.status()
        out["retrieval_status"] = cpullm_retrieval.status()
    db = db_dir / (case["id"] + ".sqlite")
    try:
        out["create"] = cpullm_next._create_index(db, case["records"], case.get("tree", {}))
    except Exception as e:  # noqa: BLE001
        out["create"] = {"error": err(e)}
    out["search"] = []
    for s in case.get("searches", []):
        target = db_dir / s["db"] if "db" in s else db
        try:
            r = cpullm_retrieval.sqlite_search(target, s["query"], top=s.get("top", 24),
                                               include_derived=s.get("include_derived", False),
                                               nlp_backend=s.get("nlp_backend", "auto"))
            out["search"].append({"receipt": r})
        except Exception as e:  # noqa: BLE001
            out["search"].append({"error": err(e)})
    return out


def main():
    cases = json.load(open(sys.argv[1], encoding="utf-8"))
    db_dir = Path(sys.argv[2]).resolve()
    db_dir.mkdir(parents=True, exist_ok=True)
    with open(sys.argv[3], "wb") as o:
        for case in cases:
            o.write((canon(run_case(case, db_dir)) + "\n").encode("utf-8"))


if __name__ == "__main__":
    main()
