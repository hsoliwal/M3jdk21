#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# M3 primitive multi-lane receipt. Output only to one target under current crate.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REPO="$(cd "$ROOT/../../.." && pwd)"
JAVA_BASE="$REPO/src/java.base/share/classes"
MAIN="$JAVA_BASE/jdk/m3/regexcursor"
INDEX="$JAVA_BASE/jdk/internal/mindex/M3TokenIndex.java"
TEST="$REPO/test/jdk/jdk/m3/regexcursor"
NATIVE="$ROOT/src/test/native/M3StaticGrammarLexiconJni.c"
OUT="$ROOT/target/m3-token-cursor-seek-locality-20261102"
if [ -e "$OUT" ]; then echo 'REFUSE occupied output' >&2; exit 3; fi
# Rebind the renamed cursor and its fork-only support and JNI owners.
sha256sum -c - <<EOF || { echo 'REFUSE source drift' >&2; exit 4; }
1b1450907d1a8437b5c8ead3a35013da43384107b6cea9daeaa507e1f3c0ae2e  $MAIN/TokenCursor.java
606ca90bece15f486485fbc6749ed50ccdf6bcb3f18bdfd5b26784c4f4b0fb16  $INDEX
51f0fd5c2ced806b3dc54f5cd7418c32f4187bb68dee4cb1dcdca2ce9921df1f  $NATIVE
EOF
STAGE="$OUT/java-base-source"
mkdir -p "$OUT/classes" "$OUT/logs" "$STAGE/jdk/m3/regexcursor" "$STAGE/jdk/internal/mindex"
cp "$MAIN"/*.java "$STAGE/jdk/m3/regexcursor/"
cp "$INDEX" "$STAGE/jdk/internal/mindex/"
# STRICT: lint/compile before any runtime/proof tests.
javac --release 21 -encoding UTF-8 -Xlint:all -Werror -d "$OUT/classes" \
  --patch-module java.base="$STAGE" \
  "$STAGE/jdk/m3/regexcursor"/*.java "$STAGE/jdk/internal/mindex/M3TokenIndex.java" \
  > "$OUT/logs/01-javac21.log" 2>&1
javac --release 21 -encoding UTF-8 -Xlint:all -Werror -cp "$OUT/classes" -d "$OUT/classes" \
  "$TEST/TokenCursorSeekLocalityProof.java" \
  "$TEST/TokenCursorSeekLocalityBench.java" \
  "$TEST/TokenCursorMultiLaneProof.java" \
  "$TEST/TokenCursorMultiLaneBench.java" \
  "$TEST/TokenCursorSingleLaneProof.java" \
  "$TEST/GrammarCompleteCursorProof.java" \
  "$TEST/GrammarTokenProjectionProof.java" \
  "$TEST/CompleteTokenProjectionProof.java" \
  "$TEST/StaticGrammarLexiconProof.java" \
  "$TEST/StaticGrammarLexiconNativeProof.java" \
  "$TEST/GrammarTokenProjectionNativeProof.java" \
  > "$OUT/logs/01-javac21-tests.log" 2>&1
# Stage 2: strict C17 JNI compile before any Java proof or native runtime.
JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
gcc -std=c17 -O2 -fPIC -shared -Wall -Wextra -Wpedantic -Werror \
  -I "$JAVA_HOME/include" -I "$JAVA_HOME/include/linux" \
  "$NATIVE" \
  -o "$OUT/libm3grammar.so" > "$OUT/logs/08-gcc-c17.log" 2>&1
java -ea -Xmx768m --add-exports=java.base/jdk.internal.util=ALL-UNNAMED -cp "$OUT/classes" jdk.m3.regexcursor.TokenCursorSeekLocalityProof > "$OUT/logs/02-seek-oracle.log" 2>&1
java -ea -Xmx768m --add-exports=java.base/jdk.internal.util=ALL-UNNAMED -cp "$OUT/classes" jdk.m3.regexcursor.TokenCursorSeekLocalityBench > "$OUT/logs/02-seek-bench.log" 2>&1
java -ea -Xmx768m --add-exports=java.base/jdk.internal.util=ALL-UNNAMED -cp "$OUT/classes" jdk.m3.regexcursor.TokenCursorMultiLaneProof > "$OUT/logs/02-multilane-proof.log" 2>&1
java -ea -Xmx768m --add-exports=java.base/jdk.internal.util=ALL-UNNAMED -cp "$OUT/classes" jdk.m3.regexcursor.TokenCursorSingleLaneProof > "$OUT/logs/03-single-lane-proof.log" 2>&1
java -ea -Xmx768m --add-exports=java.base/jdk.internal.util=ALL-UNNAMED -cp "$OUT/classes" jdk.m3.regexcursor.GrammarCompleteCursorProof > "$OUT/logs/04-complete-cursor.log" 2>&1
java -ea -Xmx768m --add-exports=java.base/jdk.internal.util=ALL-UNNAMED -cp "$OUT/classes" jdk.m3.regexcursor.GrammarTokenProjectionProof > "$OUT/logs/05-projection.log" 2>&1
java -ea -Xmx768m --add-exports=java.base/jdk.internal.util=ALL-UNNAMED -cp "$OUT/classes" jdk.m3.regexcursor.CompleteTokenProjectionProof > "$OUT/logs/06-complete-admission.log" 2>&1
java -ea -Xmx768m --add-exports=java.base/jdk.internal.util=ALL-UNNAMED -cp "$OUT/classes" jdk.m3.regexcursor.StaticGrammarLexiconProof > "$OUT/logs/07-lexicon.log" 2>&1
java -ea -Xcheck:jni -Xmx768m --add-exports=java.base/jdk.internal.util=ALL-UNNAMED -cp "$OUT/classes" \
  jdk.m3.regexcursor.GrammarTokenProjectionNativeProof "$OUT/libm3grammar.so" > "$OUT/logs/09-jni-checked.log" 2>&1
java -ea -Xint -Xcheck:jni -Xmx768m --add-exports=java.base/jdk.internal.util=ALL-UNNAMED -cp "$OUT/classes" \
  jdk.m3.regexcursor.GrammarTokenProjectionNativeProof "$OUT/libm3grammar.so" > "$OUT/logs/10-jni-interpreted.log" 2>&1
sha256sum "$OUT"/logs/*.log > "$OUT/logs/SHA256SUMS.txt"
for f in "$OUT"/logs/{02-seek-oracle,02-seek-bench,02-multilane-proof,03-single-lane-proof,04-complete-cursor,05-projection,06-complete-admission,07-lexicon,09-jni-checked,10-jni-interpreted}.log; do tail -1 "$f"; done
echo 'M3_SEEK_LOCALITY_FULL_ISOLATED_PASS'
