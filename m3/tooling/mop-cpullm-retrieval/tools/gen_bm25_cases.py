# SPDX-License-Identifier: Apache-2.0
"""Deterministic parity fixtures for cpu_bm25_retrieve (edge cases + real-text cases).

    python -B gen_bm25_cases.py SOURCE_DIR OUT.json
SOURCE_DIR: a folder of the owner's text/code (the tools-cpullm snapshot); every file is read as text.
Selection uses sha256 of fixed seeds, never `random`, so the fixture bytes are reproducible.
"""
import hashlib
import json
import os
import re
import sys


def pick(seed, n):
    return int(hashlib.sha256(seed.encode("utf-8")).hexdigest(), 16) % n if n else 0


def chunk(cid, doc, ordinal, text, section=("S",), keyphrases=(), entities=()):
    return {"chunk_id": cid, "document_id": doc, "ordinal": ordinal, "section_path": list(section),
            "text": text, "keyphrases": list(keyphrases), "entities": list(entities)}


BASE = [
    chunk("a1", "doc-a", 0, "The quick brown fox jumps over the lazy dog.", ["Intro"], ["fox"], ["Fox"]),
    chunk("a2", "doc-a", 1, "A lazy dog sleeps while the quick fox runs away.", ["Intro"], [], ["Dog"]),
    chunk("a3", "doc-a", 2, "Brown bears and brown foxes share 3 dens in 2024.", ["Body", "Bears"], ["bears"], []),
    chunk("b1", "doc-b", 0, "Retrieval with BM25 ranks chunks by term frequency.", ["Retrieval"], ["bm25"], ["BM25"]),
    chunk("b2", "doc-b", 1, "Quick retrieval needs an index; the index stores postings.", ["Retrieval"], ["index"], []),
]


