#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
"""Reseal after the JDK naming rename (recipe JDK_NAMING_RESEAL).

The rename changes the bytes and paths of files that custody manifests, verifier constants and receipts pin by sha256,
git blob id or repository path (CI on the first rename: "source custody mismatch", "installed source mismatch",
"receiver source drift"). This stage carries every pin to the file's new value.

It is a graph pass, not rounds (rounds cost one full scan per level of a custody chain and the chains are deeper
than 8): one scan hashes every blob of the renamed tree into a digest index (a base digest of renamed bytes names the
renamed blob); a second scan records which blob pins which; the blobs that must change (a stale pin, a moved path, or
a pin on a blob that changes) are resealed in dependency order, so a receipt is resealed after the manifest it pins.
Consistent records cannot form a pin cycle (a record exists before its hash is pinned), so a cycle means a corrupted
record; it cannot be sealed by content hashes: its members are resealed with the values known so far and reported
(CYCLE). The first version of this stage carried pins in rounds and stopped at 8: hash-chained history resources
(each entry pins the previous one) are deeper than that (RECIPE_MEMORY: RESEAL_DEPTH).
RENAME_RESEAL.tsv records every carried value (kind before after), so an old digest in history stays traceable: the
ledger is the lineage, the manifests are live pins. Not carried, and reported instead of guessed: an old digest that
still names bytes in the tree while its renamed copy moved on (AMBIGUOUS), and composite digests over sets of files,
whose owners recompute them.
With --ref the passes repeat until one changes nothing and are squashed into one commit: a digest is ambiguous only
on a tree the reseal no longer changes (a kept copy resealed to the renamed bytes resolves its ambiguity).
JSON identity objects also carry their integer `bytes` field with their sha256/gitBlob pins. A carried tuple's hashes
must name one unambiguous indexed blob; the count must be its current raw byte length or a length from an
exact base -> renamed pair. This admits an original count whose hashes were already resealed, without accepting
arbitrary wrong counts or guessing at external identities. Only the numeric token changes, preserving JSON layout,
UTF-8 and line endings. BYTES ledger rows bind the count to its record blob, character offset and target blob.
An ambiguous tuple is preserved only when every supplied hash is ambiguous, all name the same exact before/current
raw blob, and its count matches that blob. A mixed or inconsistent identity is refused before any pin can move.
CLI: python -I reseal.py --base BASE --tree REV [--ref REF] [--message TEXT]
"""
from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import re
import subprocess
import sys
from collections import defaultdict
from pathlib import Path

SPEC = importlib.util.spec_from_file_location("jdk_naming", Path(__file__).with_name("jdk_naming.py"))
jn = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(jn)

LEDGER = "m3/tooling/jdk-naming/RENAME_RESEAL.tsv"
HEX = re.compile(r"(?<![0-9A-Za-z])(?:[0-9a-f]{64}|[0-9a-f]{40}|[0-9A-F]{64}|[0-9A-F]{40})(?![0-9A-Za-z])")
HEX_QUICK = re.compile(r"[0-9a-fA-F]{40}")
PATHISH = re.compile(r"[A-Za-z0-9_.$+@~-]+(?:/[A-Za-z0-9_.$+@~-]+)+")
MAX_PASSES = 6


def digests(data: bytes) -> tuple[str, str]:
    return hashlib.sha256(data).hexdigest(), hashlib.sha1(b"blob %d\0" % len(data) + data).hexdigest()


class Pins:
    """Path moves and base -> renamed digests of the rename; an old value with two different new values is
    ambiguous."""

    def __init__(self):
        self.map: dict = {}
        self.kind: dict = {}
        self.ambiguous: set = set()
        self.roots = None  # regex of the first segments of the moved paths, set by clean()
        self.sizes: dict = defaultdict(set)  # renamed blob -> authenticated before/current byte lengths
        self.current_sizes: dict = {}
        self.byte_pins: dict = {}  # record blob -> (start, end, count, target blob) numeric spans
        self.raw_blobs: dict = defaultdict(set)  # lowercase raw digest -> exact before/current blobs, without aliases
        self.raw_sizes: dict = {}

    def add(self, kind: str, old: str, new: str) -> None:
        if old == new or old in self.ambiguous:
            return
        if old in self.map and self.map[old] != new:
            self.ambiguous.add(old)
            del self.map[old]
            del self.kind[old]
            return
        self.map[old], self.kind[old] = new, kind

    def add_bytes(self, before: bytes, after: bytes) -> None:
        old_digests, new_digests = digests(before), digests(after)
        self.remember_identity(old_digests, len(before))
        self.remember_identity(new_digests, len(after))
        self.sizes[new_digests[1]].update((len(before), len(after)))
        for kind, old, new in zip(("SHA256", "BLOB"), old_digests, new_digests):
            self.add(kind, old, new)
            self.add(kind, old.upper(), new.upper())

    def remember_identity(self, values: tuple[str, str], size: int) -> None:
        """Retain an exact raw identity before the rename graph adds aliases or reports competing successors."""
        sha, blob = values
        self.raw_blobs[sha].add(blob)
        self.raw_blobs[blob].add(blob)
        self.raw_sizes[blob] = size

    def clean(self) -> None:
        roots = sorted({old.split("/", 1)[0] for old, kind in self.kind.items() if kind == "PATH" and "/" in old})
        self.roots = re.compile(r"(?:^|[^A-Za-z0-9_.$+@~-])(?:" + "|".join(map(re.escape, roots)) + ")/") if roots else None


