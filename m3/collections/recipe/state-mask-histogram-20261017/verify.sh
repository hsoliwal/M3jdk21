#!/usr/bin/env bash
# Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../../../.." && pwd)
RECIPE="$ROOT/m3/collections/recipe/state-mask-histogram-20261017"
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT

# Preserve the exact historical receiver in scratch after its product sources moved.
python3 - "$RECIPE" "$OUT/historical/source" <<'PY'
import hashlib
from pathlib import Path
import sys

recipe, isolated = map(Path, sys.argv[1:])
expected = {
    "manifest.tsv": {
        ("m3/collections/src/main/java/jdk/m3/collections/M3StateMaskHistogram.java",
         "M3StateMaskHistogram.java.txt"),
        ("m3/collections/src/test/java/jdk/m3/collections/M3StateMaskHistogramSelfTest.java",
         "M3StateMaskHistogramSelfTest.java.txt"),
        ("m3/collections/src/test/java/jdk/m3/collections/M3StateMaskHistogramTest.java",
         "M3StateMaskHistogramTest.java.txt"),
    },
    "native-manifest.tsv": {
        ("m3/collections/src/main/native/collections/m3_state_mask_histogram.c",
         "m3_state_mask_histogram.c.txt"),
    },
}
for manifest, paths in expected.items():
    seen = set()
    for row in (recipe / manifest).read_text(encoding="utf-8").splitlines():
        if not row.strip() or row.startswith("#"):
            continue
        logical, before, digest, template = row.split('\t')
        identity = (logical, template)
        if before != "ABSENT" or identity not in paths or identity in seen:
            raise SystemExit("unexpected historical receiver path or preimage: " + logical)
        seen.add(identity)
        mirror = recipe / "templates" / template
        if mirror.is_symlink() or not mirror.is_file():
            raise SystemExit("missing sealed historical mirror: " + template)
        raw = mirror.read_bytes()
        if hashlib.sha256(raw).hexdigest() != digest:
            raise SystemExit("historical mirror SHA-256 drift: " + template)
        output = isolated / logical
        output.parent.mkdir(parents=True, exist_ok=True)
        with output.open("xb") as file:
            file.write(raw)
        if hashlib.sha256(output.read_bytes()).hexdigest() != digest:
            raise SystemExit("historical receiver SHA-256 drift: " + logical)
    if seen != paths:
        raise SystemExit("missing historical receiver identities in " + manifest)
print("Historical source-sealed Java21/C17 receiver: PASS")
PY

JH=${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}

build_java() {
  local lane=$1
  shift
  mkdir -p "$lane/classes" "$lane/native" "$lane/headers"
  javac --release 21 -proc:none -Xlint:all -Werror -h "$lane/headers" \
    -d "$lane/classes" "$@"
}

build_native() {
  local lane=$1
  local source=$2
  "${CC:-gcc}" -std=c17 -Wall -Wextra -Wpedantic -Werror -Wconversion -Wsign-conversion \
    -I"$JH/include" -I"$JH/include/linux" -I"$lane/headers" \
    -fPIC -shared -fsanitize=undefined -fno-sanitize-recover=all "$source" \
    -o "$lane/native/libm3_collections_statehist.so"
}

run_self_test() {
  local lane=$1
  local main=$2
  local native=$3
  local flags=()
  if [[ "$native" == true ]]; then
    flags+=(-Xcheck:jni)
  fi
  local output
  output=$(java "${flags[@]}" -Djava.library.path="$lane/native" -cp "$lane/classes" "$main")
  printf '%s\n' "$output"
  grep -Eq "^M3StateMaskHistogramSelfTest PASS checks=[1-9][0-9]* native=$native$" <<<"$output"
}

HISTORICAL="$OUT/historical"
HIST_SRC="$HISTORICAL/source/m3/collections/src"
HIST_TEST=jdk.m3.collections.M3StateMaskHistogramSelfTest
build_java "$HISTORICAL" "$HIST_SRC/main/java/jdk/m3/collections/M3StateMaskHistogram.java" \
  "$HIST_SRC/test/java/jdk/m3/collections/M3StateMaskHistogramSelfTest.java"
run_self_test "$HISTORICAL" "$HIST_TEST" false
build_native "$HISTORICAL" "$HIST_SRC/main/native/collections/m3_state_mask_histogram.c"
run_self_test "$HISTORICAL" "$HIST_TEST" true

CURRENT="$OUT/current"
CURRENT_SRC="$ROOT/src/jdk.m3.collections/share/classes/jdk/internal/m3/collections/sketch"
CURRENT_TEST="$ROOT/test/jdk/jdk/internal/m3/collections/sketch"
CURRENT_C="$ROOT/src/jdk.m3.collections/share/native/libm3collections/collections/m3_state_mask_histogram.c"
CURRENT_TEST_MAIN=jdk.internal.m3.collections.sketch.StateMaskHistogramSelfTest
INDEXED_MAIN=jdk.internal.m3.collections.sketch.StateMaskHistogramIndexedNativeContract
build_java "$CURRENT" "$CURRENT_SRC/StateMaskHistogram.java" \
  "$CURRENT_TEST/StateMaskHistogramSelfTest.java" "$CURRENT_TEST/StateMaskHistogramIndexedNativeContract.java"
run_self_test "$CURRENT" "$CURRENT_TEST_MAIN" false
java -Djava.library.path="$CURRENT/native" -cp "$CURRENT/classes" "$INDEXED_MAIN" \
  | tee "$CURRENT/java-indexed.log"
grep -Eq '^M3_INDEXED_NATIVE_HISTOGRAM_PASS checks=[1-9][0-9]*$' "$CURRENT/java-indexed.log"
build_native "$CURRENT" "$CURRENT_C"
run_self_test "$CURRENT" "$CURRENT_TEST_MAIN" true
java -Xcheck:jni -Djava.library.path="$CURRENT/native" -cp "$CURRENT/classes" "$INDEXED_MAIN" \
  | tee "$CURRENT/native-indexed.log"
grep -Eq '^M3_INDEXED_NATIVE_HISTOGRAM_PASS checks=[1-9][0-9]*$' "$CURRENT/native-indexed.log"
printf '%s\n' 'BOUNDED_JAVA21_C17_JNI_PASS historical=true current=true'

