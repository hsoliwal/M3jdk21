# SPDX-License-Identifier: Apache-2.0
# Probes SQLite FTS5 unicode61 (default options) one code point at a time: text "a" + c + "b".
# Output: cp<TAB>tokens joined by "|" (each token as hex code points separated by spaces).
import sqlite3, sys
con = sqlite3.connect(":memory:")
con.execute("CREATE VIRTUAL TABLE t USING fts5(x, tokenize='unicode61')")
con.execute("CREATE VIRTUAL TABLE v USING fts5vocab(t, 'instance')")
cps = [cp for cp in range(1, 0x110000) if not (0xD800 <= cp <= 0xDFFF)]
con.executemany("INSERT INTO t(rowid, x) VALUES(?, ?)", ((cp, "a" + chr(cp) + "b") for cp in cps))
con.commit()
rows = {}
for term, doc, col, off in con.execute("SELECT term, doc, col, offset FROM v ORDER BY doc, offset"):
    rows.setdefault(doc, []).append(term)
with open(sys.argv[1], "w", encoding="ascii", newline="\n") as o:
    o.write("# sqlite %s fts5 unicode61 probe: cp<TAB>tokens of 'a'+chr(cp)+'b'\n" % sqlite3.sqlite_version)
    for cp in cps:
        toks = rows.get(cp, [])
        o.write("%x\t%s\n" % (cp, "|".join(" ".join("%x" % ord(ch) for ch in t) for t in toks)))
print(len(cps), len(rows))
