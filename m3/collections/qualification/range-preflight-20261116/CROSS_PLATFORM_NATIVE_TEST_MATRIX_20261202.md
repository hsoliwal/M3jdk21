<!-- SPDX-FileCopyrightText: 2026 Contributors to the M3JDK21 qualification project -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

# CollectionViews range in the existing multi-OS source-built native JDK matrix

**Change type: test selection only. Qualification status: NOT YET EXECUTED.**

The original `.github/workflows/test.yml` already receives source-built JDK,
test and symbols bundles using the original `get-bootjdk`, `get-jtreg` and
`get-bundles` actions, then invokes `make test-prebuilt` on the installed
image and retains actual JTR files in the test-support bundle.

Add exactly two existing jtreg suites as ordinary matrix entries:

- `test/jdk/jdk/m3/collections/CollectionViewsRangeCompatibilityTest.java`
- `test/jdk/jdk/m3/collections/CollectionViewsRangeRandomizedTest.java`

The published reusable `test.yml` is invoked by `.github/workflows/main.yml`
on `linux-x64` (ubuntu-22.04), `windows-x64` (windows-2022) and
`macos-aarch64` (macos-15). This enables continuous native execution on
the actual platform images, subject to main.yml platform selection, runner
allocation and successful native build/test-bundle delivery.

Existing native success is **only Linux-x64 fastdebug at exact run**
https://github.com/hsoliwal/M3jdk21/actions/runs/46268823763
(258,140 original plus randomized assertions under normal/interpreted JVMs).
This does not establish Windows/macOS runtime or native JTR success.

This change DOES NOT modify Java methods, original test source bytes,
OpenJDK interfaces, scheduler or JNI implementation, legacy classes,
artifacts or release-admission state. It adds no new workflow dependency;
all preexisting jobs, test selections and OpenJDK copyright headers
remain intact.

**Admission requirements before Windows or macOS PASS:** independently
observed successful platform build job and native test.yml matrix jobs
for both suites, retained actual JTR `execStatus=Passed`/output markers
and source-image provenance. There is no hosted execution receipt yet.

Canonical range-specific Synexia OpenRewrite SDK remains unexecuted;
full M3JDK21 Maven/reactor, JCK/TCK/HotSpot/JNI, platform compatibility
and legacy wildcard static-import source policy remain HOLD.
## Fail-closed matrix post-test receipt

The source-owned `test.yml` now performs a separate post-test JTR audit
for each of the two new range suite selectors. It refuses zero or multiple
actual JTR files, verifies the exact original test source Git blob, requires
one assertion marker with the correct expected count, checks `execStatus`,
the `jdk.m3.collections` module and `testJDK` source-built identity,
requires the final jtreg PASS footer, and prints the JTR SHA-256.

A successful `make test-prebuilt` shell exit without the precise JTR is
therefore not a range qualification PASS. The repository's preexisting
test-support artifact packaging remains unchanged.

These post-test checks are authored and source-verified, **not yet hosted
on a passing Windows/macOS build**. Each `test.yml` matrix job executes
one suite in its default JVM mode, yielding 46 or 129,024 assertions.
Additional Windows/macOS interpreter testing is separate. No source or
binary compatibility release flag is promoted.
