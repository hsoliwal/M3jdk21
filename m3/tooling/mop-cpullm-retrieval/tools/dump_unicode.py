# SPDX-License-Identifier: Apache-2.0
import sys, unicodedata
out = sys.argv[1]
with open(out, "w", encoding="ascii", newline="\n") as o:
    o.write("# unidata %s\n" % unicodedata.unidata_version)
    for cp in range(0x110000):
        if 0xD800 <= cp <= 0xDFFF:
            continue
        c = chr(cp)
        n = unicodedata.normalize("NFKC", c)
        f = c.casefold()
        cat = unicodedata.category(c)
        o.write("%x\t%s\t%s\t%s\n" % (cp, cat, " ".join("%x" % ord(x) for x in n) if n != c else "",
                                      " ".join("%x" % ord(x) for x in f) if f != c else ""))
