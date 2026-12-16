#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Replay the exact historical receiver and independently execute the current owner.
set -euo pipefail
ROOT=$(git rev-parse --show-toplevel)
cd "$ROOT"
Q="m3/collections/qualification/m3-long-bitmap-algebra-20261017"
OWNER="src/jdk.m3.collections/share/classes/jdk/m3/collections/LongBitmapFilterPlan.java"
ORACLE="test/jdk/jdk/m3/collections/LongBitmapFilterPlanSelfTest.java"
HISTORICAL=d64d47f5e063308aeaa6a8cee09d065a5dd49f92
CURRENT_OWNER_COMMIT=5c8f1208a937cbe8175269034d137b5e74db8bac
OLD_OWNER=m3/collections/src/main/java/jdk/m3/collections/M3LongBitmapFilterPlan.java
OLD_TEST=m3/collections/src/test/java/jdk/m3/collections/M3LongBitmapFilterPlanSelfTest.java
OWNER_BLOB=49796f9c33f48552d1fe27b538a9c06e59052788
TEST_BLOB=4f6c03f51ff9b778ceeb3329b06884f6174a9f6a
WORK=$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/m3-bitmap-receiver.XXXXXX")
trap 'rm -rf -- "$WORK"' EXIT

refuse() { echo "REFUSE:$*" >&2; exit 1; }
require_commit() {
    local ref=$1
    if ! git cat-file -e "$ref^{commit}" 2>/dev/null; then
        git fetch --no-tags --depth=1 origin "$ref"
    fi
    [[ $(git rev-parse "$ref^{commit}") == "$ref" ]] || refuse "commit $ref"
}
require_blob() {
    local ref=$1 path=$2 expected=$3
    [[ $(git rev-parse "$ref:$path") == "$expected" ]] || refuse "blob $ref:$path"
}
wait_all() {
    local status=0 pid
    for pid in "$@"; do
        wait "$pid" || status=$?
    done
    return "$status"
}

history() {
    local recipe_cp=$1
    require_commit "$HISTORICAL"
    require_commit "$CURRENT_OWNER_COMMIT"
    require_blob "$HISTORICAL" "$OLD_OWNER" fe379537116b487d6c76cf391efbefa40157dd4b
    require_blob "$HISTORICAL" "$OLD_TEST" c7a35a5be4097dfee114ec772aa2dadd597e77a5
    require_blob "$CURRENT_OWNER_COMMIT" "$OWNER" "$OWNER_BLOB"
    local receiver="$WORK/historical"
    mkdir -p "$receiver/$(dirname "$OLD_OWNER")" "$receiver/$(dirname "$OLD_TEST")"
    git show "$HISTORICAL:$OLD_OWNER" > "$receiver/$OLD_OWNER"
    git show "$HISTORICAL:$OLD_TEST" > "$receiver/$OLD_TEST"
    # Run the original sealed recipe, including its refusal and fixed-point checks.
    java -cp "$recipe_cp" jdk.internal.m3.M3LongBitmapFilterPlanRecipe --check "$receiver"
    java -cp "$recipe_cp" jdk.internal.m3.M3LongBitmapFilterPlanRecipe --apply "$receiver"
    java -cp "$recipe_cp" jdk.internal.m3.M3LongBitmapFilterPlanRecipe --check "$receiver"
    [[ $(git hash-object --no-filters "$receiver/$OLD_OWNER") == fe379537116b487d6c76cf391efbefa40157dd4b ]] || refuse "historical production changed"
    [[ $(git hash-object --no-filters "$receiver/$OLD_TEST") == c7a35a5be4097dfee114ec772aa2dadd597e77a5 ]] || refuse "historical test changed"
    [[ $(find "$receiver" -type f | wc -l) -eq 2 ]] || refuse "unexpected historical outputs"

    # Current production includes additive qualified successors, not just a rename.
    # Bind the exact terminal fix (MAX_VALUE rejection), not the obsolete template.
    [[ $(git hash-object --no-filters "$OWNER") == "$OWNER_BLOB" ]] || refuse "current owner drift: new successor receipt needed"
    [[ $(git hash-object --no-filters "$ORACLE") == "$TEST_BLOB" ]] || refuse "current oracle drift"
    # Independently derive the oracle's admitted changes; preserve its original PASS label.
    python3 -I -S -B - "$receiver/$OLD_TEST" "$ORACLE" <<'PY'
import pathlib
import re
import sys

old = pathlib.Path(sys.argv[1]).read_bytes()
current = pathlib.Path(sys.argv[2]).read_bytes()
for before, after, expected in (
    (b"M3LongBitmapFilterPlanSelfTest", b"LongBitmapFilterPlanSelfTest", 3),
    (b"M3LongBitmapFilterPlan", b"LongBitmapFilterPlan", 17),
    (b"M3LongIndexProjection", b"LongIndexProjection", 4),
    (b"M3LongIterator", b"LongIterator", 1),
    (b"M3IndexMaskCompactor", b"IndexMaskCompactor", 4),
):
    old, count = re.subn(rb"\b" + before + rb"\b", after, old)
    if count != expected:
        raise SystemExit(f"REFUSE:oracle substitution {before!r}: {count} != {expected}")
before = b'"PASS LongBitmapFilterPlanSelfTest checks="'
after = b'"PASS M3LongBitmapFilterPlanSelfTest checks="'
if old.count(before) != 1 or old.replace(before, after) != current:
    raise SystemExit("REFUSE:non-naming oracle drift")
print("PASS exact 29 oracle identifier substitutions with historical PASS label retained")
PY
    git diff --exit-code -- m3/collections/src m3/collections/interop "$OWNER" "$ORACLE"
    [[ -z $(git status --porcelain --untracked-files=all -- m3/collections/src m3/collections/interop "$OWNER" "$ORACLE") ]] || refuse "receiver worktree changed"
    echo "PASS historical fixed point and separate current owner/oracle receipt"
}

