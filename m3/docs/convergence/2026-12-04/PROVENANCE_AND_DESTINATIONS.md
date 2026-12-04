# Provenance, Frozen Git State, Google Drive and Artifact Custody

## Repository identity snapshots taken 4 December 2026

- `hsoliwal/M3jdk21` master `7a03e465f7523a6e275a34a977eef805da2ce74f` — integrated product; original collection owner `src/jdk.m3.collections/share/classes/jdk/m3/collections/M3ArrayDeque.java` blob `aa8b45d96c3b7ed3e3f5ceed258b33f0613edbf9`; word scan/native ordinal/aligned span visible on master.
- `hsoliwal/com.synexia` develop `99f1277c6a956096866b6df0109649668436f6a4` — canonical recipe / research and 109-family Eclipse gap matrix `docs/M3-SCALE/runs/20261021-eclipse-jdk-gap-pass/M3_ECLIPSE_CAPABILITY_MATRIX.tsv` Git blob `670920ca2e875cb4fad0f53775438c350466e3d1`.
- `hsoliwal/eclipse.platform.releng.aggregator` master `1a94ba0d0d5084c842416c416338bb89ac7e456c`; `.gitmodules` blob `6c23355c6a61cd1823602cc429aa8b8b387742a6` with 12 `hsoliwal` remote URLs and Gitlinks in `ECLIPSE_GITLINKS.tsv`.
- Refs are snapshot-only: later GitHub commits can change. The aggregated contents here have not re-run every test or replaced the existing PR patch bodies.

## Existing Google Drive workspace / prior material

- Consolidation folder: https://drive.google.com/drive/folders/1nvQM7C7lBBBsiIkjqpcCXXSgmBix9NHN, inside the prior `OpenJDK21-JNI-M3` folder.
- Earlier related Drive work (not modified by this consolidation): `M3JDK21 & Synexia — Resume Ledger, Recipe Invariants and PR Census — 2026-10-19`; `M3 Atomization → Patternization → Documentation — 2026-11-18`; `M3 Source Atomization — Pinned Fleet Census — 2026-11-18`; `Synexia M3 — Additive Superset / Java-JNI Algorithm Catalogue — Scratch — 2026-10-15`; `M3JDK21 CI Evidence` folder. These are reference links, not imported private user data. See Google Drive search to resolve file IDs for editing.

## Original proof archive checksums (not regenerated)

The following four ZIPs were checked with Python's `ZipFile.testzip()` on 4 December. `PASS` means ZIP member CRC integrity, not product test verification. The historical proof log and source files are preserved byte-for-byte.

| Source artifact | SHA-256 | Bytes |
|---|---|---:|
| `m3-eclipse-platform-coverage-verified-20261021.zip` | `b59e16691d6ab39466611f37c9be251cbd60b3458ab31478783621d0e83657fe` | 24,371 |
| `m3-executor-bulk-20261118-handoff.zip` | `34036a8a0c6fcd4f686a86747db9581c97ca1d144c3c67cc0e22ca70ccb5987b` | 5,475 |
| `m3jdk21-deque-array-mask-jni-proof-20261118.zip` | `03a4c408763c6f8b763f2188ae72daba63f4f8ae7d2355b0159b3c647b55f22c` | 5,790 |
| `m3jdk21-deque-masked-runs-20261124.zip` | `efdb5a02ffe856c7e163651998b374f3fb72decf7575da1243c79dafccfdff36` | 13,336 |

## Existing Drive proof archive links

- https://drive.google.com/file/d/1UQr_YdRv0N5JuMC30ub3dlyEegkeNwoR/view (Eclipse Platform source gate).
- https://drive.google.com/file/d/1uDoYUnqpLYQ_Qex2HRJLGsdizxkvYnz9/view (Executor bulk).
- https://drive.google.com/file/d/1qFoal8nCPxwEtUchOd3xDvdjkMXZv2MJ/view (Deque/JNI ordinal).
- https://drive.google.com/file/d/1EFbmxa0QoI59YE46V4Yz7OYmrSFOd3Mw/view (Masked survivor runs).

## Custody boundaries

- This package itself is a new synthesized documentation/archival artifact, not exact complete source of every Eclipse repository, every PR or every chat token. Link originals to preserve their original copyright and history; do not silently copy entire private GitHub/Drive/Gmail sources into public M3JDK21.
- `PR_LEDGER.tsv` is a 19-PR targeted reconciliation, not an exhaustive census of thousands of historical hsoliwal PRs. The separate existing PR census documents remain authoritative for fleet-wide counts.
- Every new source mutation must use pinned original owner and canonical Synexia recipe, file-local serial application, source hashes, test results and an explicit `PENDING` for unrun gates.
