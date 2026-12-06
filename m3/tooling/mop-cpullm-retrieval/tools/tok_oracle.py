# SPDX-License-Identifier: Apache-2.0
import os, sys
sys.path.insert(0, os.getcwd())
import cpu_bm25_retrieve as m
def enc(toks):
    return "|".join(" ".join("%x" % ord(ch) for ch in t) for t in toks)
with open(sys.argv[1], "w", encoding="ascii", newline="\n") as o:
    for cp in range(0x110000):
        if 0xD800 <= cp <= 0xDFFF:
            continue
        c = chr(cp)
        o.write("%x\t%s\t%s\t%s\n" % (cp, enc(m.tokenize(c)), enc(m.tokenize(c + "a")), enc(m.tokenize(c + c))))