runtime() {
    local classes="$WORK/classes" native="$WORK/native" empty="$WORK/empty"
    local pkg=src/jdk.m3.collections/share/classes/jdk/m3/collections
    local tests=test/jdk/jdk/m3/collections
    mkdir -p "$classes" "$native" "$empty"
    javac --release 21 -proc:none -Xlint:all -Werror -d "$classes" \
        "$pkg/LongIterator.java" "$pkg/LongCollection.java" \
        "$pkg/DenseHash.java" "$pkg/PrimitiveKind.java" "$pkg/IndexMaskCompactor.java" \
        "$pkg/LongAddressKernel.java" "$pkg/IndexPathMasks.java" \
        "$pkg/LongIndexProjection.java" "$OWNER" "$ORACLE" \
        "$tests/LongBitmapStateWindowTest.java" \
        "$tests/LongBitmapExternalBitsReceiverTest.java" &
    local javac_pid=$!
    cc -std=c17 -fPIC -shared -O1 -g -Wall -Wextra -Werror \
        -fsanitize=undefined -fno-sanitize-recover=all \
        -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
        src/jdk.m3.collections/share/native/libm3collections/collections/m3_index_mask_compactor.c \
        -o "$native/libm3_collections_mask.so" &
    local cc_pid=$!
    wait_all "$javac_pid" "$cc_pid"
    (
        java -Xmx384m -Djava.library.path="$empty" -cp "$classes" jdk.m3.collections.LongBitmapFilterPlanSelfTest
        java -Xmx1g -Djava.library.path="$empty" -cp "$classes" jdk.m3.collections.LongBitmapExternalBitsReceiverTest java
    ) &
    local java_pid=$!
    (
        java -Xmx384m -Xcheck:jni -Djava.library.path="$native" -cp "$classes" jdk.m3.collections.LongBitmapFilterPlanSelfTest
        java -Xmx256m -Xcheck:jni -Djava.library.path="$native" -cp "$classes" jdk.m3.collections.LongBitmapExternalBitsReceiverTest native
    ) &
    local native_pid=$!
    java -Xmx256m -Djava.library.path="$empty" -cp "$classes" LongBitmapStateWindowTest &
    local window_pid=$!
    wait_all "$java_pid" "$native_pid" "$window_pid"
    git diff --exit-code -- "$OWNER" "$ORACLE" "$tests/LongBitmapStateWindowTest.java" \
        "$tests/LongBitmapExternalBitsReceiverTest.java"
}

case "${1:-}" in
    history) [[ $# -eq 2 ]] || refuse "usage: history <recipe-classpath>"; history "$2" ;;
    runtime) [[ $# -eq 1 ]] || refuse "usage: runtime"; runtime ;;
    *) refuse "usage: history <recipe-classpath> | runtime" ;;
esac
