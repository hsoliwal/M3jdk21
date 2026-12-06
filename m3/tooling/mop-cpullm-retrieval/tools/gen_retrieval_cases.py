# SPDX-License-Identifier: Apache-2.0
"""Deterministic parity fixtures for cpullm_retrieval.sqlite_search (edge cases + real-text cases).

    python -B gen_retrieval_cases.py SOURCE_DIR OUT.json
Records follow cpullm_next._create_index's input contract; derived rows come from a tree of summary nodes.
"""
import hashlib
import json
import os
import re
import sys


def pick(seed, n):
    return int(hashlib.sha256(seed.encode("utf-8")).hexdigest(), 16) % n if n else 0


def rec(uid, path, kind, text, start, line, raw=None):
    r = {"unit_id": uid, "path": path, "kind": kind, "text": text, "start_line": line, "end_line": line + text.count("\n"),
         "source_sha256": hashlib.sha256(path.encode("utf-8")).hexdigest()}
    if raw is not None:
        r["raw_text"] = raw
        r["byte_start"] = start
        r["byte_end"] = start + len(raw.encode("utf-8"))
    else:
        r["byte_start"] = start
        r["byte_end"] = start + len(text.encode("utf-8"))
    return r


BASE = [
    rec("u-a1", "docs/alpha.md", "paragraph", "CpuLLM retrieval ranks units with FTS5 bm25.", 0, 1,
        raw="  CpuLLM retrieval ranks units with FTS5 bm25.\n"),
    rec("u-a2", "docs/alpha.md", "heading", "Query compilation", 60, 3, raw="Query compilation"),
    rec("u-b1", "src/cpullm_next.py", "python_lsem_chunk", "def build_repository(root, state_dir):\n    return parseQueryTerms(root)", 0, 10),
    rec("u-b2", "src/cpullm_next.py", "python_lsem_chunk", "class QueryCompiler:\n    backend = 'stdlib'  # cpullm.nlp", 120, 20),
    rec("u-c1", "src/Retrieval.java", "java_lsem_chunk", "public final class Retrieval { int topK = 24; String dbPath; }", 0, 1),
    rec("u-c2", "src/Retrieval.java", "java_lsem_chunk", "café naïve résumé 漢字 retrieval retrieval", 80, 5),
    rec("u-d1", "notes/x.txt", "record", "The quick brown fox -- jumps over the lazy dog. Retrieval again!", 0, 1),
]
TREE = {"source": {"sha256": "0" * 64}, "nodes": {
    "node-1": {"kind": "section", "source_spans": [{"path": "docs/alpha.md"}], "capsule": "Summary: bm25 retrieval of units"},
    "node-2": {"kind": "root", "source_spans": [{"path": "docs/alpha.md"}, {"path": "src/Retrieval.java"}],
               "capsule": "Root capsule mentions retrieval and query compilation"},
    "node-3": {"kind": "leaf", "source_spans": [{"path": "notes/x.txt"}], "capsule": "leaf rows are skipped"}}}


def edge_cases():
    q = ["retrieval", "bm25 FTS5", "parseQueryTerms build_repository", "cpullm.nlp backend", "QueryCompiler",
         "the and of", "", "!!!", "-- fox", "café naive resume", "topK dbPath", "Retrieval.java", "$$ :: //",
         "docs/alpha.md", "ranks units", "漢字"]
    searches = [{"query": x} for x in q]
    searches += [{"query": "retrieval", "include_derived": True}, {"query": "retrieval", "top": 2},
                 {"query": "retrieval", "top": 0}, {"query": "retrieval", "top": -3},
                 {"query": "retrieval", "nlp_backend": "stdlib"}, {"query": "Query compilation", "nlp_backend": "opennlp"},
                 {"query": "retrieval", "nlp_backend": " STDLIB "}, {"query": "retrieval", "nlp_backend": "nltk"},
                 {"query": "retrieval", "nlp_backend": "bogus"}, {"query": "retrieval", "db": "missing.sqlite"},
                 {"query": "Sentence one. Sentence two!\n\nThird  line?  retrieval", "include_derived": True},
                 {"query": "summary capsule", "include_derived": True}, {"query": "summary capsule"}]
    return [{"id": "e01-base", "status": True, "records": BASE, "tree": TREE, "searches": searches},
            {"id": "e02-no-tree", "records": BASE[:4], "searches": [{"query": "retrieval bm25"}, {"query": "query"}]}]


WORD = re.compile(r"[A-Za-z][A-Za-z0-9_]{2,}")


def paragraphs(src):
    out = []
    for f in sorted(x for x in os.listdir(src) if os.path.isfile(os.path.join(src, x))):
        text = open(os.path.join(src, f), encoding="utf-8", errors="replace").read().replace("\r\n", "\n")
        pos = 0
        for i, p in enumerate(re.split(r"\n\s*\n", text)):
            if p.strip():
                out.append((f, i, p.strip()[:1500], pos))
            pos += len(p.encode("utf-8")) + 2
    return out


def real_cases(src):
    paras = paragraphs(src)
    cases = []
    for k in range(30):
        size = 5 + pick("rs%d" % k, 120)
        start = pick("rst%d" % k, max(1, len(paras) - size))
        sel = paras[start:start + size]
        records = [rec("%s#%d" % (f, i), f, "record" if pick("kind%d%d" % (k, i), 3) else "code_chunk", p, pos, i + 1)
                   for f, i, p, pos in sel]
        nodes = {}
        for j in range(pick("nodes%d" % k, 4)):
            f, i, p, pos = sel[pick("n%d-%d" % (k, j), len(sel))]
            nodes["node-%d-%d" % (k, j)] = {"kind": "section", "source_spans": [{"path": f}], "capsule": p[:200]}
        searches = []
        for s in range(6):
            f, i, p, pos = sel[pick("q%d-%d" % (k, s), len(sel))]
            words = WORD.findall(p)
            if words:
                j = pick("w%d-%d" % (k, s), len(words))
                query = " ".join(words[j:j + 1 + s % 3])
            else:
                query = f
            searches.append({"query": query, "top": 1 + pick("t%d-%d" % (k, s), 30), "include_derived": s % 2 == 1})
        cases.append({"id": "r%02d-real" % (k + 1), "records": records,
                      "tree": {"source": {"sha256": "1" * 64}, "nodes": nodes}, "searches": searches})
    return cases


def main():
    cases = edge_cases() + real_cases(sys.argv[1])
    with open(sys.argv[2], "w", encoding="utf-8", newline="\n") as o:
        json.dump(cases, o, ensure_ascii=False, sort_keys=True, indent=1)
        o.write("\n")
    print("cases=%d searches=%d" % (len(cases), sum(len(c["searches"]) for c in cases)))


if __name__ == "__main__":
    main()
