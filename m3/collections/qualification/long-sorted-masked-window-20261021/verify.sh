#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
root="$(cd "$(dirname "$0")/../../../.." && pwd)"
src="$root/src/jdk.m3.collections/share/classes/jdk/m3/collections"
internal="$root/src/jdk.m3.collections/share/classes/jdk/internal/m3/collections"
native="$root/src/jdk.m3.collections/share/native/libm3collections/collections"
test="$root/test/jdk/jdk/m3/collections"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes" "$work/native"

# Compile the original parent-owned collection owners, not replacement stubs.
javac --release 21 -Xlint:all -Werror -d "$work/classes" \
  "$src/LongIterator.java" \
  "$src/LongCollection.java" \
  "$src/LongSequence.java" \
  "$src/LongList.java" \
  "$src/LongStack.java" \
  "$src/LongListSpliterator.java" \
  "$src/LongArrayList.java" \
  "$src/LongSortedSet.java" \
  "$internal/LaneSearch.java" \
  "$src/IndexMaskCompactor.java" \
  "$src/LongSortedSnapshot.java" \
  "$src/DenseHash.java" \
  "$src/PrimitiveKind.java" \
  "$src/packed/PackedLongList.java" \
  "$internal/bits/PrimitiveBits.java" \
  "$internal/packed/PackedArrayCapacity.java" \
  "$internal/packed/PackedFlatArrays.java" \
  "$internal/packed/PackedHeapAtoms.java" \
  "$internal/packed/PackedHeapGrowth.java" \
  "$internal/packed/PackedLongArrayOps.java" \
  "$internal/packed/PackedLongPowerSort.java" \
  "$internal/packed/PackedLongSortedSet.java" \
  "$internal/packed/PackedPrimitiveArrayOps.java" \
  "$internal/packed/PackedSupport.java" \
  "$test/LongSortedMaskedWindowContract.java"

java -cp "$work/classes" jdk.m3.collections.LongSortedMaskedWindowContract

jdk_home="$(cd "$(dirname "$(readlink -f "$(command -v javac)")")/.." && pwd)"
case "$(uname -s)" in
  Linux) os_include=linux; suffix=so ;;
  Darwin) os_include=darwin; suffix=dylib ;;
  *) echo "Explicit JNI gate unsupported on this OS" >&2; exit 2 ;;
esac

cc -std=c11 -Wall -Wextra -Werror -Wpedantic -fPIC -shared \
  -I"$jdk_home/include" -I"$jdk_home/include/$os_include" \
  -o "$work/native/libm3_collections_mask.$suffix" \
  "$native/m3_index_mask_compactor.c"

java -Xcheck:jni -Djava.library.path="$work/native" -cp "$work/classes" \
  jdk.m3.collections.LongSortedMaskedWindowContract --native

echo "M3_SORTED_MASKED_WINDOW_JAVA_JNI_PASS"