def edge_cases():
    c = []
    c.append({"id": "e01-basic", "chunks": BASE, "searches": [
        {"query": "quick brown fox", "limit": 5}, {"query": "lazy dog"}, {"query": "index postings", "limit": 3}],
        "expand": [{"from_search": 0, "max_chars": 120}, {"from_search": 1, "max_chars": 1000}]})
    c.append({"id": "e02-empty-corpus", "chunks": [], "searches": [{"query": "anything", "limit": 3}],
              "expand": [{"hits": [], "max_chars": 10}]})
    c.append({"id": "e03-chunks-not-list", "chunks": {"chunk_id": "x"}, "searches": [{"query": "x"}]})
    c.append({"id": "e04-chunk-not-mapping", "chunks": [BASE[0], "nope"]})
    c.append({"id": "e05-missing-fields", "chunks": [{"chunk_id": "x", "text": "t"}]})
    c.append({"id": "e06-ordinal-bool", "chunks": [dict(BASE[0], ordinal=True)]})
    c.append({"id": "e07-ordinal-negative", "chunks": [dict(BASE[0], ordinal=-1)]})
    c.append({"id": "e08-ordinal-float", "chunks": [dict(BASE[0], ordinal=1.0)]})
    c.append({"id": "e09-chunk-id-empty", "chunks": [dict(BASE[0], chunk_id="")]})
    c.append({"id": "e10-document-id-int", "chunks": [dict(BASE[0], document_id=7)]})
    c.append({"id": "e11-section-not-list", "chunks": [dict(BASE[0], section_path="Intro")]})
    c.append({"id": "e12-keyphrase-item", "chunks": [dict(BASE[0], keyphrases=["ok", 3])]})
    c.append({"id": "e13-duplicate-id", "chunks": [BASE[0], dict(BASE[1], chunk_id="a1")]})
    uni = [
        chunk("u1", "uni", 0, "ﬁnancial ＡＢＣ１２３ Ⅻ x² Straße", ["Uni"]),
        chunk("u2", "uni", 1, "ΣΑΣ σας İstanbul café café", ["Uni"]),
        chunk("u3", "uni", 2, "漢字検索 ١٢٣ हिन्दी \U0001F600 7 a b",
              ["Uni", "Été"], ["①②"], ["\U0001D518\U0001D52B\U0001D526"]),
        chunk("u4", "uni", 3, "\U0001D518\U0001D52B\U0001D526\U0001D520\U0001D52C\U0001D521\U0001D522 math letters", ["Uni"]),
    ]
    c.append({"id": "e14-unicode", "chunks": uni, "searches": [
        {"query": "FINANCIAL abc123", "limit": 4}, {"query": "strasse σασ", "limit": 4},
        {"query": "i̇stanbul café", "limit": 4}, {"query": "漢字検索 123", "limit": 4},
        {"query": "unicode été", "limit": 4}, {"query": "7 ①", "limit": 4}]})
    c.append({"id": "e15-metadata-only", "chunks": BASE, "searches": [
        {"query": "bears", "limit": 5}, {"query": "intro retrieval", "limit": 5}, {"query": "Fox BM25", "limit": 2}]})
    c.append({"id": "e16-repeated-terms", "chunks": BASE, "searches": [
        {"query": "fox fox fox fox fox", "limit": 5}, {"query": "brown brown fox", "limit": 5}]})
    c.append({"id": "e17-limits", "chunks": BASE, "searches": [
        {"query": "fox", "limit": 0}, {"query": "fox", "limit": -1}, {"query": "fox", "limit": True},
        {"query": "fox", "limit": 2.0}, {"query": "fox", "limit": 99999999999999999999999}]})
    c.append({"id": "e18-query-types", "chunks": BASE, "searches": [
        {"query": 42}, {"query": ""}, {"query": "!!! ... ???"}, {"query": "a"}, {"query": "zzzz-not-present", "limit": 3}]})
    c.append({"id": "e19-zero-fill", "chunks": BASE, "searches": [{"query": "postings", "limit": 10}]})
    prox = [
        chunk("p1", "prox", 0, "alpha beta gamma delta", ["P"]),
        chunk("p2", "prox", 1, "alpha x x x beta y y gamma", ["P"]),
        chunk("p3", "prox", 2, "gamma q beta q alpha", ["P"]),
        chunk("p4", "prox", 3, "alpha 1 2 3 4 5 6 7 8 9 beta 1 2 3 4 5 6 7 8 9 gamma", ["P"]),
        chunk("p5", "prox", 4, "beta alpha gamma beta", ["P"]),
    ]
    c.append({"id": "e20-proximity", "chunks": prox, "searches": [
        {"query": "alpha beta gamma", "limit": 5}, {"query": "gamma beta alpha", "limit": 5},
        {"query": "beta alpha", "limit": 5}, {"query": "alpha gamma", "limit": 5}]})
    c.append({"id": "e21-expand-edges", "chunks": BASE, "expand": [
        {"hits": [{"chunk_id": "a2"}], "max_chars": 0}, {"hits": [{"chunk_id": "a2"}], "max_chars": 60},
        {"hits": [{"chunk_id": "a2"}, {"chunk_id": "b1"}], "max_chars": 500}, {"hits": [{"chunk_id": "zz"}], "max_chars": 50},
        {"hits": "a1", "max_chars": 50}, {"hits": ["a1"], "max_chars": 50}, {"hits": [{"id": "a1"}], "max_chars": 50},
        {"hits": [{"chunk_id": "a1"}], "max_chars": -5}, {"hits": [{"chunk_id": "a1"}], "max_chars": True},
        {"hits": [], "max_chars": 10}, {"hits": [{"chunk_id": ""}], "max_chars": 10}]})
    big = [dict(BASE[0], ordinal=2 ** 70, chunk_id="big1"), dict(BASE[1], ordinal=2 ** 64 + 1, chunk_id="big2")]
    c.append({"id": "e22-big-ordinals", "chunks": big, "searches": [{"query": "lazy", "limit": 3}]})
    ties = [chunk("t%d" % i, "doc-%s" % "cba"[i % 3], i // 3, "same words here", ["T"]) for i in range(7)]
    c.append({"id": "e23-ties", "chunks": ties, "searches": [{"query": "same words", "limit": 7}],
              "expand": [{"from_search": 0, "max_chars": 40}]})
    order = [chunk("￿", "d", 0, "order test one"), chunk("\U00010000", "d", 0, "order test two"),
             chunk("z", "\U00010001", 0, "order test three"), chunk("y", "￮", 0, "order test four")]
    c.append({"id": "e24-codepoint-order", "chunks": order, "searches": [{"query": "order test", "limit": 4}]})
    c.append({"id": "e25-input-order", "chunks": list(reversed(BASE)), "searches": [{"query": "quick brown fox", "limit": 5}]})
    return c


WORD = re.compile(r"[A-Za-z][A-Za-z0-9_]{2,}")


def paragraphs(src):
    files = sorted(f for f in os.listdir(src) if os.path.isfile(os.path.join(src, f)))
    paras = []
    for f in files:
        with open(os.path.join(src, f), encoding="utf-8", errors="replace") as h:
            text = h.read().replace("\r\n", "\n")
        heading = f
        for i, p in enumerate(re.split(r"\n\s*\n", text)):
            p = p.strip()
            if not p:
                continue
            m = re.match(r"(?:#+\s*|def\s+|class\s+)([A-Za-z_][\w ]{0,40})", p)
            if m:
                heading = m.group(1).strip()
            words = WORD.findall(p)
            freq = {}
            for w in words:
                freq[w.lower()] = freq.get(w.lower(), 0) + 1
            keys = sorted(freq, key=lambda k: (-freq[k], k))[:3]
            ents = sorted({w for w in words if w[0].isupper() and any(ch.islower() for ch in w[1:])})[:4]
            paras.append((f, i, p[:1500], heading, keys, ents, words))
    return paras


def real_cases(src):
    paras = paragraphs(src)
    cases = []
    for k in range(24):
        size = 6 + pick("size%d" % k, 40)
        start = pick("start%d" % k, max(1, len(paras) - size))
        sel = paras[start:start + size]
        chunks = [chunk("%s#%d" % (f, i), f, i, p, [f, h], keys, ents) for f, i, p, h, keys, ents, _ in sel]
        searches = []
        for q in range(4):
            f, i, p, h, keys, ents, words = sel[pick("q%d-%d" % (k, q), len(sel))]
            if len(words) >= 3:
                j = pick("w%d-%d" % (k, q), len(words) - 2)
                phrase = words[j:j + 2 + (q % 2)]
                query = " ".join(reversed(phrase)) if q == 3 else " ".join(phrase)
            else:
                query = h
            searches.append({"query": query, "limit": 1 + pick("l%d-%d" % (k, q), 12)})
        expand = [{"from_search": 0, "max_chars": 200 + pick("e%d" % k, 3000)}, {"from_search": 2, "max_chars": 0}]
        cases.append({"id": "r%02d-real" % (k + 1), "chunks": chunks, "searches": searches, "expand": expand})
    return cases


def large_cases(src):
    paras = paragraphs(src)
    cases = []
    for k in range(12):
        size = 150 + pick("lsize%d" % k, 550)
        start = pick("lstart%d" % k, max(1, len(paras) - size))
        sel = paras[start:start + size]
        chunks = [chunk("%s#%d" % (f, i), f, i, p, [f, h], keys, ents) for f, i, p, h, keys, ents, _ in sel]
        searches = []
        for q in range(8):
            f, i, p, h, keys, ents, words = sel[pick("lq%d-%d" % (k, q), len(sel))]
            n = 1 + q % 4
            j = pick("lw%d-%d" % (k, q), max(1, len(words) - n))
            query = " ".join(words[j:j + n]) if words else h
            searches.append({"query": query, "limit": 5 + pick("ll%d-%d" % (k, q), 40)})
        cases.append({"id": "L%02d-large" % (k + 1), "chunks": chunks, "searches": searches,
                      "expand": [{"from_search": 1, "max_chars": 4000}]})
    return cases


def main():
    cases = edge_cases() + real_cases(sys.argv[1]) + large_cases(sys.argv[1])
    with open(sys.argv[2], "w", encoding="utf-8", newline="\n") as o:
        json.dump(cases, o, ensure_ascii=False, sort_keys=True, indent=1)
        o.write("\n")
    print("cases=%d" % len(cases))


if __name__ == "__main__":
    main()
