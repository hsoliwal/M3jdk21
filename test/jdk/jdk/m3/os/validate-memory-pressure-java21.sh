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
  "$src/module-info.java" \
  "$src/jdk/m3/optane/PmemCapabilities.java" \
  "$src/jdk/m3/os/OSCapabilities.java" \
  "$src/jdk/m3/os/NativeProbe.java" \
  "$src/jdk/m3/os/OSMemoryPressure.java" \
  test/jdk/jdk/m3/os/OSMemoryPressureTest.java \
  test/jdk/jdk/m3/os/OSMemoryPressureHierarchyTest.java
java --module-path "$work/module" -m jdk.m3.io/jdk.m3.os.OSMemoryPressureTest > "$work/jit.log"
java -Xint --module-path "$work/module" -m jdk.m3.io/jdk.m3.os.OSMemoryPressureTest > "$work/interpreter.log"
java --module-path "$work/module" -m jdk.m3.io/jdk.m3.os.OSMemoryPressureHierarchyTest > "$work/hierarchy-jit.log"
java -Xint --module-path "$work/module" -m jdk.m3.io/jdk.m3.os.OSMemoryPressureHierarchyTest > "$work/hierarchy-int.log"
diff -u "$work/hierarchy-jit.log" "$work/hierarchy-int.log"
grep -q 'M3_OS_HIERARCHY_PASS checks=4851' "$work/hierarchy-jit.log"
diff -u "$work/jit.log" "$work/interpreter.log"
grep -q 'M3_OS_MEMORY_PRESSURE_PASS checks=100048' "$work/jit.log"
javap -v "$work/module/module-info.class" | grep -q 'jdk.m3.os'
cat "$work/jit.log" "$work/hierarchy-jit.log"
printf '%s\n' 'M3_OS_MEMORY_PRESSURE_MODULE_JAVA21_PASS noNativeRequired=true installedJdk=NOT_RUN androidIos=NOT_RUN'