def carried(text: str, pins: Pins, tokens: dict | None = None) -> str:
    """The text with each digest token in TOKENS replaced and every moved repository path carried."""
    if tokens and HEX_QUICK.search(text):
        text = HEX.sub(lambda m: tokens.get(m.group(0), m.group(0)), text)
    if not pins.roots or not pins.roots.search(text):
        return text
    # a moved path token starts with one of the moved roots; only lines with such a root pay for the path regex
    return "\n".join(PATHISH.sub(lambda m: carried_path(m.group(0), pins), line) if pins.roots.search(line) else line
                     for line in text.split("\n"))


def carried_path(token: str, pins: Pins) -> str:
    start = 0
    while True:  # the token or a suffix of it after a slash ("./m3/x", "repo/m3/x") names a repository path
        new = pins.map.get(token[start:])
        if new is not None and pins.kind.get(token[start:]) == "PATH":
            return token[:start] + new
        start = token.find("/", start) + 1
        if start == 0:
            return token


def rename_pins(root: Path, base: str, rev: str) -> tuple[Pins, list, dict]:
    old = {p: s for p, m, s in jn.tree_entries(root, base) if m != "160000"}
    new = {p: s for p, m, s in jn.tree_entries(root, rev) if m != "160000"}
    moves = dict(jn.plan_moves(list(old), ())["moves"])
    pairs, unmapped = [], []
    for path, sha in old.items():
        target = moves.get(path, path)
        if target not in new:
            unmapped.append(path)
        elif target != path or new[target] != sha:
            pairs.append((path, target, sha, new[target]))
    pins = Pins()
    for path, target, _sha, _new_sha in pairs:
        pins.add("PATH", path, target)
    changed = [(sha, new_sha) for _p, _t, sha, new_sha in pairs if sha != new_sha]
    stream = jn.blobs(root, [sha for pair in changed for sha in pair])  # before, after, before, after ...
    for before in stream:
        pins.add_bytes(before, next(stream))
    pins.clean()
    return pins, unmapped, new


def digest_index(root: Path, unique: list, pins: Pins) -> tuple[dict, dict]:
    """digest (sha256 and blob id, both cases) -> the blob of the renamed tree it names. A base digest of renamed
    bytes names the renamed blob, unless the same digest still names a blob of the tree (AMBIGUOUS: kept)."""
    sha256 = {}
    for position, data in enumerate(jn.blobs(root, unique)):
        blob = unique[position]
        sha256[blob] = hashlib.sha256(data).hexdigest()
        pins.current_sizes[blob] = len(data)
        pins.sizes[blob].add(len(data))
        pins.remember_identity((sha256[blob], blob), len(data))
    index = {}
    for blob, sha in sha256.items():
        for value in (sha, blob, sha.upper(), blob.upper()):
            index[value] = blob
    for old, new in pins.map.items():
        target = index.get(new) if pins.kind[old] != "PATH" else None
        if target is not None:
            if old in index and index[old] != target:
                pins.ambiguous.add(old)
            else:
                index[old] = target
    return index, sha256


