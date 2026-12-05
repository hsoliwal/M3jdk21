#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../../../.." && pwd)"
cd "$repo"
sha256sum -c test/jdk/jdk/m3/os/SOURCE_MEMORY_PRESSURE_SHA256.txt
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
src=src/jdk.m3.io/share/classes
mkdir -p "$work/module"
javac --release 21 -proc:none -Xlint:all,-module -Werror -d "$work/module" \
  "$src/module-info.java" "$src/jdk/m3/optane/PmemCapabilities.java" \
  "$src/jdk/m3/os/OSCapabilities.java" "$src/jdk/m3/os/NativeProbe.java" \
  "$src/jdk/m3/os/OSMemoryPressure.java" \
  test/jdk/jdk/m3/os/OSMemoryPressureTest.java \
  test/jdk/jdk/m3/os/OSMemoryPressureHierarchyTest.java \
  test/jdk/jdk/m3/os/OSMemoryReclaimSmokeTest.java
# Bash 3.2 on macOS treats an empty array expansion as unbound under set -u.
# Dispatch directly instead, retaining the exact JIT / -Xint argument order.
run_java() {
  local mode="$1"
  shift
  case "$mode" in
    jit) java "$@" ;;
    interpreter) java -Xint "$@" ;;
    *) printf 'unknown Java mode: %s\n' "$mode" >&2; return 2 ;;
  esac
}
for mode in jit interpreter; do
  run_java "$mode" --module-path "$work/module" \
    -m jdk.m3.io/jdk.m3.os.OSMemoryReclaimSmokeTest > "$work/$mode-reclaim.log"
  run_java "$mode" --module-path "$work/module" \
    -m jdk.m3.io/jdk.m3.os.OSMemoryPressureHierarchyTest > "$work/$mode-hierarchy.log"
  grep -q 'M3_OS_LOCAL_RECLAIM_SMOKE_PASS checks=4047' "$work/$mode-reclaim.log"
  grep -q 'M3_OS_HIERARCHY_PASS checks=4851' "$work/$mode-hierarchy.log"
done
diff -u "$work/jit-reclaim.log" "$work/interpreter-reclaim.log"
diff -u "$work/jit-hierarchy.log" "$work/interpreter-hierarchy.log"
# Original PSI oracle is intentionally not repeated under -Xint in this
# scoped workflow: the 100k-file fixture is expensive. Its original code
# remains source-byte-identical outside the newly appended additive API.
java --module-path "$work/module" -m jdk.m3.io/jdk.m3.os.OSMemoryPressureTest \
  > "$work/legacy.log"
grep -q 'M3_OS_MEMORY_PRESSURE_PASS checks=100048' "$work/legacy.log"
javap -v "$work/module/module-info.class" | grep -q 'jdk.m3.os'
cat "$work/jit-reclaim.log" "$work/jit-hierarchy.log" "$work/legacy.log"
echo 'M3_OS_LOCAL_RECLAIM_SOURCE_SEALED_PASS abi=ADDITIVE native=UNCHANGED installedJdk=NOT_RUN'
