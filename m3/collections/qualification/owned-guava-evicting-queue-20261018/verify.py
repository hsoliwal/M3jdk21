# Copyright 2026 M3 contributors. SPDX-License-Identifier: Apache-2.0
"""Replay the immutable queue oracle against the current JDK mask owner.

This is an additive receiving gate, not a replacement for the historical
whole-source, recipe or standalone-module qualification.
"""
import argparse
import hashlib
import concurrent.futures
import json
import os
from pathlib import Path
import subprocess
import sys

HISTORICAL_COMMIT = "64bff99374862f0231b08e397f49fe76440b3c0c"
HISTORICAL_MANIFEST = "77822b16ff281f009cce61ada9bda8ebdf4608dd"
Q = Path("m3/collections/qualification/owned-guava-evicting-queue-20261018")
QUEUE = Path("m3/collections/implementations/guava-evicting-queue/src/main/java")
OLD_OWNER = QUEUE / "com/m3/collections/guava/M3EvictingQueue.java"
OWNER = QUEUE / "jdk/m3/collections/guava/M3EvictingQueue.java"
CORE = Path("src/jdk.m3.collections/share/classes/jdk/m3/collections/IndexMaskCompactor.java")
CORE_KIND = CORE.with_name("PrimitiveKind.java")
CORE_HASH = CORE.with_name("DenseHash.java")
NATIVE = Path("src/jdk.m3.collections/share/native/libm3collections/collections/m3_index_mask_compactor.c")
PROTOCOL = "GuavaEvictingQueueProtocolProof"
SURFACE = "GuavaEvictingQueuePublicSurfaceProof"
PROJECTION = "GuavaEvictingQueueMaskProjectionProof"
SERIAL = "GuavaEvictingQueueSerializationProof"
PROOFS = (PROTOCOL, SURFACE, PROJECTION, SERIAL)
OWNED_NAME = "jdk.m3.collections.guava.M3EvictingQueue"
PROVIDER_NAME = "com.google.common.collect.EvictingQueue"


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def replace_exact(data, before, after, count):
    require(data.count(before) == count, "unexpected relocation count: " + repr(before))
    return data.replace(before, after)


def git(root, *args):
    return subprocess.check_output(["git", "-C", str(root), *args], text=True).strip()


def checked_blob(root, relative):
    path = root / relative
    expected = git(root, "rev-parse", "HEAD:" + relative.as_posix())
    actual = git(root, "hash-object", "--no-filters", str(path))
    require(actual == expected, "checkout differs from Git blob: " + str(relative))
    return actual


def run(argv, cwd, env, output=None):
    if output is None:
        subprocess.run([str(a) for a in argv], cwd=cwd, env=env, check=True)
    else:
        with output.open("wb") as stream:
            subprocess.run([str(a) for a in argv], cwd=cwd, env=env, stdout=stream, check=True)


def parallel(tasks, workers, cwd, env):
    # Every independent task is awaited; exceptions fail the whole gate.
    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as pool:
        pending = [pool.submit(run, args, cwd, env, output) for args, output in tasks]
        for task in pending:
            task.result()


