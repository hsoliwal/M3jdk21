# M3JDK21 × Eclipse Platform — Post-Merge Completeness and Deposit Audit

**Snapshot:** 5 December 2026. **Nature:** append-only verification and coverage reconciliation. This supplements, **does not overwrite**, the 4 December source-bound consolidation and original proof archives.

## 1. Outcome and exact ownership

The 4 December full archive was deposited in Google Drive and GitHub and its previously draft documentation PRs have since **merged**:

- M3JDK21 [#3557](https://github.com/hsoliwal/M3jdk21/pull/3557) — merged to `master` (merge commit `eba3214343caef6b229ecfffa552182f945bfcee`), 18 paths: 13 records and 5 original/new ZIPs.
- Synexia [#20095](https://github.com/hsoliwal/com.synexia/pull/20095) — merged to `develop` (merge commit `ca9088c5602f26398abd4ba1b1c515b5b768314f`), 8 invariant/catalogue/receipt paths.
- Native Google Drive index: https://docs.google.com/document/d/1pXxHdttpI2L1UzBZMh0awVaAONfODTMOkcx3x5SAXUs/edit
- Drive consolidated folder: https://drive.google.com/drive/folders/1nvQM7C7lBBBsiIkjqpcCXXSgmBix9NHN
- Drive full archive: https://drive.google.com/file/d/1crAxKaHnKEiIERhit5_3Fa8IJoMLbWHt/view

**M3JDK21 remains the original integrated Java 21/JDK/HotSpot/JNI product; it is never an M3+JDK adapter.** Synexia owns recipe research and source-sealed transformations, **not** product runtime dependencies. Preserve original JDK/Eclipse/JNI API, behavior, binary, threading, serialization, GC and license contracts.

## 2. Recovered candidate matrix missing from the dated Drive set

The canonical **109-row** Eclipse gap matrix was linked in the 4 December archive, but not previously copied as a dated searchable Google Drive document. It is now deposited as:

- Frozen source Google Doc: https://docs.google.com/document/d/1QPVn3T8ZYUM4hWWZNUHJAUHtE8GdOFTxIGMx1SpKSos/edit
- Source repository: `hsoliwal/com.synexia`, frozen original commit `d7ba4e7ddb161a648e62798eb8a5c2ade0cc55df`, path `docs/M3-SCALE/runs/20261021-eclipse-jdk-gap-pass/M3_ECLIPSE_CAPABILITY_MATRIX.tsv`.
- Original Git blob: `670920ca2e875cb4fad0f53775438c350466e3d1`. 109 data rows plus header, 22,700 source characters. The 110 Google Docs paragraphs were reconstructed with their newline separators and verified **text-identical** to the complete original source.
- Matrix is a **candidate/contract census**, not 109 completed product implementations, tests or shipped bundles. Canonical Synexia source remains the source of truth; the Drive document is a frozen read-only-source snapshot.

## 3. Reconciliation of the historical PR counts

The immutable 4 December `PR_LEDGER.tsv` contains **20 rows**: **18 merged directly**, **1 GitHub-merged to a feature branch** (M3JDK21 #3374; original runtime presence verified separately), and **1 closed/unmerged** (M3JDK21 #1764). It must not be misreported as 20 direct-to-master implementations.

Adding the two since-merged archive PRs #3557 and #20095 gives **22 tracked records** in this selective conversation audit: 20 direct-merger records, 1 feature-branch merger, and 1 closed/unmerged. This is **not an exhaustive census** of the user's thousands of other PRs. The `STATUS_DELTA_20261205.tsv` includes only the eight PR statuses actually rechecked on 5 December; other historical rows retain their 4 December evidence date.

## 4. Current installed-source and archive readback

On 5 December 2026, source lookups observed:

- `hsoliwal/M3jdk21` `master` `6bf94c8f50e17185e01e5709f9739855b8ac78a7`.
- `hsoliwal/com.synexia` `develop` `d7ba4e7ddb161a648e62798eb8a5c2ade0cc55df`.
- Eclipse aggregator `master` `1a94ba0d0d5084c842416c416338bb89ac7e456c`.
- Original current owner `src/jdk.m3.collections/share/classes/jdk/m3/collections/M3ArrayDeque.java`, Git blob `aa8b45d96c3b7ed3e3f5ceed258b33f0613edbf9`: paired `Object[]` / `byte[]` lanes, `copySurvivorRun`, `Long.numberOfTrailingZeros` word scan and `selectedPhysicalIndicesFromAdmitted` all still present.
- M3JDK21 merged archive README blob `49f6b561b83e659e51192feb208597c75683b521` and original 20-row ledger blob `19bc347d1784f309efd440c686c110a5d15fbaba` were read from `master`.
- Synexia merged canonical invariant README blob `9705d754545547a5c1f64d9e0ab4b34c680359c1` was read from `develop`.
- Unmodified full 4 December ZIP SHA-256 `2ce711553c5936b341e1203fc8041fd661e53c7c0b99f44f036dc677e9ea6bdf` (77,359 bytes): ZIP CRC passed and **16/16** internal `MANIFEST.sha256` entries matched.

These are **source/readback and archive integrity observations**, not full built-JDK or Eclipse release certification.

## 5. Everything discussed — coverage and nonclaims

The 4 December full archive includes the substantive technical requirements for:

- Native **single M3JDK21** distribution; `java.base`, `java.desktop`, `jdk.m3.collections`, M3FS, JNI, compiler/JDT/M3AST and original SWT/Eclipse owners.
- Dynamic `Object[]` and primitive arrays, physical and logical offsets, `byte[]`/`long[]` masks, identity vs equality, wrapper/snapshot semantics, filtered and navigable sorted collection contracts, rank/select, GC/facade lifetime and bounded viewport.
- Java default `Runnable`/`Callable`/`ExecutorService` monitored jobs, Futures, scheduling, timeouts, cancellation and Eclipse `JobManager` contracts.
- M3FS/EFS resources, streams, workspace deltas, native metadata batches, marks, files and I/O.
- Full Eclipse 12 Gitlinks / 17 top-level modules: Equinox/OSGi, JDT/ECJ/debug, PDE, p2, SWT/JFace/E4/Nebula/GEF, releng/products; platform-native/Android/iOS are explicitly gated.
- Deterministic per-file M3Scale **freeze → atomize → patternize → problem-category catalogue → verified source-sealed Maven/OpenRewrite recipe → product receiver → release gate**; exact Git SHA and UTF-8 SHA-256; no force rewrite of historical registries.
- LeetCode, HackerRank, GeeksforGeeks and GitHub donor taxonomy/comparison while respecting copyright/license provenance. Original first-party algorithms take priority.
- The 22 algorithm categories, 19 major requirement families, relevant source/PR links, four historical proof ZIPs and explicit failed/pending acceptance.

**Scope boundary:** This is a comprehensive *technical discussion and evidence consolidation*, **not a verbatim export of every chat message**, every file ever discussed in other chats, private Gmail/Google Drive material, every remote GitHub PR patch or entire Eclipse source tree. The original code remains in the linked repositories/PRs; private sources and donor copyrighted code are not silently recopied into the public product. No full installed-JDK image, Android/iOS SWT, all-Eclipse/Tycho, JNI parity, Equinox TCK or p2 release result is claimed.

## 6. Test/release gates still pending

1. Full initialized 12-Gitlink and nested reactor source scan at the pinned Eclipse aggregator.
2. Positive-discovery `Recipe.run` / Maven/OpenRewrite JUnit for each canonical crate and fixed-point/drift refusal.
3. Source-built M3JDK21 `javac` / jtreg / JCK, binary API, serialization, locking, module and installed-image parity.
4. Real C/C++ JNI `-Xcheck:jni` cross-platform tests and allocation/GC/provenance; JDK/native symbols.
5. Eclipse EFS/workspace/markers, Java compiler/JDT, OSGi Equinox TCK, Tycho `verify`, SWT/JFace/E4/GEF native UI, PDE API baseline, p2 install/update/rollback and final release artifacts.

No unseen test should be marked passed. Existing merged product code is real; release readiness is **not established** by archive checksums or GitHub merge status alone.

## 7. Preservation rule

This supplement does **not mutate the 4 December historical archive or its SHA-256 manifest**, does **not copy private Synexia implementation code into the public product**, and does **not change any Java/JNI production class**. It is append-only provenance and post-merge status information.
