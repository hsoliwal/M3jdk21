# SPDX-License-Identifier: Apache-2.0
"""Parity driver (lane T2) for cpu_summary_boundaries.split_by_boundaries(): the view of lane J3's
oracle_driver.py "boundaries" (file read as UTF-8 with errors="replace", json [units, plan] indent 2).

argv: <file> <modes> <preserve_markers:0|1> <return_records:0|1>."""
import json
import sys

import cpu_summary_boundaries as boundaries

if __name__ == "__main__":
    path, modes = sys.argv[1], sys.argv[2]
    with open(path, encoding="utf-8", errors="replace") as f:
        text = f.read()
    units, plan = boundaries.split_by_boundaries(text, modes, preserve_markers=sys.argv[3] == "1",
                                                 return_records=sys.argv[4] == "1")
    sys.stdout.reconfigure(encoding="utf-8")
    print(json.dumps([units, plan], ensure_ascii=False, indent=2))
