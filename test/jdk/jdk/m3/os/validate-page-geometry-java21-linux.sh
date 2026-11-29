#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../../../.." && pwd)"
cd "$repo"
sha256sum -c test/jdk/jdk/m3/os/SOURCE_PAGE_GEOMETRY_SHA256.txt
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/module" "$work/headers" "$work/native"
module=src/jdk.m3.io/share/classes
javac --release 21 -proc:none -Xlint:all,-module -Werror \
    -h "$work/headers" -d "$work/module" \
    "$module/module-info.java" \
    "$module/jdk/m3/optane/PmemCapabilities.java" \
    "$module/jdk/m3/os/NativeProbe.java" \
    "$module/jdk/m3/os/OSCapabilities.java" \
    "$module/jdk/m3/os/PageGeometry.java" \
    test/jdk/jdk/m3/os/OSCapabilitiesTest.java \
    test/jdk/jdk/m3/os/PageGeometryTest.java
jdk_home="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
"${CC:-gcc}" -std=c17 -O2 -fPIC -shared -Wall -Wextra -Wpedantic -Werror \
    -I"$jdk_home/include" -I"$jdk_home/include/linux" -I"$work/headers" \
    src/jdk.m3.io/share/native/libm3osprobe/m3osprobe.c \
    -o "$work/native/libm3osprobe.so"
nm -D "$work/native/libm3osprobe.so" | grep -q 'Java_jdk_m3_os_NativeProbe_probe0'
for mode in native interpreter disabled missing; do
    opts=(-Djava.library.path="$work/native")
    if [[ "$mode" == interpreter ]]; then opts=(-Xint "${opts[@]}"); fi
    if [[ "$mode" == disabled ]]; then opts=(-Dm3.os.disableNative=true "${opts[@]}"); fi
    if [[ "$mode" == missing ]]; then opts=(-Djava.library.path="$work/headers"); fi
    java "${opts[@]}" --module-path "$work/module" \
        -m jdk.m3.io/jdk.m3.os.PageGeometryTest > "$work/page-$mode.txt"
    java "${opts[@]}" --module-path "$work/module" \
        -m jdk.m3.io/jdk.m3.os.OSCapabilitiesTest > "$work/os-$mode.txt"
    case "$mode" in
        native|interpreter)
            grep -q 'checks=1625281' "$work/page-$mode.txt"
            grep -q 'checks=902 native=true platform=LINUX' "$work/os-$mode.txt" ;;
        disabled|missing)
            grep -q 'checks=1625135' "$work/page-$mode.txt"
            grep -q 'checks=389 native=false platform=LINUX pageBytes=0' "$work/os-$mode.txt" ;;
    esac
    cat "$work/page-$mode.txt" "$work/os-$mode.txt"
done
cmp "$work/page-native.txt" "$work/page-interpreter.txt"
cmp "$work/page-disabled.txt" "$work/page-missing.txt"
javap -public -s -classpath "$work/module" jdk.m3.os.PageGeometry \
    | grep -F 'planWindow(long, long, int)' >/dev/null
printf 'M3_OS_PAGE_GEOMETRY_RECEIVER_JAVA21_PASS javaApi=ADDITIVE ioBackend=JDK_NIO fullJdkImage=NOT_RUN\n'
