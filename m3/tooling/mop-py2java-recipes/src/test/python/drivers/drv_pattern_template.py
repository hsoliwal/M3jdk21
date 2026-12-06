# SPDX-License-Identifier: Apache-2.0
"""Parity driver (lane T2) for cpu_pattern_template_compile.compile_template(): one lane-P2 job JSON on
stdin ({"template", "bindings", "config"}) -> the record as compact JSON (the fields of
dataclasses.asdict, tuple as list) and repr(record), or "ERROR<TAB>TemplateError<TAB>message" for a
rejected template. Other exceptions propagate (exit status 1)."""
import json
import sys

from cpu_pattern_template_compile import TemplateError, compile_template


def compact(value):
    return json.dumps(value, ensure_ascii=False, separators=(",", ":"))


if __name__ == "__main__":
    job = json.loads(sys.stdin.read())
    sys.stdout.reconfigure(encoding="utf-8")
    try:
        rec = compile_template(job["template"], job["bindings"], job["config"])
    except TemplateError as e:
        print(f"ERROR\t{type(e).__name__}\t{e}")
        sys.exit(0)
    print(compact({"pattern_id": rec.pattern_id, "version": rec.version, "plan_hash": rec.plan_hash,
                   "topo_order": list(rec.topo_order), "node_keys": rec.node_keys}))
    print(repr(rec))
