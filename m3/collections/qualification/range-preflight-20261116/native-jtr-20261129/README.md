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

## Reproduce this independent source-owned check

Download the exact ZIP artifact named
`m3-range-native-jtreg-46268823763-1` from the run linked above,
preserving the original downloaded ZIP bytes. For example, use GitHub's
Actions artifact download UI rather than copying a summary or re-zipping
the extracted files. Then run, from the repository root:

```bash
python3 m3/collections/qualification/range-preflight-20261116/native-jtr-20261129/verify_dual_native_jtreg.py \
  /path/to/m3-range-native-jtreg-46268823763-1.zip --self-test
```

The verifier was originally published with Git blob
`e86f98255ff08e3fe0682218c35ab990059205ac` and has since been
strengthened on this draft branch (source blob
`4f4096622c8cab0349b0b8a774da7487d2c877f5`). Both versions need
only Python 3's standard library. It rejects an altered outer ZIP digest,
unexpected/duplicate/missing archive members, mismatched per-JTR hashes,
absent source-built image/module identity, missing stdout markers and
false-success build/jtreg records. `--self-test` now performs thirteen intentional in-memory tampering
checks (the original historical receipt correctly recorded ten).
The script's SHA/identity pins intentionally permit only this historical
artifact, not an arbitrary newer run that has not been qualified.

## Additional executed-JVM-mode attestation

The evidence verifier now checks the **actual JVM command recorded in each
JTR**: normal executions must omit the interpreter VM option, while both
interpreter-mode JTRs must contain a standalone `-Xint` argument in the
recorded Java invocation. A `test.java.opts` property or mode label alone
is not sufficient evidence.

The self-test now contains an **eleventh deliberate tampering case**: it
removes the executed `-Xint` command argument and **recalculates the
corresponding JTR SHA-256 in the JSON receipt**. The archive must still be
refused. This controls false interpreter evidence even when ordinary
per-JTR hash checks match. The historical `RECEIPT.json` correctly records
ten negative controls performed at its original publication; it is not
retroactively edited by this new verifier hardening.

This is read-only verification logic. It does not change the frozen native
JTR artifact, Java methods, installed product image, canonical OpenRewrite
recipe or release-admission flag.

## Scope the JVM-mode check to the actual main action

The archive verifier now isolates the single `#section:main` and its
`----------rerun:` command, confirms a source-built `/bin/java` invocation,
and checks exactly one standalone `-Xint` for interpreted mode (zero for
normal mode) **inside that actual Java command**.

The new **twelfth tampering control** removes the executed `-Xint`,
adds a fake standalone `-Xint` elsewhere in the JTR, and recalculates
the receipt's per-JTR SHA-256. Whole-file searches could incorrectly
accept this fabrication; the command-scoped check must reject it.

The original frozen native ZIP and published historical receipt stay
unaltered. This is test-only hardening, not an installed-JDK rerun
or any broader release qualification.

## Require the flag inside actual Java arguments, not the environment

A further independently reproduced forged JTR left one standalone `-Xint`
inside the **rerun environment preamble**, before the recorded `/bin/java`
line, while removing the flag from the executed JVM arguments. The receipt
was given a recomputed matching JTR hash, and the previous verifier accepted
it. The corrected verifier now finds the unique source-built `/bin/java`
line, the unique `MainWrapper` entrypoint and checks interpreter flags only
between those bounds. Environment and compiler lines cannot supply VM mode.

The **thirteenth deliberate negative control** constructs precisely this
pre-Java forged `-Xint` and rebases its proof digest. The source-owned
test must reject the fake while continuing to accept all four original
native JTRs. Independent local equivalent-parser execution passed all
13 controls; hosted verification remains a separate gate.

The historical ZIP, historic `RECEIPT.json`, product Java and jtreg tests
are not changed by this hardening.
