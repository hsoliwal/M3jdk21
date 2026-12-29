# Evidence, Reproducibility, CI, and Release Acceptance

**Captured at 2026-12-04.** This file deliberately separates *previously executed local checks*, *merged source*, *newly verified repository identity*, and *not yet run acceptance*. No claim of an ongoing background verifier or scheduled CI monitoring is made.

## Evidence already present in historical proof artifacts

| Source | Prior observation | Meaning / limitation |
|---|---|---|
| Eclipse inventory `m3-eclipse-platform-coverage-verified-20261021.zip` | Java 21 synthetic Git/source scanner **25 checks passed**; exact pinned 12 Gitlinks/17 modules | Does not represent a run against the entire live initialized aggregator |
| Executor `m3-executor-bulk-20261118-handoff.zip` | Java 21 standalone delegate fixture, **52 counted checks** after race correction; other worker assertions | Does not compile an installed M3JDK21 binary or run the exact jtreg in product |
| Deque/JNI `m3jdk21-deque-array-mask-jni-proof-20261118.zip` | Prior generic deque physical-ring JIT and interpreter differential and native ordinal logical projection | Not actual native JNI platform proof |
| Masked runs `m3jdk21-deque-masked-runs-20261124.zip` | Prior independent oracle **191,422 JIT** / **4,480 interpreter** physical-ring scenarios, **9,636** local public-API scenarios | Does not certify the full M3JDK21 module or installed image |
| GitHub PR list | 19 specific PR states rechecked on 2026-12-04; **18 merged, 1 unmerged** | A GitHub merge ≠ master functionality if merged to feature stack; exact source readback required |
| Current `M3ArrayDeque` Git blob `aa8b45d96c3b7ed3e3f5ceed258b33f0613edbf9` | Current master contains `copySurvivorRun`, `Long.numberOfTrailingZeros`, `selectedPhysicalIndicesFromAdmitted`, and the single state byte lane | Direct source-presence evidence for this owner only; no new runtime benchmark |

## Mandatory unexecuted or incompletely attested gates

- Canonical Maven/OpenRewrite `Recipe.run` for each latest recipe crate with positive test-discovery receipts, no skipping, fixed-point and refusal/negative cases under the *current* canonical toolchain.
- Current `M3JDK21` source build and target-specific Java 21 compiler/test/jtreg/JCK; complete Java SE ABI/serialization/exception/iterator compatibility with source-built image and installed binary.
- Real C/C++ JNI building and executing with `-Xcheck:jni`, native library release and architecture/ABI symbol lists, heap pressure and GC/pinning/failure cases.
- EFS/JDT/JFace/SWT/E4/Eclipse Platform and Equinox OSGi TCK and Tycho `mvn verify` suites on actual pinned submodule source. Full resource-delta, help/terminal, debug and PDE API baseline.
- Multi-platform native UI, input and accessibility parity for GTK/Linux, Win32, Cocoa/macOS; explicit additional Android NDK/iOS feasibility and native ABI tests before claiming distribution support.
- p2 update/rollback, repository metadata signatures, SDK product/site packages, installation/startup smoke, release archive SHA-256/NOTICE/legal and reproducible build.
- Well-controlled CPU/JNI throughput, GC pauses, allocation/peak RSS, pointer lifetime, O(k) overscan, cold/warm cache, large-data and adversarial input measurements (no universal speedups assumed).
- Review of any new public method, reflection, module exports and genuine Eclipse observable semantics (including callbacks before failure) that may not be preserved by a mere signature comparison.

## Required machine-readable receipt shape

`stage, original_revision, source_path, before_git_blob, before_sha256, after_sha256, canonical_recipe_id, generated_source_identity, actual_compiler, test_command, tests_discovered, tests_passed, test_artifact_sha256, native_abi_status, osgi_status, license_notice, product_pr_url, merge_target, merge_commit, installed_image_hash, status, blocker`.

Each gate should have its command/output/environment/absolute Git revision before being changed to `PASS`. The absence of a test is not a passing zero-job suite. A partially read Git/Google file must fail closed and never replace full historical registry contents.