def current_projection(argv):
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--historical", type=Path, required=True)
    parser.add_argument("--provider", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args(argv)
    root, historical, provider, out = (p.resolve() for p in
                                         (args.root, args.historical, args.provider, args.out))
    require(root != historical, "independent historical checkout required")
    require(git(historical, "rev-parse", "HEAD") == HISTORICAL_COMMIT,
            "wrong historical checkout")
    require(checked_blob(historical, Q / "source-bindings.json") == HISTORICAL_MANIFEST,
            "wrong historical manifest")
    checked_blob(historical, Q / "verify.py")
    env = os.environ.copy()
    dirs = {name: out / name for name in ("core", "classes", "proofs", "sources", "native", "tmp")}
    for path in dirs.values():
        path.mkdir(parents=True, exist_ok=False)
    env.update({key: str(dirs["tmp"]) for key in ("TMPDIR", "TEMP", "TMP")})
    # The original verifier checks all 180 source rows and the exact provider JAR.
    run([sys.executable, "-I", "-S", "-B", historical / Q / "verify.py",
         "--root", historical, "--jar", provider], historical, env)

    bindings = {str(path): checked_blob(root, path) for path in (OWNER, CORE_HASH, CORE_KIND, CORE, NATIVE)}
    print(json.dumps({"historicalCommit": HISTORICAL_COMMIT,
                      "currentCommit": git(root, "rev-parse", "HEAD"),
                      "currentOwnerBlobs": bindings}, sort_keys=True), flush=True)
    owner = (historical / OLD_OWNER).read_bytes()
    owner = replace_exact(owner, b"package com.m3.collections.guava;",
                          b"package jdk.m3.collections.guava;", 1)
    owner = replace_exact(owner, b"copyInto(", b"copyRingInto(", 4)
    require(owner == (root / OWNER).read_bytes(),
            "current owner has changes beyond the five admitted naming edits")

    for name in PROOFS:
        data = (historical / Q / (name + ".java")).read_bytes()
        if name == SURFACE:
            data = replace_exact(data, b"com.m3.collections.guava.M3EvictingQueue",
                                 OWNED_NAME.encode("ascii"), 1)
        elif name == PROJECTION:
            data = replace_exact(data, b"com.m3.collections.M3IndexMaskCompactor",
                                 b"jdk.m3.collections.IndexMaskCompactor", 1)
            data = replace_exact(data, b"M3IndexMaskCompactor", b"IndexMaskCompactor", 8)
        (dirs["sources"] / (name + ".java")).write_bytes(data)

    workers = max(1, min(4, os.cpu_count() or 1))
    javac = ["javac", "-J-Djava.io.tmpdir=" + str(dirs["tmp"]), "--release", "21",
             "-g", "-proc:none", "-Xlint:all", "-Werror"]
    java_home = Path(env["JAVA_HOME"])
    lib = dirs["native"] / "libm3_collections_mask.so"
    parallel([
        (javac + ["-d", dirs["core"], root / CORE_HASH, root / CORE_KIND, root / CORE], None),
        (javac + ["-d", dirs["classes"], root / OWNER], None),
        (["gcc", "-std=c17", "-O2", "-Wall", "-Wextra", "-Werror", "-fPIC", "-shared",
          "-I" + str(java_home / "include"), "-I" + str(java_home / "include/linux"),
          root / NATIVE, "-o", lib], None),
    ], workers, root, env)
    run(javac + ["-cp", dirs["core"], "-d", dirs["proofs"]]
        + [dirs["sources"] / (name + ".java") for name in PROOFS], root, env)

    def cp(*paths):
        return os.pathsep.join(map(str, paths))

    provider_cp = cp(dirs["proofs"], dirs["core"], provider)
    owned_cp = cp(dirs["proofs"], dirs["core"], dirs["classes"])
    java = ["java", "-Xmx512m", "-XX:-UsePerfData", "-Djava.io.tmpdir=" + str(dirs["tmp"])]
    absent = "-Djava.library.path=" + str(out / "absent")
    native = "-Djava.library.path=" + str(dirs["native"])
    parallel([
        (java + [absent, "-cp", provider_cp, PROTOCOL, PROVIDER_NAME],
         out / "provider-protocol.json"),
        (java + [absent, "-cp", owned_cp, PROTOCOL, OWNED_NAME],
         out / "owned-protocol.json"),
        (java + [absent, "-cp", cp(dirs["proofs"], dirs["classes"], provider), SURFACE],
         out / "surface.json"),
        (java + [absent, "-cp", owned_cp, SERIAL, OWNED_NAME],
         out / "owned-serialization.jsonl"),
        (java + [absent, "-cp", provider_cp, PROJECTION, PROVIDER_NAME, "java"],
         out / "provider-projection.json"),
        (java + [absent, "-cp", owned_cp, PROJECTION, OWNED_NAME, "java"],
         out / "owned-projection-java.json"),
        (java + ["-Xcheck:jni", native, "-cp", owned_cp, PROJECTION, OWNED_NAME, "native"],
         out / "owned-projection-native.json"),
    ], workers, root, env)
    # Original comparison code and original expected results: no rewritten oracle.
    run([sys.executable, "-I", "-S", "-B", historical / Q / "compare.py", out],
        historical, env)
    results = [json.loads(line) for line in
               (out / "owned-serialization.jsonl").read_text(encoding="utf-8").splitlines()]
    summary = results[-1]
    frozen = json.loads((historical / Q / "proof-summary.json").read_text(encoding="utf-8"))
    expected = frozen["serializationRegression"]
    require(summary == {"summary": "OWNED_PRIVATE_SERIALIZATION", "owner": OWNED_NAME,
                        "cases": expected["cases"], "checks": expected["checks"],
                        "failures": expected["failures"]}, "serialization summary differs")
    # The original packet remains exact after execution.
    run([sys.executable, "-I", "-S", "-B", historical / Q / "verify.py",
         "--root", historical, "--jar", provider], historical, env)
    print(json.dumps({"currentQueueProjection": "PASS", "workers": workers,
                      "serialization": summary}, sort_keys=True))



# Existing historical verifier CLI remains unchanged.
def main():
    parser=argparse.ArgumentParser();parser.add_argument('--root',type=Path,default=Path('.'));parser.add_argument('--jar',type=Path)
    args=parser.parse_args();root=args.root.resolve()
    spec=json.loads((Path(__file__).resolve().parent/'source-bindings.json').read_text())
    for row in spec['sources']:
        data=(root/row['path']).read_bytes()
        if len(data)!=row['bytes'] or hashlib.sha256(data).hexdigest()!=row['sha256']:raise SystemExit('source custody differs: '+row['path'])
    if args.jar:
        data=args.jar.read_bytes();expected=spec['provider']
        if len(data)!=expected['bytes'] or hashlib.sha256(data).hexdigest()!=expected['sha256']:raise SystemExit('provider custody differs')
    print(json.dumps({'source_custody':'PASS','sources':len(spec['sources']),'providerVerified':bool(args.jar)}))


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "--current-projection":
        current_projection(sys.argv[2:])
    else:
        main()
