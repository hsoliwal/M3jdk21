#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail

root="$(cd "$(dirname "$0")/../../../.." && pwd)"
main="$root/src/jdk.m3.collections/share/classes/jdk"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

mkdir -p "$work/classes" "$work/native"
javac --release 21 -Xlint:all -Werror -d "$work/classes" \
  "$main/m3/collections/IndexMaskCompactor.java" \
  "$main/m3/collections/DenseHash.java" \
  "$main/m3/collections/PrimitiveKind.java" \
  "$main/internal/m3/collections/bits/PrimitiveBits.java" \
  "$root/test/jdk/jdk/m3/collections/RequiredExcludedWindowContract.java"

# Same verified class bytes: Java backend and actual region-based JNI.
java -cp "$work/classes" \
  jdk.m3.collections.RequiredExcludedWindowContract

jdk_home="$(cd "$(dirname "$(readlink -f "$(command -v javac)")")/.." && pwd)"
case "$(uname -s)" in
  Linux) platform_include=linux ;;
  Darwin) platform_include=darwin ;;
  *) echo "Explicit native gate unsupported on this platform" >&2; exit 2 ;;
esac
cc -std=c11 -Wall -Wextra -Werror -Wpedantic -fPIC -shared \
  -I"$jdk_home/include" -I"$jdk_home/include/$platform_include" \
  -o "$work/native/libm3_collections_mask.$(test "$platform_include" = darwin && echo dylib || echo so)" \
  "$root/src/jdk.m3.collections/share/native/libm3collections/collections/m3_index_mask_compactor.c"

java -Xcheck:jni -Djava.library.path="$work/native" -cp "$work/classes" \
  jdk.m3.collections.RequiredExcludedWindowContract --native

echo "M3_TWO_MASK_WINDOW_JAVA_JNI_SOURCE_PASS"
