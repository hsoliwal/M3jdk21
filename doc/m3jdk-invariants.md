# M3JDK invariants

The rules every change to M3JDK keeps, with the gate or test that checks each. A pull request that has to break
one changes this file in the same pull request and says why. Per-structure invariants of the collection lanes are
in [collection-invariants.md](collection-invariants.md).

## Repository and build

| Invariant | Checked by |
|---|---|
| M3JDK builds, tests and runs from what this repository contains (no sibling checkout or downloaded tree at build time) | the PR workflows (`modules`, `sdk-and-donors`) |
| The source tree keeps the OpenJDK layout: new code goes into the module it belongs to, not into a separate product folder | review; `package_gate.py` |
| Java 21 is the API level: code and forks compile against the Java 21 platform API | the module builds with `--release`-level checks in the PR workflows |
| `jdk.m3.collections` is the one module of the collection supersets; its `share/classes` compile without `providers/classes` (provider-dependent classes and tests live under `providers`) | the share-only bridge build (`m3/collections/pom.xml`) and the workflows that compile `share/classes` alone |

## Public surface and names

| Invariant | Checked by |
|---|---|
| No new public class or member without admission; every pull request lists its new public members | `python3 m3/compatibility/check_public_names.py --base <sha> --head <sha>` on the reviewed commit pair |
| No new packages beyond the fixed `jdk.m3.*` set; the layout baseline only shrinks | `python3 -B -I m3/tooling/jdk-naming/package_gate.py check --tree HEAD` on the candidate tree |
| Changed names are plain: no repeated adjacent word, at most 6 semantic words, no new prefixed type names; changed Java lines at most 100 columns | `jdk.m3.compiler.standard.ChangedNameGate --base --head --report` |
| Existing interfaces gain default methods only, never abstract ones | review; `interface_additions.py` (0 abstract added), a tool kept outside this repository |
| Library forks keep their upstream packages; M3 facades live in `jdk.m3.*` | review; `package_gate.py` |

## Implementations

| Invariant | Checked by |
|---|---|
| One fast implementation per behaviour, owned by the JDK (`java.base` or the owning `jdk.m3` module); libraries call it instead of keeping a copy | review; convergence census |
| Strategies are externalized as a sorted collection takes a Comparator: equality by `HashingStrategy`, growth by `ArraySizingStrategy`; a container given a strategy uses it at every point and refuses serialization rather than lose it | strategy superset and adoption tests |
| Collection data lives in array lanes (structure of arrays, offset arrays, bit masks); objects are thin facades | [collection-invariants.md](collection-invariants.md) |
| New or rewritten kernels are atoms of at most 15 lines grouped under named patterns (`//FLLDCIM` anchors) | review; `method_lengths.py` in the leaf's recipe crate, kept outside this repository |
| A behaviour-preserving rewrite is proven against the previous code (reference copy or twin built by the same operations) and by mutants it kills | the leaf's differential test and mutant record in its commit message |

## Third-party code

| Invariant | Checked by |
|---|---|
| Absorbed sources keep their copyright and license; each modification is recorded in the source header and in `share/legal/<library>.md` | review of the legal file in the same pull request |
| New Synexia files carry the Synexia header (Apache-2.0 OR EPL-2.0) | review |

## Change process

| Invariant | Checked by |
|---|---|
| Every change lands through a branch and a pull request merged with a merge commit; history is never rewritten on shared branches | repository settings; review |
| Commit messages state what was checked and what was not run | review |

## Release checks and coverage

Pin the candidate commit and tree before checking names, documentation or tests.
The package-layout gate compares the complete candidate tree with its reviewed
baseline; the public-name guard compares the stated base and head. Passing one
does not imply the other passes. Existing prefixed public types and duplicate
source owners need an explicit compatibility and ownership decision. Do not
reset the baseline to conceal those findings or rename an accepted API as a
release cleanup. `Object.toAdapter(Class)` remains part of the supported fork
surface; the misspelled alias `Object.toAdpater(Class)` was removed by the
owner's decision of 2026-12-18.

Keep these proof scopes separate:

| Check | What it establishes | What it still needs |
| --- | --- | --- |
| Naming gates | The checked names and paths satisfy their rules for the specified tree or diff | API compatibility, compilation and runtime behavior |
| `python3 -B -m unittest discover -s m3/release -p 'test_*.py' -v` | Release-tooling acceptance and refusal behavior on its fixtures | Actual product builds, instrumented coverage and current release evidence |
| Focused jtreg regression | The selected behavior on the recorded JDK image | The remaining suites and every selected release platform |
| Changed-atom coverage | Instrumented line and branch results for the declared source denominator | Missing atoms, native paths and platform gaps remain explicit |

Use the [testing guide](testing.md) with a complete, source-built candidate JDK.
For the default/static reflection contract and native graphics, select the
existing target tests:

```sh
make test TEST="test/jdk/java/lang/reflect/DefaultStaticTest/DefaultStaticInvokeTest.java"
make test TEST="test/jdk/jdk/m3/graphics/NativeGraphics.java"
```

The reflection test excludes methods declared by `Object`, while its fixtures
retain direct overrides, inherited overrides and same-name overloads. Its
method counts, default/static modifiers, invocation results and invalid lookup
checks remain required. Running it on stock Java 21 checks the portable test
logic; only a matched M3JDK image exercises the inherited adapter extensions.
Native graphics additionally requires the matching graphics module and native
libraries; a Java compile or `BuildSkia` unit test is not a JNI execution result.

Read the [unreleased notes](../m3/release/RELEASE_NOTES.md) and
[release contract](../m3/release/release-contract.json) at the same candidate.
Provisional release identifiers are not publication approval. A focused passing
test does not clear a failing naming gate, tier1 failure, missing mandatory
receipt, platform gap or rights review. Keep source-bound qualification and
recipe evidence in canonical Synexia custody, following [AGENTS](../AGENTS.md);
the product receives its sources, native tests and documentation. Preserve
append-only history and require all applicable release gates before a tag.
