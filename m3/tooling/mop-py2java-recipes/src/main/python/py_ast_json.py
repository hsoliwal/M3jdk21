#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Front end of mop-py2java-recipes: CPython's own ``ast`` tree as canonical JSON.

Usage: py_ast_json.py <source.py> <out.pyast.json>

Every node becomes {"_t": <class name>, <field>: <value>, "_lineno": ...}. Constants keep their
exact identity: int -> {"_int": "<decimal>"}, float -> {"_float": repr(x)}, bytes -> {"_bytes": hex},
complex -> {"_complex": repr(x)}, Ellipsis -> {"_ellipsis": true}; str, bool and None map to JSON.
Only the source base name is recorded, so the output is a pure function of the source bytes and the
interpreter's ast format. Output: json.dumps(sort_keys=True, ensure_ascii=True, separators=(",", ":")).
Stdlib only; no execution of the source."""
import ast
import hashlib
import json
import os
import sys

FORMAT = "mop-py2java-ast/1"


def _const(v):
    if v is None or isinstance(v, (bool, str)):
        return v
    if isinstance(v, int):
        return {"_int": str(v)}
    if isinstance(v, float):
        return {"_float": repr(v)}
    if isinstance(v, complex):
        return {"_complex": repr(v)}
    if isinstance(v, bytes):
        return {"_bytes": v.hex()}
    if v is Ellipsis:
        return {"_ellipsis": True}
    raise TypeError("unsupported constant %r" % type(v))


def _node(n):
    if isinstance(n, ast.AST):
        out = {"_t": type(n).__name__}
        for field in n._fields:
            out[field] = _node(getattr(n, field, None))
        for attr in ("lineno", "col_offset", "end_lineno", "end_col_offset"):
            if hasattr(n, attr):
                out["_" + attr] = getattr(n, attr)
        return out
    if isinstance(n, list):
        return [_node(x) for x in n]
    return _const(n)


def dump(raw, name):
    tree = ast.parse(raw, filename=name)
    doc = {
        "format": FORMAT,
        "python": "%d.%d.%d" % sys.version_info[:3],
        "source_name": name,
        "source_sha256": hashlib.sha256(raw).hexdigest(),
        "source_lines": raw.count(b"\n"),
        "module": _node(tree),
    }
    return json.dumps(doc, sort_keys=True, ensure_ascii=True, separators=(",", ":")) + "\n"


def main(argv):
    if len(argv) != 3:
        sys.stderr.write("usage: py_ast_json.py <source.py> <out.pyast.json>\n")
        return 2
    with open(argv[1], "rb") as f:
        raw = f.read()
    text = dump(raw, os.path.basename(argv[1]))
    with open(argv[2], "wb") as f:
        f.write(text.encode("ascii"))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
