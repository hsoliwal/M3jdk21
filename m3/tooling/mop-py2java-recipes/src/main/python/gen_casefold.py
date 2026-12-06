#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Oracle-derived data for rt/PyStr.casefold: every code point whose str.casefold() differs from itself.

Usage: gen_casefold.py <out.tsv>. Output: '#' header (interpreter + UCD version), then
'<hex cp>\t<hex cp> <hex cp>...' rows in code point order, LF line ends, ASCII. Stdlib only."""
import sys
import unicodedata


def main(argv):
    rows = ["# str.casefold() table from CPython %d.%d.%d, unicodedata %s" % (
        sys.version_info[:3] + (unicodedata.unidata_version,))]
    for cp in range(0x110000):
        if 0xD800 <= cp <= 0xDFFF:
            continue
        c = chr(cp)
        f = c.casefold()
        if f != c:
            rows.append("%04X\t%s" % (cp, " ".join("%04X" % ord(x) for x in f)))
    with open(argv[1], "wb") as out:
        out.write(("\n".join(rows) + "\n").encode("ascii"))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
