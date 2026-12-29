<!-- SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

# CollectionViews range: real M3 module acceptance step

The Java 21 source-compatibility/oracle check in
`.github/workflows/m3-collectionviews-range-product-candidate-20261116.yml`
already compiled the full historical/current `CollectionViews` owner and
verified frozen old client linkage in a bounded stand-in classpath.

The existing `m3jdk-modules.yml` workflow builds the **real full**
`src/jdk.m3.collections/share/classes` module, including its module
descriptor, actual `CollectionViews`, `DefaultProgressMonitor`, and
dependent `jdk.m3.arrays` sources. Its helper writes the compiled module
into `$RUNNER_TEMP/m3-arrays/module`.

This additive acceptance step **reuses that built module** instead of
rebuilding another shadow CollectionViews implementation. It strictly
compiles the actual `test/jdk/jdk/m3/collections/CollectionViewsRangeCompatibilityTest.java`
using `javac --release 21 -Xlint:all,-module -Werror` with
`--module-path ... --add-modules jdk.m3.collections`.

The test class then runs on the *real compiled M3 module* in ordinary,
`-Xint` and C1-limited JVM modes, requiring
`M3_STATIC_RANGE_COMPAT_PASS checks=46` each time.
The fixture covers `ArrayList`, `LinkedList`, an external
`AbstractList` subclass implementing unrelated defaults, its old
dispatch, real borrowed `DefaultProgressMonitor` lifecycle,
cancellation before iterator acquisition and interruption retention.

**This is a new gate, not an execution receipt.** A source commit, a
queued workflow, or a previously successful general module compile is not
proof that this exact test ran against the real module. Preserve hosted
job IDs/logs when it executes.

An actual installed M3JDK21 image with jtreg, complete JDK/HotSpot/JNI
and platform tests, the canonical OpenRewrite SDK output provenance,
and the source-compatibility policy decision for wildcard static imports
remain independent release gates. Original JDK `List`/`AbstractList`
declarations and original collection runtime classes are untouched here.

# CollectionViews range in the existing multi-OS source-built native JDK matrix

**Enrollment status: SOURCE REGISTERED; Windows/macOS jtreg NOT EXECUTED.**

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

## Source succession and fail-fast correction

First enrollment commit `a23bfff074069e240d04f7c61ce021d57e8de22e`
added the two test cases and the test matrix while retaining the original
native test runner. A subsequent attempt to add a fail-closed JTR post-test
step accidentally treated Bash's literal `$'\n'` as a JavaScript text-
replacement token, yielding the invalid test.yml Git blob
`57cf238f0dd834f96c67029de5cbdc35456eac72`.

GitHub push runs on that intermediate head rejected `test.yml` and
`main.yml` with zero jobs, not failed native tests. The correction commit
`f49a803681c6d665438582c2b4b794ea9aa6e888` rebuilt test.yml
from the byte-exact original upstream owner (`378436583fedf48ad2e4d46f137b53b02f00f1ea`),
then inserted only the two named suites and the fail-closed post-test
check using a literal-safe replacement. The corrected workflow source
blob is `293298289385f60e12b39017ab3299b5a72816c6`.

An inverse source reconstruction of those three additions exactly
recreates the untouched original test.yml; this also confirms all
existing test matrix entries, logging, artifact packaging and job
semantics are preserved. A new `OpenJDK GHA Sanity Checks` run
[#46865793536](https://github.com/hsoliwal/M3jdk21/actions/runs/46865793536)
was accepted after the correction but was still pending at this review.
An independent local replay of the added JTR footer, module, stdout
and SHA-256 checks accepted all four original Linux JTRs (258,140
assertions). These facts do not qualify Windows or macOS tests.

