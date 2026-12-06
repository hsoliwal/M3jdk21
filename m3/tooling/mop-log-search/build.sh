#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Builds jdk.m3.search as a named module with a stock JDK 21 (merging providers/classes/module-info.java.extra
# into share/classes/module-info.java the way make/common/modules/GensrcModuleInfo.gmk does) and the
# mop-log-search tool against it. Usage: build.sh <M3JDK21 checkout> <out-dir>  (javac/java of JDK 21 on PATH
# or JAVA_HOME set). Output: <out>/mods/jdk.m3.search, <out>/tool.
set -eu
src=$1/src/jdk.m3.search; out=$2
here=$(cd "$(dirname "$0")" && pwd)
jbin=${JAVA_HOME:+$JAVA_HOME/bin/}
mkdir -p "$out/gen" "$out/mods/jdk.m3.search" "$out/tool"
{ sed -n '1,/^module jdk.m3.search {/p' "$src/share/classes/module-info.java"
  sed -n '/^module jdk.m3.search {/,/^}/p' "$src/share/classes/module-info.java" | sed '1d;$d'
  sed '1,/^ \*\//d' "$src/providers/classes/module-info.java.extra"
  echo '}'; } > "$out/gen/module-info.java"
find "$src/providers/classes" -name '*.java' > "$out/srcs.txt"
echo "$out/gen/module-info.java" >> "$out/srcs.txt"
"${jbin}javac" -J-Xmx32g -encoding UTF-8 -nowarn -d "$out/mods/jdk.m3.search" @"$out/srcs.txt"
(cd "$src/providers/classes" && find . -type f ! -name '*.java' ! -name 'module-info.java.extra' \
  -exec sh -c 'mkdir -p "$0/$(dirname "$1")" && cp "$1" "$0/$1"' "$out/mods/jdk.m3.search" {} \;)
"${jbin}javac" -encoding UTF-8 -Xlint:all --module-path "$out/mods" --add-modules jdk.m3.search -d "$out/tool" \
  $(find "$here/src/main/java" -name '*.java')
echo "built $out/mods/jdk.m3.search and $out/tool"