def json_byte_fields(text: str) -> list:
    """Identity fields and scalar token spans in valid JSON, using the standard decoder for syntax and values.
    The span walk skips decoded strings and records only direct object members; it never reserializes a file."""
    if not text.lstrip().startswith(("{", "[")):
        return []
    decoder = json.JSONDecoder()
    try:
        decoder.decode(text)
    except json.JSONDecodeError:
        return []  # non-JSON text remains under the existing digest/path rules
    rows, stack, position = [], [], 0
    names = {"bytes", "sha256", "gitBlob"}
    while position < len(text):
        char = text[position]
        if char in " \t\r\n:":
            position += 1
        elif char in "{[":
            if stack and stack[-1][0] is not None and stack[-1][1] in names:
                fields, key = stack[-1]
                fields.setdefault(key, []).append((None, position, position))
            stack.append([{} if char == "{" else None, None])
            position += 1
        elif char in "}]":
            fields, _key = stack.pop()
            if fields is not None and "bytes" in fields and ("sha256" in fields or "gitBlob" in fields):
                rows.append(fields)
            position += 1
        elif char == ",":
            stack[-1][1] = None
            position += 1
        else:
            value, end = decoder.raw_decode(text, position)
            if stack and stack[-1][0] is not None:
                fields, key = stack[-1]
                if key is None:
                    stack[-1][1] = value
                elif key in names:
                    fields.setdefault(key, []).append((value, position, end))
            position = end
    return rows


def bind_byte_pins(blob: str, text: str, index: dict, pins: Pins) -> list:
    """Bind a numeric span only through its object's complete, unambiguous raw-file identity. Unknown external
    identities remain untouched. An ambiguous tuple must prove one exact raw identity and count before it is kept;
    partially ambiguous, partly resolved or inconsistent identities are refused before general hash carrying."""
    rows = []
    for fields in json_byte_fields(text):
        if any(len(values) != 1 for values in fields.values()):
            raise ValueError("REFUSED: duplicate JSON byte identity field in blob " + blob)
        hashes = [fields[name][0] for name in ("sha256", "gitBlob") if name in fields]
        tokens = [value for value, _start, _end in hashes]
        ambiguous = [isinstance(token, str) and token in pins.ambiguous for token in tokens]
        targets = [index.get(token) if isinstance(token, str) else None for token in tokens]
        valid = all(isinstance(fields[name][0][0], str)
                    and len(fields[name][0][0]) == length
                    and HEX.fullmatch(fields[name][0][0])
                    for name, length in (("sha256", 64), ("gitBlob", 40)) if name in fields)
        raw_tokens = all(isinstance(value, str) and text[start:end] == '"' + value + '"'
                         for value, start, end in hashes)
        if not any(ambiguous) and not any(targets):
            continue  # no indexed or ambiguous identity gives authority over an external tuple
        if not valid or not raw_tokens:
            raise ValueError("REFUSED: unresolved JSON byte identity in blob " + blob)
        count, start, end = fields["bytes"][0]
        if type(count) is not int or count < 0:
            raise ValueError("REFUSED: unproven JSON byte count in blob " + blob)
        if any(ambiguous):
            raw_targets = [pins.raw_blobs.get(token.lower(), set()) for token in tokens]
            if any(len(values) != 1 for values in raw_targets):
                raise ValueError("REFUSED: unresolved JSON byte identity in blob " + blob)
            originals = {next(iter(values)) for values in raw_targets}
            if len(originals) != 1:
                raise ValueError("REFUSED: conflicting JSON byte identity in blob " + blob)
            if not all(ambiguous):
                raise ValueError("REFUSED: partially ambiguous JSON byte identity in blob " + blob)
            if count != pins.raw_sizes[next(iter(originals))]:
                raise ValueError("REFUSED: unproven JSON byte count in blob " + blob)
            continue  # every companion is withheld from the existing hash carrier and reported AMBIGUOUS
        if not all(targets):
            raise ValueError("REFUSED: unresolved JSON byte identity in blob " + blob)
        if len(set(targets)) != 1:
            raise ValueError("REFUSED: conflicting JSON byte identity in blob " + blob)
        target = targets[0]
        if count not in pins.sizes[target]:
            raise ValueError("REFUSED: unproven JSON byte count in blob " + blob)
        rows.append((start, end, count, target))
    return rows


def pin_graph(root: Path, unique: list, index: dict, sha256: dict, pins: Pins) -> tuple[dict, set]:
    """blob -> {token: pinned blob} for every text blob that pins another blob, and the seeds: blobs with a stale
    token (the token is not the pinned blob's current value), an authenticated stale byte count or a moved path."""
    refs, seeds = {}, set()
    stream = jn.blobs(root, unique)
    for position, data in enumerate(stream):
        if b"\0" in data:
            continue
        blob, text = unique[position], jn.decoded(data)
        found = {}
        if HEX_QUICK.search(text):
            for token in HEX.findall(text):
                target = index.get(token)
                if target is not None and token not in pins.ambiguous:
                    found[token] = target
        if found:
            refs[blob] = found
            if any(token.lower() not in (sha256[target], target) for token, target in found.items()):
                seeds.add(blob)
        try:
            byte_pins = bind_byte_pins(blob, text, index, pins)
        except ValueError:
            # The shared reader joins its feeder and reaps cat-file on exhaustion.
            # A deliberate refusal must finish that lifecycle before propagating.
            for _remaining in stream:
                pass
            raise
        if byte_pins:
            pins.byte_pins[blob] = byte_pins
            if any(count != pins.current_sizes[target] for _start, _end, count, target in byte_pins):
                seeds.add(blob)
        if pins.roots and pins.roots.search(text) and carried(text, pins) != text:
            seeds.add(blob)
    return refs, seeds


