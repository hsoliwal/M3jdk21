#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Runs LogSearchCli from a build.sh output: run.sh <out-dir> <subcommand> [options]  (see LogSearchCli).
# Heap/direct sizes follow the 2 TB host of lane 11; override with LOGSEARCH_JAVA_OPTS.
set -eu
out=$1; shift
jbin=${JAVA_HOME:+$JAVA_HOME/bin/}
exec "${jbin}java" ${LOGSEARCH_JAVA_OPTS:--Xmx256g -XX:MaxDirectMemorySize=512g -XX:ActiveProcessorCount=80} \
  --module-path "$out/mods" --add-modules jdk.m3.search -cp "$out/tool" jdk.m3.tooling.logsearch.LogSearchCli "$@"
