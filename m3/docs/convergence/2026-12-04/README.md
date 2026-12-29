# M3JDK21 × Eclipse Platform — Full Discussion Consolidation

**Snapshot:** 4 December 2026. **Status:** consolidated *requirements, decisions, source references, already-submitted code, algorithm categories, recipes, proof receipts, and remaining qualification*. It is **not** a claim that every Eclipse Platform bundle is implemented, released or certified.

## Non-negotiable product identity

**M3JDK21 is the single integrated Java 21 / HotSpot / JNI SDK product. It is never “M3 + JDK,” an external compatibility layer, a second runtime, or a requirement to install Synexia alongside the product.** Public JDK and Eclipse APIs retain their identity; internal atoms may be replaced only under their original contracts. M3 sources and newly admitted SDK capabilities live in the product's original module owners. `com.synexia` and other non-public convergence repositories are laboratories holding exact-source recipes, empirical comparisons, donor rights, tests, failures and qualification history; the product receives only reviewed materialized outputs.

The user's repeatedly stated collection invariant is one authoritative **dynamic array / primitive array-of-structures-or-structures-of-arrays owner**, with **physical offsets, logical indices, bitmasks for object/slot state, and lazy views**. Do not recreate Entry/Node objects merely to implement a different view, and do not copy payloads unless the external contract requires a snapshot, independent lifetime, isolation or stable serialization. Primitive `int[]`, `long[]`, `byte[]`, and parallel arrays are preferred for indexes, paths, masks, ranking, sorting, filtering, and bulk JNI boundaries. Byte and long bitmap widths remain explicit; preserve full-width mask operations and compare signed/unsigned representations correctly.

## Published code, not just plans

Verification against GitHub on 2026-12-04 confirms that the pertinent November product/code and canonical recipe PRs in `PR_LEDGER.tsv` show `merged=true`. They include native-backed EFS paginated cancellation, Java 21 monitored task submission and bulk execution, Java `ChangeJournal` bounded snapshots, array-mask compaction, filtered/sorted parent-owned view invalidation, M3FS metadata batching, `jdk.m3.collections.M3ArrayDeque` aligned ring-span copy/clear, JNI reuse of selected ordinals without redundant full input arrays, and word-scanned survivor-run compaction. One historical composite PR, M3JDK21 #1764, was closed **without merging**; never treat its proposal as delivered. A merge to a feature branch is not automatically proof that code reached `master`; verify original runtime source. `M3ArrayDeque` current `master` was checked and retains mask-run, aligned-span, and native-ordinal code.

### Linked authoritative work

- Product: https://github.com/hsoliwal/M3jdk21 (current master at snapshot `7a03e465f7523a6e275a34a977eef805da2ce74f`)
- Canonical recipe workspace: https://github.com/hsoliwal/com.synexia (`develop` snapshot `99f1277c6a956096866b6df0109649668436f6a4`)
- Full Eclipse build aggregator: https://github.com/hsoliwal/eclipse.platform.releng.aggregator (`master` snapshot `1a94ba0d0d5084c842416c416338bb89ac7e456c`)
- Canonical 109-family Eclipse gap matrix: https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/runs/20261021-eclipse-jdk-gap-pass/M3_ECLIPSE_CAPABILITY_MATRIX.tsv (109 capability rows; matrix is requirements evidence, not implementations)
- Full source-scope recipe: https://github.com/hsoliwal/com.synexia/pull/12853
- Core Eclipse gap/viewport receiver: https://github.com/hsoliwal/M3jdk21/pull/1744

## Contents / use

1. `PRODUCT_AND_RECIPE_INVARIANTS.md`: exact design and source transformation laws.
2. `ECLIPSE_PLATFORM_COVERAGE.md` and `ECLIPSE_GITLINKS.tsv`: all Platform family areas; 12 Gitlink SHAs and 17 top-level modules; explicit missing acceptance.
3. `ALGORITHM_CATALOGUE.tsv`: searchable problem-category/donor/candidate/rejection/proof ledger.
4. `BEHAVIORAL_ATOM_PROTOCOL.md`: serial file-by-file source-sealed OpenRewrite algorithm; validation boundaries.
5. `PR_LEDGER.tsv`: verified PR states and source status at the snapshot date.
6. `EVIDENCE_AND_RELEASE_GATES.md`: what was genuinely exercised, what is only a proof fixture, and what has NOT run.
7. `PRIORITIZED_IMPLEMENTATION_PLAN.md`: receiver owners and exact acceptance order.
8. `DISCUSSION_REQUIREMENTS_TRACE.tsv`: explicit mapping of every major request family to disposition.
9. `PROVENANCE_AND_DESTINATIONS.md`: Git/Drive sources and archive checksums.
10. `proof_archives/`: four original user-visible proof ZIPs preserved **byte-for-byte**; each member CRC checked. These are artifacts from earlier turns, not refreshed proof runs on 4 December.

## Proof/status vocabulary

`MERGED_SOURCE` = a PR is merged; `SOURCE_PRESENT` = original named code verified at current master; `LOCAL_ORACLE_PASS` = standalone Java 21 proof did execute previously (not equivalent to installed image); `TARGET_TEST_PENDING` = no new source-built product test receipt; `OSGI/TYCHO_PENDING`, `JNI_PENDING`, `UI_NATIVE_PENDING`, `RELEASE_PENDING` remain mandatory. `SOURCE_MISSING` or `CENSUS_PENDING` means no safe coverage claim. Merged PRs do **not** imply a passed full JDK test matrix.

**Publication goal:** the substantive technical content of this discussion is now preserved as a deterministic, cross-linked set of files; no secret from private email, files or other projects is silently copied into the public M3JDK21 repository.
