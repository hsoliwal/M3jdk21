# SPDX-License-Identifier: Apache-2.0
"""Lists every canonical primary composite of CPython's unicodedata: composite<TAB>first<TAB>second (hex).

    python -B gen_compose.py all_compositions.tsv
ComposeFilter.java keeps the pairs java.text.Normalizer (JDK 21, Unicode 15.0) does not compose.
"""
import sys
import unicodedata

rows = []
for cp in range(0x110000):
    if 0xD800 <= cp <= 0xDFFF:
        continue
    d = unicodedata.decomposition(chr(cp))
    if not d or d.startswith("<"):
        continue
    parts = [int(x, 16) for x in d.split()]
    if len(parts) == 2 and unicodedata.normalize("NFC", chr(parts[0]) + chr(parts[1])) == chr(cp):
        rows.append((cp, parts[0], parts[1]))
with open(sys.argv[1], "w", encoding="ascii", newline="\n") as o:
    for cp, a, b in rows:
        o.write("%x\t%x\t%x\n" % (cp, a, b))
print(len(rows))
