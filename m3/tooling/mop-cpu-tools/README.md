<!-- SPDX-License-Identifier: Apache-2.0 -->
# M3 MOP CPU tools

This parentless Java 21 Maven project collects the MOP verifier's CPU tooling in one JDK-only suite. The tools use
the JDK, `java.util.regex` and the public `javax.tools` / `com.sun.source` compiler API. Nothing else runs: no
model, no network, no shell. They port the 2026-12-06 MOP harness prototypes (shell, ripgrep and ad-hoc Java) into
package `jdk.m3.tooling.mop`. The source, tests, catalogues and documentation are original first-party Synexia work,
Copyright 2026 Hitesh Soliwal and contributors, under Apache-2.0; see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE).
The Java runtime portion has no third-party dependencies, and JUnit is test-scoped only. The design rows are in
[`DESIGN.tsv`](DESIGN.tsv).

| Tool (`java -jar … <tool>`) | Class | Purpose |
|---|---|---|
| `bllse` | `BuildLogExtractor` | Structured diagnostics from javac (plain and `-XDrawDiagnostics`), Maven, gcc/clang, MSVC, Checkstyle, PMD, SpotBugs, ESLint and location-less failures |
| `census` | `PatternCensus` | Rule-table regex census over a source tree, with M3 / UPSTREAM / VENDORED owner counts |
| `evaluate` | `CandidateEvaluation` | Exhaustive differential evaluation of hand-rolled idioms against canonical JDK candidates |
| `chain` | `ContextChainLedger` | Zex69 context-chain ledger over lane slots |
| `atoms` | `ShardedAtomCensus` | Sharded method-atom census with EXACT / LOGIC / STRUCTURE / SIMHASH planes |
| `deps` | `JavaDependencyCatalogue` | Source type/import catalogue, direct edges and reverse impact closure |

## Build and run

```sh
mvn -B -ntp -f m3/tooling/mop-cpu-tools/pom.xml verify
J=m3/tooling/mop-cpu-tools/target/m3-mop-cpu-tools-0.1.0-SNAPSHOT.jar
java -jar $J bllse BLLSE.tsv [--dedup] build1.log build2.log
java -jar $J census /work/M3JDK21 out/ --start=src            # HITS.tsv, CENSUS_BY_OWNER.tsv
java --add-exports java.base/jdk.internal.util=ALL-UNNAMED -jar $J evaluate CANDIDATE_EVALUATION.tsv \
     --exact=CANDIDATE_EVALUATION_EXACT.tsv
java -jar $J chain CONTEXT_CHAIN.tsv seed/OUTPUT_CONTRACT.tsv lanes.txt --lab=/lab --verified=laneA,laneB
java -jar $J atoms /work/M3JDK21 out/ --start=src/jdk.m3.collections --shards=80 --parallel=80
java -jar $J atoms /work/M3JDK21 out/ --start=src/jdk.m3.collections --shards=80 --parallel=80 \
     --cache-dir=/var/cache/m3-mop/m3jdk21 --stop-file=/var/run/m3-mop.stop
java -jar $J deps /work/M3JDK21 out/ --start=src --changed=src/a/Changed.java
```

Options use the form `--name=value`, and flags use `--name`. The `--add-exports` flag is a runtime flag only. It
gives the growth pair (A05) access to `jdk.internal.util.ArraysSupport.newLength`. Without it, that row is omitted
and a note is printed. Nothing is exported at compile time, because `javac --release` cannot be combined with
`--add-exports`.

On the T7920, [`scripts/run-mop-census-measured.ps1`](scripts/run-mop-census-measured.ps1) and
[`scripts/run-mop-deps-measured.ps1`](scripts/run-mop-deps-measured.ps1) run the child JVM at BelowNormal priority and
record wall time, process CPU, sampled peak working set, exit code and command. Use one stable D: source copy and cache
directory for cold, fresh-process and changed-batch passes; use a new output directory for every pass. Both scripts
refuse a pre-existing stop file and leave persistent Windows settings untouched. The census cache checks the stop file
cooperatively between source files; the dependency runner terminates the child JVM if a stop file appears.

## Determinism and proof claims

- **BLLSE**: Each line is trimmed and stripped of ANSI colour codes, then tested against an ordered dialect table.
  The first dialect that matches the whole line wins. Location-less diagnostics (`error: module not found: m`,
  `error: invalid flag`, `error: file not found`, `[ERROR] Failed to execute goal`, `[ERROR] Plugin … could not be
  resolved`, `BUILD FAILURE`) become records
  with an empty file, line and column, plus a rule id. A rule the tool printed wins. Next comes a javac lint key,
  Raw javac diagnostics (`-XDrawDiagnostics`) keep the full key as the rule (`compiler.err.cant.resolve.location`;
  doclint `compiler.warn.proc.messager` gets `/dc.*` when the message names a `dc.*` key); `compiler.err` is ERROR,
  `compiler.warn` WARNING, `compiler.note`/`compiler.misc` INFO, and `- compiler.…` lines are location-less.
  then the dialect's fixed rule, then a slug of the message head. Deduplication uses `(file, line, rule)`;
  location-less records use `(log, rule, message)` instead. Claim: extraction is a pure function of the log bytes.
  The JUnit root arrow form `=> java.lang.StackOverflowError` is a location-less error; quoted copies and `Caused by:` lines are not promoted as roots, and repeated lines remain separate unless `--dedup` is requested. Limit: dialect coverage is the table in `LogDialect`; this rule is line-local and does not reconstruct nested cause trees. In ESLint's compact form, the last word is taken as the rule.
