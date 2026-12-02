#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../../../.." && pwd)"
cd "$repo"
sha256sum -c test/jdk/jdk/m3/os/SOURCE_OS_VIEWPORT_BUDGET_SHA256.txt
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/module" "$work/classes" "$work/snapshot"
os=src/jdk.m3.io/share/classes
view=m3/viewport-core/src/main/java/jdk/m3/viewport/M3ViewportSnapshot.java
osFiles=("$os/jdk/m3/os/OSCapabilities.java" "$os/jdk/m3/os/NativeProbe.java"
    "$os/jdk/m3/os/OSMemoryPressure.java" "$os/jdk/m3/os/OSOptionalWorkBudget.java")
testFiles=(test/jdk/jdk/m3/os/OSOptionalWorkBudgetProof.java
    m3/viewport-core/src/test/java/jdk/m3/viewport/M3ViewportOverscanProof.java)
javac --release 21 -proc:none -Xlint:all,-module -Werror -d "$work/module" \
    "$os/module-info.java" "$os/jdk/m3/optane/PmemCapabilities.java" "${osFiles[@]}"
javac --release 21 -proc:none -Xlint:all -Werror -d "$work/classes" \
    "${osFiles[@]}" "$view" "${testFiles[@]}"
for mode in jit interpreter; do
  opts=(-Xmx256m)
  if [[ "$mode" == interpreter ]]; then opts=(-Xint "${opts[@]}"); fi
  java "${opts[@]}" -cp "$work/classes" jdk.m3.os.OSOptionalWorkBudgetProof \
      > "$work/budget-$mode.log"
  java "${opts[@]}" -cp "$work/classes" jdk.m3.viewport.M3ViewportOverscanProof \
      > "$work/viewport-$mode.log"
done
diff -u "$work/budget-jit.log" "$work/budget-interpreter.log"
diff -u "$work/viewport-jit.log" "$work/viewport-interpreter.log"
grep -q 'M3_OS_OPTIONAL_WORK_BUDGET_PASS checks=505292 digest=71d92a0e58537093' "$work/budget-jit.log"
grep -q 'M3_VIEWPORT_OVERSCAN_PASS checks=3002207 digest=31c67d74ff22fff1' "$work/viewport-jit.log"
javap -public -s -classpath "$work/classes" jdk.m3.viewport.M3ViewportSnapshot > "$work/viewport.abi"
python3 - "$work/viewport.abi" <<'PY'
from pathlib import Path
import sys
api=Path(sys.argv[1]).read_text()
original=[
'public jdk.m3.viewport.M3ViewportSnapshot(long, long, int, int, long[], int[], int[], long[]);',
'public long modelVersion();','public long firstLogicalRow();','public int rowCount();',
'public int visibleOffset();','public int visibleCount();','public long logicalId(int);',
'public int topPixel(int);','public int height(int);','public long stateMask(int);',
'public void copyRows(int, int, long[], int[], int[], long[], int);']
for method in original:
 if method not in api: raise SystemExit('M3_VIEWPORT_ABI_LOST: '+method)
if api.count('compactOverscan(int)') != 1:
 raise SystemExit('M3_VIEWPORT_EXPECTED_ONE_ADDITIVE_METHOD')
print('M3_VIEWPORT_BASELINE_METHODS_PRESERVED count=11 additive=1')
PY
cat "$work/budget-jit.log" "$work/viewport-jit.log"
echo 'M3_OS_VIEWPORT_BUDGET_JAVA21_PASS installedJdk=NOT_RUN noNativeChanges=true'
