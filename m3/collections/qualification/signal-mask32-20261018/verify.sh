#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../../.." && pwd)"
MAIN="$ROOT/src/jdk.m3.collections/share/classes/jdk/m3/collections"
TEST="$ROOT/test/jdk/jdk/m3/collections"
NATIVE="$ROOT/src/jdk.m3.collections/share/native/libm3collections/collections"
BUILD="$(mktemp -d)"
trap 'rm -rf "$BUILD"' EXIT
mkdir -p "$BUILD/classes"

# Standalone source-only Java21 compile: no placeholder SDK or fabricated dependencies.
javac --release 21 -Xlint:all -Werror -d "$BUILD/classes" \
  "$ROOT/src/jdk.m3.collections/share/classes/jdk/m3/arrays/WorkMonitor.java" \
  "$MAIN/SignalOrderNative.java" \
  "$MAIN/SignalOrder.java" \
  "$ROOT/src/jdk.m3.collections/share/classes/jdk/internal/m3/collections/SignalDimensions.java" \
  "$MAIN/IndexMaskCompactor.java" \
  "$MAIN/DenseHash.java" \
  "$MAIN/PrimitiveKind.java" \
  "$ROOT/src/jdk.m3.collections/share/classes/jdk/internal/m3/collections/bits/PrimitiveBits.java" \
  "$TEST/SignalMask32Contract.java"

java -cp "$BUILD/classes" jdk.m3.collections.SignalMask32Contract
echo "JAVA_21_DIFFERENTIAL=PASS"

if [[ "$(uname -s)" == "Linux" ]] && command -v cc >/dev/null; then
  JAVA_BIN="$(readlink -f "$(command -v javac)")"
  JDK_HOME="$(cd "$(dirname "$JAVA_BIN")/.." && pwd)"
  cc -std=c11 -Wall -Wextra -Werror -O2 -fPIC -shared \
    -I"$JDK_HOME/include" -I"$JDK_HOME/include/linux" \
    -o "$BUILD/libm3signalorder.so" \
    "$NATIVE/m3_signal_order_jni.c"
  java -Dm3.collections.signal.native=true \
    -Djava.library.path="$BUILD" -cp "$BUILD/classes" \
    jdk.m3.collections.SignalMask32Contract --require-jni
  echo "JAVA_C_JNI_PARITY=PASS"
else
  echo "JAVA_C_JNI_PARITY=NOT_RUN_PLATFORM_OR_COMPILER_UNAVAILABLE"
fi