- **Census**: Each file is searched whole (multi-line). Every covered line counts once per rule, which matches
  `rg -U -P -n`. Expressions are compiled with `UNICODE_CHARACTER_CLASS`, as ripgrep's PCRE2 mode compiles them. The
  default file set is ripgrep's `java` type (`*.java, *.jsp, *.jspx, *.properties`). Binary files (NUL bytes) are
  skipped. Claim: for M3JDK21 master `7a347bb8` `src/`, all 20 rules give per-owner counts equal to the ripgrep run.
  The 4,464 (rule, path, line) hits are identical, from 28,749 files. Limit: Java regex and PCRE2 agree only on the
  common subset that the bundled rules use. Gitignore rules are not applied (none apply under `src/`).
- **Candidate evaluation**: Every input of the domain is evaluated. Chunks are scanned in parallel and merged in
  domain order, so the result is exact and independent of thread count: the exact divergence count, plus the
  smallest divergent inputs. Claim: the 35 rows reproduce the prototype report exactly (counts capped at `>=1000000`
  as before, same first inputs). `--exact` also writes the uncapped counts. Limit: structured binary domains fix one
  operand per row. They are exhaustive in the other operand only.
- **Context chain**: `event_id` is `sha256(lane|previous|context)[0:16]`, and the status rule is RUNNING / SEALED /
  VERIFIED. Claim: with the same inputs, the output is byte-identical to the shell ledger of 2026-12-06. Limit: the
  status reflects the slot files at run time.
- **Atom census**: The manifest is in C-locale byte order, shard `i` is `floor(i*k/n)`, shards are scanned in
  parallel, and fan-in is serial. The global outputs do not depend on shard or thread count (tested). Claim: for M3JDK21
  `src/`, the manifest and the 320-shard plan are byte-identical to the shell batch. EXACT plane: SHA-256 of the
  declaration's source span with CRLF read as LF. On `src/jdk.m3.collections` it agrees with the Maven CodeClustering
  EXACT plane for 158,426 of 158,426 Java method atoms. STRUCTURE (pre-order node kinds) also agrees on every atom
  joined by `(path, line, end_line, name)`. LOGIC and SIMHASH are defined differently: literal values are abstracted
  here and kept by CodeClustering. Never compare those two planes across tools. Limit: the default scanner is
  Java-only; C/C++ files in a manifest yield no atoms. Equal SimHash values are candidates, never proof of
  equivalence.

The verification receipts (BLLSE parses of every compile and test log, the diffs above) are in the delivery lane's
`VERIFY_CONTRACT.tsv`. They are not part of this tree.

## Incremental atom reuse

`atoms` keeps its original full-scan behavior when `--cache-dir` is omitted. When supplied, the tool fingerprints every
manifest file by SHA-256 and reuses the validated per-file TSV for an unchanged path and source hash. Only cache misses
are sent to the compiler parser. A changed or corrupt entry is rescanned and atomically replaced. Persistent reuse requires
a nonblank scanner cache identity, separate from the display name, that changes with scanner semantics or output-affecting
configuration. The built-in javac scanner identity includes its algorithm version and running JDK version. Scanners without
an explicit identity are always scanned and never read or write persistent cache entries. Cache format v2 separates these identities and verifies atom-row SHA-256 before reuse; malformed or modified rows are rescanned. Keep one writer per cache folder. Root-relative paths reject traversal and symbolic links at every component at validation time. The manifest,
full-scan atom, incremental atom and dependency paths apply the same check. The source tree must remain stable while
path-based compiler APIs consume files; this point-in-time check is not a descriptor-based defense against a hostile
process swapping path components between validation and open.

The run writes `SOURCE_CACHE.tsv` with the source hash and `CACHE_HIT` or `SCANNED` result for every file, plus
`CACHE_SUMMARY.tsv` with file counts and fingerprint/parser/validation/total logical bytes. Fingerprinting still reads
every source byte; `parser_bytes` shows the bytes submitted only for cache misses; `validation_bytes` records the second
hash read that rejects a source changed during parsing. Global atom and cluster outputs are reassembled in the existing
canonical order, so cache use does not change output semantics. Cache output is a performance hint only; it does not
decide Maven scheduling or test execution.

`--stop-file` is optional and requires `--cache-dir`. When the file exists, the scan stops before starting more source
work. Completed per-file entries remain valid checkpoints; the aggregate output is not published for a stopped run.
Remove the stop file and rerun with the same cache directory to resume by content hash.

## Java dependency catalogue

`deps` parses the manifest with the JDK compiler tree API without classpath resolution or annotation processing. It
writes declared source types and imports, source-local dependency edges, and (when `--changed` is supplied) the
breadth-first reverse impact closure. Exact imports and static-import owners resolve to source declarations. Wildcard
imports and same-package references are labelled as name-match evidence because this syntax-only pass does not perform
symbol binding. Fully qualified type uses are recorded separately. `EXTERNAL_OR_UNRESOLVED` imports may be external to
the source corpus or refer to malformed source; they are not asserted to be missing.

The durable TSVs are `SOURCE_TYPES.tsv`, `SOURCE_DIGESTS.tsv`, `IMPORTS.tsv`, `DEPENDENCIES.tsv`,
`AFFECTED_DEPENDENTS.tsv` and `DEPENDENCY_SUMMARY.tsv`. The summary separates fingerprint, parser and validation bytes
and lists direct and transitive impact counts. Impact rows include the changed source at distance zero, direct
dependents at distance one and transitive dependents at their shortest known distance. This catalogue is a
conservative review aid; it does not authorize Maven skips or replace compilation and test selection. `--changed`
accepts comma-separated root-relative paths and validates that each belongs to the scanned manifest.