def must_change(refs: dict, seeds: set) -> tuple[set, dict]:
    """The seeds and every blob that pins, directly or through others, a blob that may change."""
    dependents = defaultdict(set)
    for blob, found in refs.items():
        for target in found.values():
            if target != blob:
                dependents[target].add(blob)
    nodes, frontier = set(seeds), list(seeds)
    while frontier:
        for dependent in dependents[frontier.pop()]:
            if dependent not in nodes:
                nodes.add(dependent)
                frontier.append(dependent)
    return nodes, dependents


def replacement(token: str, target: str, final: dict, sha256: dict) -> str:
    sha, blob = final.get(target, (sha256[target], target))
    value = sha if len(token) == 64 else blob
    return value.upper() if token != token.lower() else value


def resolve(root: Path, refs: dict, nodes: set, dependents: dict, sha256: dict, pins: Pins) -> dict:
    """Reseal the nodes in dependency order (Kahn): a blob is read once, after every node it pins is final. When
    only cycles remain, their members are resealed with the values known so far and reported."""
    pending = {b: len({t for t in refs.get(b, {}).values() if t in nodes and t != b}) for b in nodes}
    final, final_sizes, new_bytes, carried_values, byte_counts, cycles, layers = {}, {}, {}, {}, {}, set(), 0
    ready = sorted(b for b in nodes if pending[b] == 0)
    while len(final) < len(nodes):
        if not ready:
            ready = sorted(b for b in nodes if b not in final)
            cycles.update(ready)
        layers += 1
        batch, ready = ready, []
        for position, data in enumerate(jn.blobs(root, batch)):  # drained, so cat-file is reaped
            blob = batch[position]
            tokens = {t: replacement(t, target, final, sha256) for t, target in refs.get(blob, {}).items()}
            text = jn.decoded(data)
            new = text
            for start, end, count, target in sorted(pins.byte_pins.get(blob, ()), reverse=True):
                size = final_sizes.get(target, pins.current_sizes[target])
                if count != size:
                    new = new[:start] + str(size) + new[end:]
                    byte_counts[(blob, start, target)] = (count, size)
            new = carried(new, pins, tokens)
            if new != text:
                new_bytes[blob] = jn.encoded(new)
                final[blob] = digests(new_bytes[blob])
                final_sizes[blob] = len(new_bytes[blob])
                carried_values.update({t: v for t, v in tokens.items() if t != v and t in text})
            else:
                final[blob] = (sha256[blob], blob)
                final_sizes[blob] = len(data)
            for dependent in dependents.get(blob, ()):
                if dependent in pending and dependent not in final:
                    pending[dependent] -= 1
                    if pending[dependent] == 0:
                        ready.append(dependent)
    return {"new_bytes": new_bytes, "carried": carried_values, "byte_counts": byte_counts,
            "cycles": cycles, "layers": layers}


def reseal(root: Path, base: str, rev: str) -> dict:
    root = Path(root)
    pins, unmapped, entries = rename_pins(root, base, rev)
    paths_of = defaultdict(list)
    for path, blob in entries.items():
        if not jn.is_self(path):
            paths_of[blob].append(path)
    # The identity census is read-only and includes protected paths. Excluding
    # them here would make an old digest look unambiguous even when the original
    # bytes still exist in a protected file. Only mutable paths enter the rewrite graph.
    unique = sorted(paths_of)
    index, sha256 = digest_index(root, sorted(set(entries.values())), pins)
    refs, seeds = pin_graph(root, unique, index, sha256, pins)
    nodes, dependents = must_change(refs, seeds)
    done = resolve(root, refs, nodes, dependents, sha256, pins)
    files = {path: data for blob, data in done["new_bytes"].items() for path in paths_of[blob]}
    cycle_paths = sorted(path for blob in done["cycles"] for path in paths_of[blob])
    return {"files": files, "pins": pins, "carried": done["carried"], "cycles": cycle_paths, "unmapped": unmapped,
            "layers": done["layers"], "nodes": len(nodes), "byte_counts": done["byte_counts"]}


