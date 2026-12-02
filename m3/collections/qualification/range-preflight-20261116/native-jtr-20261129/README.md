<!-- SPDX-FileCopyrightText: 2026 Contributors to the M3JDK21 Project -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

# Original and randomized CollectionViews native jtreg — independently checked

**Qualification date:** December 2, 2026  
**Scope:** One exact Linux-x64 **source-built M3JDK21 fastdebug image**,
not the current HEAD's entire release.

Run: https://github.com/hsoliwal/M3jdk21/actions/runs/46268823763
(head `e35030bb217b0978803f433c2d75ab2870757edb`, success).

Actual GitHub Actions artifact `m3-range-native-jtreg-46268823763-1`,
artifact ID `15317521331`, ZIP SHA-256:
`d0adb2ed5238c976c26b591d2b2899ee612b7f039a93e09b1e58f5c71be2bf8d`.

The artifact was downloaded and checked independently on **December 2, 2026**,
not merely inferred from the GitHub success badge. It contains four original
`.jtr` files, four original `test-prebuilt` logs and two execution-proof JSON
files. All four JTRs have `execStatus=Passed. Execution successful`, the
required `@run main/othervm` source test identity and
`jdk.m3.collections` module, source-built JDK fastdebug identity, exactly
one per-test success marker and a final
`test result: Passed. Execution successful`. SHA-256 of each JTR matches
its corresponding recorded proof JSON; the source Git blobs match the
M3JDK21 product/test identities.

| Test | Normal | `-Xint` | Combined |
| --- | ---: | ---: | ---: |
| `CollectionViewsRangeCompatibilityTest` | 46 | 46 | 92 |
| `CollectionViewsRangeRandomizedTest` | 129,024 | 129,024 | 258,048 |
| **Total** | **129,070** | **129,070** | **258,140** |

An independent read-only Python verifier was also exercised against the
exact artifact and ten deliberate tampering cases: altered outer hash,
missing/duplicated/extra ZIP members, forged passing footer, changed
randomized count, wrong test blob, JTR hash drift, removed source-built JDK
identity and missing build success. All ten were refused.

See `RECEIPT.json` for every immutable source, run and JTR digest. That
manifest's explicit `unproven` fields MUST remain true until independently
qualified. This receipt is **not** a replacement for the actual
`M3HashPinnedJavaSnapshotRecipe` SDK run, historical Synexia provenance,
source-compatibility policy, a complete JCK/JNI suite, Windows/macOS images,
or full M3JDK21 release certification.

The preexisting source-built range tests and CI are unchanged by this
historical evidence publication. No production Java files were modified.