def ledger(result: dict) -> bytes:
    pins = result["pins"]
    rows = ["kind\tbefore\tafter"]
    rows += sorted(f"PATH\t{o}\t{n}" for o, n in pins.map.items() if pins.kind[o] == "PATH")
    rows += sorted(("SHA256" if len(o) == 64 else "BLOB") + f"\t{o}\t{n}" for o, n in result["carried"].items())
    rows += sorted(f"BYTES\t{blob}@{start}:{target}:{old}\t{new}"
                   for (blob, start, target), (old, new) in result.get("byte_counts", {}).items())
    rows += sorted(f"AMBIGUOUS\t{o}\t-" for o in pins.ambiguous)
    rows += [f"CYCLE\t{path}\t-" for path in result["cycles"]]
    return jn.encoded("\n".join(rows) + "\n")


def commit(root: Path, rev: str, ref: str, message: str, files: dict) -> str:
    modes = {p: m for p, m, _s in jn.tree_entries(root, rev)}
    proc = subprocess.Popen(["git", "-C", str(root), "fast-import", "--quiet", "--done"], stdin=subprocess.PIPE)
    out = proc.stdin
    idents = (jn.git(root, "var", "GIT_AUTHOR_IDENT"), jn.git(root, "var", "GIT_COMMITTER_IDENT"))
    out.write(jn.encoded("commit %s\nauthor %s\ncommitter %s\n" % (ref, *idents)))
    out.write(b"data %d\n" % len(jn.encoded(message)) + jn.encoded(message) + b"\nfrom "
              + jn.git(root, "rev-parse", rev + "^{commit}").encode() + b"\n")
    for path, data in sorted(files.items()):
        out.write(("M %s inline " % modes.get(path, "100644")).encode() + jn.quoted(path) + b"\n")
        out.write(b"data %d\n" % len(data) + data + b"\n")
    out.write(b"done\n")
    out.close()
    if proc.wait():
        raise SystemExit("REFUSED: git fast-import failed")
    return jn.git(root, "rev-parse", ref)


def report(number: int, result: dict) -> str:
    paths = sum(1 for kind in result["pins"].kind.values() if kind == "PATH")
    return "JDK_NAMING_RESEAL pass=%d files=%d nodes=%d layers=%d carried=%d paths=%d ambiguous=%d cycles=%d unmapped=%d" % (
        number, len(result["files"]), result["nodes"], result["layers"], len(result["carried"]), paths,
        len(result["pins"].ambiguous), len(result["cycles"]), len(result["unmapped"]))


def reseal_to_fixed_point(root: Path, base: str, rev: str, ref: str, message: str) -> str:
    """Passes until one changes nothing, squashed into one commit on REF (parent REV) with the ledger. A digest
    ambiguous in one pass (its bytes renamed in one place, kept in another) can stop being ambiguous once the kept
    copy is resealed to the same bytes, so ambiguity is only final on a tree the reseal no longer changes
    (RESEAL_AMBIGUITY_AFTER_RESEAL)."""
    scratch, tree, carried_values, byte_counts = ref + "-pass", rev, {}, {}
    for number in range(1, MAX_PASSES + 1):
        result = reseal(root, base, tree)
        print(report(number, result), flush=True)
        if not result["files"]:
            result["carried"] = carried_values
            result["byte_counts"] = byte_counts
            final_tree = commit(root, tree, scratch, message + " (ledger)", {LEDGER: ledger(result)})
            squashed = jn.git(root, "commit-tree", final_tree + "^{tree}", "-p", jn.git(root, "rev-parse", rev),
                              "-m", message)
            jn.git(root, "update-ref", ref, squashed)
            jn.git(root, "update-ref", "-d", scratch)
            return squashed
        carried_values.update(result["carried"])
        byte_counts.update(result["byte_counts"])
        tree = commit(root, tree, scratch, "%s (pass %d)" % (message, number), result["files"])
    raise SystemExit("REFUSED: reseal did not reach a fixed point in %d passes" % MAX_PASSES)


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--root", default=".")
    parser.add_argument("--base", required=True, help="the tree before the rename")
    parser.add_argument("--tree", required=True, help="the renamed tree")
    parser.add_argument("--ref", help="write the resealed commit (passes to a fixed point, squashed) to this ref")
    parser.add_argument("--message", default="JDK naming: reseal pins after the rename (recipe JDK_NAMING_RESEAL)")
    args = parser.parse_args(argv)
    root = Path(args.root)
    if not args.ref:
        print(report(1, reseal(root, args.base, args.tree)))
        return 0
    print("COMMIT %s %s" % (args.ref, reseal_to_fixed_point(root, args.base, args.tree, args.ref, args.message)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
