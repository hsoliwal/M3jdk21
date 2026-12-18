<!-- SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors -->
<!-- SPDX-License-Identifier: Apache-2.0 -->
# M3JDK 21: release notes (unreleased draft)

> **Unreleased draft. Nothing has been released.** No binaries are published,
> no tag exists and there is no GitHub release. The owner has not chosen the
> release name, the vendor and version strings or a date (see "Open before
> release").
>
> - Updated on 2026-12-18 for `master` at `b3bde0403bc` (merge of #3676,
>   2026-12-18) and the changes of the pull request that carries this update.
>   The entries that this update changed were checked against that code: the
>   `String` renames under "New and changed API", item 17 of "Java 21
>   incompatibilities", the SLF4J and graphics entries under "Other changes you
>   may notice" and the Lucene, SPIRV-Cross and `jdk.m3.llm` entries under
>   "Licensing facts".
> - The rest was checked against `master` at `7a03e465f752` (merge of #3525,
>   2026-12-04).
>   #3557 was merged after that check (`eba3214343ca`, 09:32 UTC); it adds
>   only documentation and archive files (see the 2026-12-01 to 2026-12-04
>   section).
>   The changes merged after #3507 (2026-12-01), up to #3557, are listed in
>   "Changes merged 2026-12-01 to 2026-12-04". Sections that those changes
>   affect carry a note; the dated observations elsewhere are kept as written.
> - The previous check was against `master` at `f6888b737378` (merge of #3506,
>   2026-11-30).
>   Since `42427b5cd4d6` (merge of #3494): #3503 adds the SPIRV-Cross sources
>   for the Windows build, #3504 lets the Windows test jobs check out the
>   repository, #3505 backports JDK-8310618 to a serviceability test and #3506
>   fixes the M3 native graphics test on Windows. #3501 and #3502 change
>   documentation only.
> - Measured numbers are copied from the commit, pull request or public CI run
>   named next to them. They are not benchmarks of a release.

## Read this first

- **This tree is not a drop-in Java 21.** Several Java 21 programs no longer
  compile, or behave differently. See "Java 21 incompatibilities" below.
- **Only linux-x64 is intended for the first preview.** With the SPIRV-Cross
  sources that #3503 added, windows-x64 now builds in CI. Its first tier1 run
  has failures, two of them Windows-only G1 tests that are not ProblemListed
  (see "Test status").
- **Some VM defaults differ from OpenJDK 21:** G1 is selected on every machine,
  SapMachine Vitals sampling is on, and `Arrays.sort` uses SIMD intrinsics on
  Linux x86_64. See "VM flags and defaults".
- **Building from source** with default options needs GN 2175, Ninja and
  `python3`, and on Linux also the EGL and GLES development libraries; or
  `--with-skia=none`. See "Building from source".
- **tier1 fails** on the nearest complete CI run. See "Test status". No tier1
  run has been made on the current `master`.
- **Several of the 2026-12-04 merges were made while their descriptions said
  HOLD, draft or "do not merge"** (see "Open before release" and "Changes
  merged 2026-12-01 to 2026-12-04").

## Open before release

These owner decisions are open. Each one changes these notes.

- **Name, vendor, version strings and date.** A default build identifies
  itself as `OpenJDK` with no vendor, and the release workflow sets only
  `--with-version-opt`. See "Versions".
- **The new `java.*` and `javax.*` API.** Keeping it means documenting the
  incompatibilities below and updating the four tier1 tests that fail because
  of it. Removing it changes most of "New and changed API". A fifth test,
  `DotFileTest`, fails because `java.desktop` now `requires transitive
  java.management` (`cf0004bd251`). Since then `DefaultStaticInvokeTest`
  (#3534), `CompletionSuggestionTest` and `DotFileTest` have been updated, and
  `MethodRefStuck` gives the JDK 21 result without a change. No tier1 run on
  `master` is recorded here yet.
- **tier1 scope.** Whether the 13 M3 String tests (12 of them run with the
  experimental `-XX:+UseM3StringStorage`), `M3CompositeBuilderTest`,
  `M3NumberParseAtomsPerf` and `M3RuntimeCompatibilityHold` stay in tier1.
- **Defaults that were merged while their pull requests said "Do not merge":**
  `EnableVitals=true` (#2929) and libsimdsort (#2928). Both descriptions say
  the build and tests were pending. G1 on every machine is a related default
  change.
- **Changes merged on 2026-12-04 while their descriptions said HOLD, draft
  or "do not merge":** #3515, #3529, #3533, #3537, #3539, #3540, #3541,
  #3544, #3550, #3551, #3555 and #3556. Each description lists gates that
  had not run or had not passed when it was written. #3556, which carries the
  String builder and atom changes, states that the combined tree had not been
  compiled or run under jtreg.
- **Windows x64.** The platform is not claimed. The build failed because the
  SPIRV-Cross sources that the bundled Skia build expects were missing. #3503
  added 23 SPIRV-Cross source files and their licence texts; its own
  description marks it HOLD and lists the native Windows rebuild as not run.
  CI has since built windows-x64 release and debug with them, and the first
  windows-x64 tier1 run is triaged under "Test status". Two G1 tests fail
  there on Windows only; #3505 leaves them to the owner, and they are not
  ProblemListed.
- **Upstream baseline in the release contract.** The contract names
  `openjdk/jdk21` at `890adb6410da`. The tree follows `openjdk/jdk21u-dev`
  (#3257).
- **Release commit.** The contract requires a single fork commit for the
  release. The existing release branch is such a commit, dated 2026-10-31, and
  does not match `master`.
- **Module names.** `m3.parallel` and `m3.parallel.bulk.provider` do not use the
  `jdk.` prefix.
- **Naming gate.** The `M3JDK naming standard` job reports 406 package-layout
  violations on `master` (run 46334805597). Since #3555, the check on a pull
  request fails only on violations that the pull request introduces; manual
  and release runs still check the whole tree and fail until the 406 are
  resolved. The baseline file is unchanged.
- **Release admission blockers:** the `M3Arrays` receipt chain (#3485), one
  path finding in the standalone check, and 796 retained recipe sources that
  block the Maven control reactor (#3486).
- **Licensing and notice packaging.** See "Licensing facts". No decision is
  recorded in these notes.

## What M3JDK 21 is

- An OpenJDK 21 source tree. It follows the official update line up to tag
  `jdk-21.0.14+6`, upstream commit `125d88950606` (2026-12-15). That includes
  the security update released as JDK 21.0.13.1.
- On top of that, the fork adds:
  - new public API in `java.*` and `javax.*`;
  - 12 new modules;
  - new VM flags and changed VM defaults;
  - features backported from JDK 22 to JDK 27 (for example JEP 458, JEP 485 and
    JEP 523);
  - features taken from other OpenJDK distributions (SapMachine and Dragonwell).
- The release contract (`m3/release/release-contract.json`) records one
  implemented claim, `immutable_text_foundation`. The README places that
  foundation in `src/java.base/share/classes/jdk/m3/text`. See "Non-claims"
  for what the contract does not claim.

## Java 21 incompatibilities

**Checked with the `javac` of a stock JDK 21 and of this JDK:**

1. `Path.resolve` has two more overloads, the JDK 22 methods
   `resolve(Path, Path...)` and `resolve(String, String...)`. A reference to
   `resolve` can therefore be ambiguous when the called method is overloaded for
   interfaces with different argument counts. With `m(Function<Path, Path>)` and
   `m(BiFunction<Path, Path, Path>)`, the call `m(path::resolve)` compiles on
   JDK 21 and fails here with `reference to m is ambiguous`. A cast solves it:
   `m((Function<Path, Path>) path::resolve)`. Ordinary uses, such as
   `stream.map(path::resolve)` and `stream.reduce(path, Path::resolve)`, compile
   as before.
2. The same is true of `com.sun.source.util.DocTreeFactory.newInheritDocTree`. It
   has the JDK 22 overload `newInheritDocTree(ReferenceTree)`.
3. Earlier builds of this JDK rejected more references that JDK 21 accepts. They
   compile again: `submit(task::run)`, `submit(thread::run)`,
   `submit(callable::call)`, and `String::equals`, `strip`, `repeat`,
   `translateEscapes`, `split` and `replace` passed to an overloaded method. The
   added methods now have names of their own, such as
   `Runnable.runScoped` and `String.isEqual`. The javac test
   `tools/javac/lambda/methodReference/MethodRefStuck.java` gives the JDK 21
   result.

**Found by tests of JDK 21:**

4. Reflection: `Class.getMethods()` returns one more public method on every
   class, `toAdapter`. The JDK 21 form of `DefaultStaticInvokeTest` expects 1
   method and finds 2.
5. jshell code completion lists the new members, such as `toAdapter(`,
   `progressMonitor()`, `runScoped(` and the `contains*` family
   (`CompletionSuggestionTest`).
6. Module graph: `java.desktop` has 7 dependencies instead of 5 (`DotFileTest`),
   because it now `requires transitive java.management` (`cf0004bd251`).
7. Tools that load every `java.base` type need much more heap.
   `JavadocHelperTest` runs out of memory at `-Xmx1024m`. #3494 measured
   2,188 MB retained for `java.util.function.checked` and 2,037 MB for
   `java.util.function.ext`; the largest stock package, `javax.swing`, needs
   564 MB.

**Name clashes with added types and methods**, compiled with both JDKs:

8. Fixed in `javac`, and tested: a simple name that two on-demand imports
   provide is a compile error. New public types share simple names with existing
   ones:
   - `java.util.concurrent.ProgressMonitor` and `javax.swing.ProgressMonitor`;
   - `java.io.IOUtils` and `org.apache.commons.io.IOUtils`;
   - `java.util.Strings` and `com.google.common.base.Strings`;
   - `java.util.stream.Streams` and `com.google.common.collect.Streams`;
   - `java.lang.reflect.Reflection` and `com.google.common.reflect.Reflection`.

   `javac` now ignores a type that this JDK adds to a package of Java 21 if
   another on-demand import provides the name. After
   `import java.util.concurrent.*; import javax.swing.*;`, `ProgressMonitor`
   means `javax.swing.ProgressMonitor`, as on JDK 21. An added type is still
   found if no other import provides its name, or by a single-type import.

   The same is true of the static methods and fields that this JDK adds to
   `String`, `Collections` and `NamedParameterSpec`. After
   `import static java.lang.String.*; import static lib.Util.*;`, the call
   `stripToNull(text)` means the method of `lib.Util` if that accepts the
   argument, also if the method of `String` has a more specific parameter type.

9. `<T> T toAdapter(Class<T>)` is a public method of `Object`, so every type
   has it. A default method of an interface with the
   parameter `Class` that returns `Object` or a type variable, such as
   `default <T> T toAdapter(Class<T> type)`, therefore fails to compile here. If
   a JDK 21 compiled it, the interface loads, but a call runs the method of
   `Object`, which can return `null`, unless the class of the object or one of
   its superclasses declares the method too. A public instance method of a class
   with this signature overrides the method of `Object`.
10. The method in item 9, the new default methods on `Collection`, `List`, `Map`,
    `Iterable`, `Iterator`, `PrimitiveIterator`, `Spliterator`, `Stream`,
    `Executor`, `ExecutorService`, `ScheduledExecutorService`, `Runnable`,
    `Callable`, `Function`, `Supplier` and `Consumer`, and the new methods on
    `InputStream`, `OutputStream`, `Reader`, `Writer`, `AbstractTableModel`,
    `SynthLookAndFeel`, `KeyStore` and `KeyStoreSpi` can have the name of a method
    in Java 21 code. `javac` then compiles that code as JDK 21 does:
    - A method with the same name and parameters that does not override the added
      method is not an error. It can be static or private, return another type,
      or come from another interface. With `@Override` it must be a valid
      override.
    - A call or a method reference means the method that it means on JDK 21, if
      there is one. In a `Runnable` inside a class that has its own method
      `progressMonitor()`, the call `progressMonitor()` means the method of that
      class; `this.progressMonitor()` means the added one.
    - An interface whose only abstract method is `<T> T toAdapter(Class<T>)` is a
      functional interface.

    Other compilers do not have the rules of items 8 and 10. Class files that
    were compiled for JDK 21 do not need them.

    An MBean interface that extends one of these types, such as `Runnable`, does
    not get the added methods as operations.

**Behaviour:**

11. The source launcher accepted main methods that JDK 21 rejects. #3543
    (2026-12-04) restores the Java 21 rules (see "Launcher").
12. GC selection on small machines differs (see "VM flags and defaults").
13. Class files compiled against this JDK can link to fork-only API. They then
    fail with `NoSuchMethodError` or `NoClassDefFoundError` on a stock JDK 21.
    Compile against a stock JDK 21 when the output must run there.
14. The pages that `javadoc` writes for your classes list the added methods that
    they inherit, such as `toAdapter`, the `...Monitored` methods
    and `copyRangeToArray`.
15. `javadoc` copies the subdirectories of `doc-files` by default (JDK-8347112).
    JDK 21 does that only with `-docfilessubdirs`, so a build can now publish
    more files. `-excludedocfilessubdir '*'` gives the JDK 21 result.
16. Copying a map whose class is exactly `HashMap`, or an unmodifiable view of
    one, reuses the stored key hashes and does not call `hashCode()` on the keys
    (JDK-8368292, taken from mainline OpenJDK, `3311c6a63e4`; `jdk21u` does not
    have it). This applies to `putAll`, the `HashMap` and `LinkedHashMap` copy
    constructors, `HashMap.clone()` and `HashSet.clone()`, but not to copies of a
    `LinkedHashMap` or `LinkedHashSet`. A key whose hash code changed after
    insertion keeps its old hash in the copy; JDK 21 rehashes it.
17. Earlier builds could stop parsing numbers after a `StackOverflowError` in
    the first parse of a VM. Every later `new BigInteger(String)` and
    `new BigDecimal(String)` then threw `NoClassDefFoundError`, also when the
    first parse that failed was `Double.parseDouble`. A failed parse of a long
    `BigInteger` or `BigDecimal` literal could do the same to
    `Double.parseDouble` and `Float.parseFloat`. JDK 21 keeps parsing. Since
    2026-12-18 no class initializer creates the fast parsers: each one is
    created on its first use and kept. If a parser class failed to initialize,
    the parser of JDK 21 gives the result
    (`test/jdk/java/math/BigInteger/ParseAfterStackOverflow.java`).

## New and changed API

None of the following exists in OpenJDK 21. Code that uses it will not run on a
stock JDK 21.

- **`java.lang.Object`:** a new public, overridable method,
  `<T> T toAdapter(Class<T>)`.
  - `toAdapter` returns `this` when the object is an instance of the requested
    type. For the public, exported type `java.security.SHA256Adapter` it
    returns an adapter for a `String`, `byte[]` or `ByteBuffer`, and `null` for
    other objects. It also serves the package-private `java.lang.M3Object`. For
    any other type it returns `null`. A `null` argument throws
    `NullPointerException`.
  - Every class therefore shows one more public method through reflection.
  - `Object.toAdpater`, a misspelled alias of `toAdapter`, is removed. Code
    compiled against an earlier build of this JDK that calls it gets
    `NoSuchMethodError`; use `toAdapter`.
- **Progress monitoring.** New types in `java.util.concurrent`:
  `ProgressMonitor`, `ProgressMonitors`, `ProgressJob`, `MonitoredRunnable` and
  `MonitoredCallable`. New methods:
  - `Runnable.progressMonitor()` and `Runnable.runScoped(ProgressMonitor)`;
  - `Callable.callScoped(ProgressMonitor)`,
    `Function.applyScoped(T, ProgressMonitor)`,
    `Supplier.getScoped(ProgressMonitor)` and
    `Consumer.acceptScoped(T, ProgressMonitor)`;
  - `Executor.executeMonitored(Runnable, ProgressMonitor)` and
    `Executor.executeWithProgress(Runnable)`;
  - `ExecutorService.submitMonitored`, `invokeAllMonitored` and
    `invokeAnyMonitored`; `ScheduledExecutorService.scheduleMonitored`,
    `scheduleAtFixedRateMonitored` and `scheduleWithFixedDelayMonitored`;
  - `*Monitored` default methods on `Iterable`, `Iterator`, `PrimitiveIterator`,
    `Spliterator`, `Collection`, `List` and `Map`;
  - `readMonitored`, `readNBytesMonitored`, `writeMonitored` and
    `transferToMonitored` on `InputStream`, `OutputStream`, `Reader` and
    `Writer`;
  - `Runtime.progressMonitor()` and `Runtime.subProgressMonitor(...)`.
- **`java.lang.String`:** about 260 new public methods (27 of them static) and
  six nested public enums (`EscapeSyntax`, `HtmlEscapeType`, `HtmlEscapeLevel`,
  `XmlVersion`, `XmlEscapeType` and `XmlEscapeLevel`). The method families are:
  - search: `containsAny`, `indexOfIgnoreCase`, `ordinalIndexOf`, ...;
  - comparison: static `compare` and `isEqual(String, String, boolean)`,
    `equalsAnyIgnoreCase`, ...;
  - blank and empty helpers: `isNotBlank`, static `isNullOrEmpty`,
    `defaultIfBlank`, ...;
  - substrings: `substringBefore`, `substringBetween`, `left`, `right`, `take`,
    `drop`, ...;
  - padding: `leftPad`, `center`, `padStart`, ...;
  - splitting: `splitByWhitespace`, `splitPreserveAllTokens`,
    `splitByCharacterType`, `partition`, ...;
  - replacement: `replaceAtMost(String, String, int)`, `replaceIgnoreCase`,
    `replaceEach`, ...;
  - case: `capitalize`, `swapCase`, `toCamelCase`, `caseFold`, ...;
  - escaping and encoding for Java, ECMAScript, JSON, CSV, XML, HTML, CSS,
    properties files, percent-encoding and URIs.
  - Renamed on 2026-12-17: `split()` is now `splitByWhitespace()` and
    `replace(String, String, int)` is now `replaceAtMost(String, String, int)`.
    They are not overloads of `split` and `replace`, because a `split` without
    arguments or a `replace` with three arguments can make a method reference
    such as `string::split` or `string::replace` ambiguous that Java 21 accepts
    (see item 3 of "Java 21 incompatibilities").
- **`java.util`:**
  - new public classes `ChangeJournal`, `CollectionViews`, `Sorts` and
    `Strings`, and the enum `SortAlgorithm`;
  - new static methods on `Collections`: `filteredCollection`, `filteredList`,
    `filteredSet`, `filteredSortedSet`, `filteredNavigableSet`,
    `filteredDeque`, `filteredMap`, `filteredSortedMap`,
    `filteredNavigableMap`, `sortedList`, `filteredSnapshot`, `sortedSnapshot`
    and `filteredSortedSnapshot`;
  - `ArrayList.copyRangeToArray` and a default `List.copyRangeToArray`.
- **`java.util.stream`:**
  - the Stream Gatherers API of JEP 485: `Gatherer`, `Gatherers` and a default
    `Stream.gather(...)`. The Javadoc says `@since 24`.
  - `java.util.stream.Streams` is now a public class, with static helpers such
    as `zip`, `zipStrict`, `pairwise`, `mapIndexed`, `intersperse`,
    `mapNotNull`, `mapWhile`, `distinctBy`, `mergeSorted` and `groupAdjacent`.
- **`java.util.function.checked` (965 interfaces) and `java.util.function.ext`
  (920 interfaces):** new packages exported by `java.base` (#3187). They hold
  checked-exception, primitive and higher-arity functional interfaces. #3187
  left the existing `java.util.function` interfaces unchanged; `Function`,
  `Supplier` and `Consumer` gained the progress methods above in a separate
  change.
- **`java.nio.file.Path`:** the default methods `resolve(Path, Path...)` and
  `resolve(String, String...)`, backported from JDK 22 (JDK-8262742, #3525).
  The Javadoc says `@since 22`.
- **Other new public types:** `java.util.regex.TokenPattern` and
  `TokenMatcher`, `java.io.IOUtils`, `java.lang.reflect.Reflection` and
  `java.security.SHA256Adapter`.
- **`java.security.KeyStore.getCreationInstant(String)`** and
  `KeyStoreSpi.engineGetCreationInstant(String)`. The Javadoc says `@since 27`.
- **`java.security.spec.NamedParameterSpec`:** the constants `ML_DSA_44`,
  `ML_DSA_65`, `ML_DSA_87`, `ML_KEM_512`, `ML_KEM_768` and `ML_KEM_1024`. The
  Javadoc says `@since 24`.
- **Swing (`java.desktop`):**
  - new components `JRangeSlider`, `JToggleSwitch` and `JProgressCircle`
    (#3303), and `JBadgedLabel`;
  - `SynthLookAndFeel.loadCss(Reader)`;
  - `AbstractTableModel.fireTableRowsReplaced(int, int, int)` and
    `fireTableRowsChanged(List, List)`.
- **`jdk.compiler`:** the new public interface `com.sun.source.util.M3AST`, and
  a javac plugin, `com.sun.tools.javac.m3.M3ASTPC`, registered as a
  `com.sun.source.util.Plugin` provider. From JDK 22:
  `InheritDocTree.getSupertype()` and
  `DocTreeFactory.newInheritDocTree(ReferenceTree)`.

## Launcher

- `java Prog.java` compiles the file alone first, as JDK 21 does: classes of the
  JDK and of the class path come before neighbouring files.
- If the file does not compile alone, the launcher uses the multi-file mode of
  JEP 458 (JDK 22). It compiles the neighbouring files that the program refers
  to, and they come before the class path.
- A class or resource that a running program asks for by name is also looked up
  in neighbouring files.
- A file in a package below a `module-info.java` runs in that module, as in
  JDK 22; JDK 21 ignores the module. If the module does not compile, the file
  runs alone.
- **Known defect** (#3494), fixed on `master` by #3543 on 2026-12-04:
  - The launcher does not apply Java 21's main-method rules. It runs
    `public void main(String...)` without `--enable-preview`, and runs
    `public static int main(String...)`. A stock JDK 21 rejects both.
  - `java --enable-preview --source 21 Hi.java` fails for an unnamed class with
    `can't find class:`.
  - When these notes were first written, the fix was prepared but not in this
    tree, and four launcher tests failed until it landed.
- **Since #3543:** without `--enable-preview`, `main` must again be
  `public static`, and a `main` that does not return `void` is rejected.
  Unnamed classes launch with `--enable-preview`, a selected class can
  inherit `main`, and when the first class has no launchable `main` the
  launcher tries the class named by the file, including its package. #3543
  reports the launcher tests passing on an installed Linux x64 image built by
  the author; no tier1 run on `master` has confirmed it yet.

## VM flags and defaults

- **G1 is selected on every machine.** Stock JDK 21 selects the Serial
  collector on machines it does not count as server-class (fewer than 2 CPUs or
  less than 1792 MB of memory). This follows JEP 523 of JDK 27
  (`m3/backports/recipes/jep-523-g1-default/`). Use `-XX:+UseSerialGC` to get
  the old choice back.
- **Vitals, from SapMachine, are on by default** (#2929).
  - The VM samples memory, CPU and VM statistics every 10 seconds
    (`VitalsSampleInterval`), and `jcmd <pid> VM.vitals` prints them.
  - `-XX:-EnableVitals` turns sampling off.
  - Related flags: `VitalsSampleInterval`, `VitalsShortTermTableHours`,
    `VitalsLongTermSampleIntervalMinutes`, `VitalsLongTermTableDays`,
    `StoreVitalsExtremas`, `DumpVitalsAtExit`, `PrintVitalsAtExit`,
    `VitalsFile`, and the diagnostic `VitalsLockFreeSampling`.
  - On Linux there is also `HiMemReport`, off by default, with
    `HiMemReportMax`, `HiMemReportDir` and `HiMemReportExec`.
- **`-XX:+UseM3StringStorage`** is an experimental flag, off by default; it
  needs `-XX:+UnlockExperimentalVMOptions`. It is outside the claimed release
  scope. When it is set, the VM:
  - runs in interpreter-only mode, as with `-Xint`;
  - turns off CDS sharing and C2's string-concatenation optimisation;
  - refuses to start with JFR, JVMCI, `UseStringDeduplication` or a CDS archive
    operation.
- **`Arrays.sort` on Linux x86_64 with AVX2 or AVX-512** uses SIMD sort and
  partition intrinsics from a new native library, `libsimdsort`.
  - This is the change JDK-8309130, JDK-8319577 and JDK-8317976, taken from
    Dragonwell 21 (#2928).
  - The library is built only for Linux x86_64 with C2 and gcc. The AVX-512
    variant is not used on AMD Zen 4.
  - No timing improvement is claimed: #2928 lists the JMH benchmark as pending.
- **`Double.parseDouble` and `Float.parseFloat`** first try an adapted
  FastDoubleParser 1.0.90.
  - Input it rejects, and `null`, take the original code path, so results and
    exceptions stay the same.
  - Commit `d51b01e296e` reports two measurements on a stock JDK 21.0.9 with the
    class patched in: byte-identical results for 600,000 differential inputs,
    and a mixed-corpus benchmark that went from 307–363 to 206–224 ns per parse
    (about 1.5×).

## Modules

- **New modules** in the default image:
  - `jdk.m3.annotations`, `jdk.m3.collections`, `jdk.m3.function`,
    `jdk.m3.graphics`, `jdk.m3.io`, `jdk.m3.llm`, `jdk.m3.logging`,
    `jdk.m3.paradigm` and `jdk.m3.search`;
  - `m3.parallel` and `m3.parallel.bulk.provider`, which do not use the `jdk.`
    prefix.
- **`jdk.m3.tornado`** is built only by the optional `tornado-parallel-image`
  make target.
- **Platform class loader.** `jdk.m3.annotations`, `jdk.m3.collections`,
  `jdk.m3.graphics`, `jdk.m3.io`, `jdk.m3.logging` and `jdk.m3.paradigm` are
  loaded by the platform class loader.
- **`java.desktop`:**
  - now `requires transitive java.management`. Every module that reads
    `java.desktop` also reads `java.management`, and a `jlink` image that
    contains `java.desktop` also contains `java.management`;
  - also exports `jdk.m3.swing.viewport` (and `.engine`, `.engine.residency`
    and `.engine.swap`), `jdk.m3.swing.web` (and `.adapter` and `.model`) and
    `jdk.m3.swing.widgets`.
- **`jdk.m3.collections`** `requires transitive java.xml`.
- **`jdk.jdeps`** adds a tool provider, `com.sun.tools.jdeps.M3BuildClassDeps`.

## Other changes you may notice

- **HttpClient** measures deadlines with a time source based on
  `System.nanoTime()` instead of `Instant.now()`. This is OpenJDK change
  JDK-8309939, which `jdk21u-dev` does not contain.
- **jcmd** gains a bash completion file
  (`src/jdk.jcmd/share/conf/bash-completion/jcmd`).
- **JFR and javadoc** carry further changes compared with `jdk21u-dev` (in
  `jdk.jfr` and HotSpot's JFR code: 55 files changed, 3 added, 1 removed; in
  `jdk.javadoc`: 18 files changed). One example:
  `-XX:FlightRecorderOptions=help` prints the option help and exits. The
  changes are not itemised here.
- **SLF4J in `jdk.m3.search`** (2026-12-17): the copy of SLF4J inside the
  module reads its provider from the system property
  `jdk.internal.search.slf4j.provider` instead of `slf4j.provider`. That name
  now selects only the provider of an application's own SLF4J (see
  `slf4j.md`).
- **The `jdk.m3.graphics` native library** (2026-12-18) is loaded from the
  JDK, `bin` on Windows and `lib` elsewhere, or from the directory that
  `-Dm3.graphics.library.path` names. `java.library.path` is searched only
  with `-Dm3.graphics.loadFromLibraryPath=true`. If the JDK does not contain
  the library, as in a build without Skia, loading throws
  `UnsatisfiedLinkError` ("jdk.m3.graphics native library is not installed").
  The older `skija.` property names still work.

## Changes merged 2026-12-01 to 2026-12-04

These pull requests reached `master` after #3507, up to `7a03e465f752`, and
#3557 after it (`eba3214343ca`). #3535
landed as the direct commit `8acf54201216` (2026-12-02). #3511 reached
`master` through #3556, #3520 through #3514 and #3546 through #3525. Numbers
are copied from the pull request named next to them: they come from the
authors' local runs or from runs on pull-request branches, not from runs on
`master`, and none of them is a release benchmark.

### New API

None of this exists in OpenJDK 21.

- `java.nio.file.Path.resolve(Path, Path...)` and `resolve(String, String...)`,
  backported from JDK 22 (#3525).
- `jdk.m3.os.OSOptionalWorkBudget` (`jdk.m3.io`) turns an `OSMemoryPressure`
  snapshot into limits for optional overscan rows, background workers and
  scratch space; without an OS sample the requested values are unchanged
  (#3539). The same pull request adds `M3ViewportSnapshot.compactOverscan(int)`
  to the `m3/viewport-core` Maven module.
- `jdk.m3.io` now measures page size and mapping-offset granularity natively on
  Windows and macOS, and `OSCapabilities.Snapshot` gains
  `mappingOffsetGranularityBytes()` (#3519).
- `jdk.m3.collections`: `ObjectStream.batchFold(width, TailPolicy, Supplier,
  BiConsumer, Function)`, a folded batch stream with one scratch array per
  open (#3550).
- `jdk.m3.collections`: `LongBitmapFilterPlan.fromStates(source, state,
  stateOffset, required, forbidden)` reads a subrange of a larger state array
  without copying it; the exact-length overload is unchanged (#3551).

### Fixes

- **Source launcher:** Java 21's main-method rules apply again, and unnamed
  preview classes launch (#3543). See "Launcher".
- **`Collections.rotate`** on a non-random-access list of 100 or more elements
  gives the correct order for `Integer.MIN_VALUE`, using a rotation ported from
  Apache Harmony. For a `LinkedList` of 0 to 100, 34 now comes first; the
  parent commit put 67 first. #3545 reports that unmodified Temurin and
  OpenJ9 runtimes show the same overflow, so this result now differs from
  stock JDK 21.
- **`ProgressMonitors.wrap(Callable, ProgressMonitor)`** on a `ProgressJob`
  makes one cancellation check before the body and one after, instead of two
  of each. The pull request calls this an intentional behaviour correction
  (#3553).
- **`m3.parallel` `Session`:** a failed execution attempt invalidates the
  previous result; reading it throws `IllegalStateException` (#3540).

### Performance

- **Segmented `StringBuilder` and `StringBuffer`:** `getChars`,
  `offsetByCodePoints`, code-point counting and substring reads no longer
  flatten the builder (#3511, and #3512, #3517 and #3527 through #3556). #3511
  measured 0 bytes allocated for first reads of 262,144 units in 64 pieces,
  against 262,288 or 524,560 bytes before. It also reports repeated calls on
  its fixture taking 567 µs, against 110 µs on the flattening predecessor.
- **Native M3 string atoms:** bulk byte and UTF-16 reads are restored, and
  heap-to-atom equality uses OpenJDK's vectorized mismatch (#3528 and #3542,
  through #3556).
- **`BitSet.valueOf(ByteBuffer)`** reads at absolute positions, with a
  single-word path for tiny inputs, and `toByteArray()` uses the JDK's
  little-endian array writer (#3513).
- **`java.xml`:** the serializer uses Xerces' XML 1.0 and XML 1.1 character
  tables, saving one 65,536-byte table each when both owners are loaded
  (#3513, #3514).
- **XML 1.0 qualified names** are validated without substring allocation:
  0 bytes per prefixed call instead of 112 to 3,216; long inputs took more
  time in the sample (#3520).
- **Xalan file URIs** use the shared `java.xml` resolver: on dense
  8,192-character paths, 52,160 instead of 63,184 bytes per operation (#3518).
- **Xalan URI validation** shares the Xerces scheme check and validates host
  names by index. The first scheme check in a fresh JVM measured slower
  (0.751 ms instead of 0.030 ms of thread CPU) (#3526).
- **XPath `translate()`** in compiled XSLT uses first-match lookup and a
  per-thread buffer of at most 2,048 UTF-16 units (#3529).
- **`m3.parallel`** backend selection reuses the ordering it already holds;
  `Backend.probeAll()` keeps its reasons (#3523).

### CI and build

- `jdk.m3.io` builds its OS probe library for Windows and macOS (#3519).
- Pull-request naming checks fail only on newly introduced package-layout
  violations; manual and release runs keep the whole-tree check (#3555).
- The source-built test matrix (Linux x64, Windows x64, macOS aarch64) adds
  `jaxp/transform` (#3514, #3520) and the two CollectionViews range suites,
  with a check of their JTR results (#3541).
- New workflows: Xalan translate on six runner configurations (#3529),
  archived range JTR attestation (#3537), OS optional-work budget (#3539) and
  a read-only Swing JNI preimage preflight (#3515).

### Tests

- jdk `tier1_part2` now includes `javax/xml/transform` with the new XML
  regressions (#3513, #3514, #3518, #3526, #3529); `tier1_part3` adds
  `HostPageGeometry` (#3519) and moves `PathOps` and `ResolveVarargsContract`
  in from tier2 (#3546).
- Three composite-builder stress tests build their messages only on failure;
  #3522 reports 561.0 s to 32.6 s and 427.1 s to 63.8 s.
- The Object JNI fixtures accept a multi-entry `java.library.path`, and the
  Object atom test now discovers its 42 JUnit tests instead of none (#3532).
- Six M3 String tests follow the current storage and ownership contracts
  (#3533).
- `DefaultStaticInvokeTest` filters inherited `Object` methods by declaring
  class; `doc/m3jdk-invariants.md` clarifies the naming checks and release
  gates (#3534).
- A jtreg test for `GrammarImageTool` and grammar image loading; #3544 says it
  was not run under jtreg locally.
- The Linux x64 fastdebug jtreg results of the two CollectionViews range tests
  (run 46268823763) are archived with a verifier (#3535); #3537 makes the
  verifier require the executed `-Xint` argument.

### Documentation

- #3557 adds 13 text records and five ZIP archives under
  `m3/docs/convergence/2026-12-04/`. It changes no code, API or build
  definition.

### Known issues and holds

- **No tier1 run on the current `master`.** jdk/tier1 is not green on
  `master` and has not passed as a release gate. The tier1 runs that #3511
  and #3525 cite, on their branches, still report failures in jdk part 1 and
  langtools.
- **Merged while marked HOLD, draft or "do not merge":** see "Open before
  release". #3557's description also asked to keep it as a draft until
  documentation and provenance approval.
- **Native results pending:** #3511's four feature tests on macOS; a macOS
  result for #3519; the macOS jobs of #3529's workflow; Windows and macOS
  results for #3541's range suites.
- **Not on `master`:** #3516, #3521, #3524, #3530, #3531, #3538, #3547,
  #3548, #3549, #3552 and #3554 were merged into other branches. #3512,
  #3517, #3527, #3528 and #3542 were merged into stacked branches after
  #3556; their String changes are on `master` through #3556.

## Licensing facts

These are facts from files in this repository. They are not a licensing
decision.

- `LICENSE` (GPLv2), `ASSEMBLY_EXCEPTION` and `ADDITIONAL_LICENSE_INFO` are
  byte-identical to the official tag `jdk-21.0.14+6`.
- `M3-SYNEXIA-NOTICE.md` states that Apache-2.0 applies only to first-party
  files or paths that explicitly identify that scope, and that the notice does
  not relicense OpenJDK or JDK-derived source code.
- Third-party code ships in `java.base` and the new modules, with notices in
  each module's `legal/` directory:
  - `java.base`: FastDoubleParser, zero-allocation-hashing and shortstring,
    since #3545 Apache Harmony (the sequential-list rotation used by
    `Collections.rotate`, notice in `apache-harmony-collections.md`) and
    Apache Lucene 9.10.0 (the finite automaton classes `M3Automaton`,
    `M3AutomatonOps`, `M3RegExpCompiler` and `M3RunTable` of
    `jdk.internal.mindex`, notice in `lucene-automaton.md` since 2026-12-17);
  - `jdk.m3.annotations`: JSpecify;
  - `jdk.m3.collections`: Eclipse Collections, Apache Commons Collections,
    Guava, HPPC, Roaring, JCTools, Disruptor, Vavr, Bifurcan, Capsule and
    Brownies;
  - `jdk.m3.graphics`: Skia (its notice also covers libraries that Skia uses,
    such as FreeType, HarfBuzz, ICU, libpng, libjpeg-turbo, libwebp and zlib)
    and Skija;
  - `jdk.m3.search`: Lucene, OpenNLP and SLF4J;
  - `m3.parallel` and `m3.parallel.bulk.provider`: licence and notice files.
- #3503 added the SPIRV-Cross sources together with their licence texts
  (`LICENSE` and `LICENSES/`) under
  `src/jdk.m3.graphics/share/native/libm3graphics/skia/third_party/externals/spirv-cross/`.
  Since 2026-12-17, `src/jdk.m3.graphics/share/legal/skia.md` carries these
  licence texts and one header notice of the SPIRV-Cross sources for each
  copyright holder.
- `jdk.m3.function`, `jdk.m3.io`, `jdk.m3.llm`, `jdk.m3.logging`,
  `jdk.m3.paradigm` and `jdk.m3.tornado` have no `legal/` directory in the
  source tree. For `jdk.m3.llm` the build copies the licence and notices of
  `m3/llm` into the image's legal files; since 2026-12-17 the licence is
  named `LICENSE-Apache-2.0`. Before, `jmod` kept the JDK's own `LICENSE` and
  dropped the module's file of the same name.
- The HotSpot Vitals code comes from SapMachine (#2929).

## Building from source

- **Native graphics engine.** By default (`--with-skia=auto`), the build
  compiles the bundled Skia engine for `jdk.m3.graphics` on these targets: Linux
  x86_64, aarch64, x86 and arm; macOS x86_64 and aarch64; Windows x86_64,
  aarch64 and x86; Android x86_64, aarch64, x86 and arm; iOS x86_64 and
  aarch64 (`make/autoconf/lib-skia.m4`).
  - This needs GN 2175 built from revision
    `b2afae122eeb6ce09c52d63f67dc53fc517dbdc8`, Ninja and `python3`.
    `configure` stops if GN is missing or reports another version.
  - On Linux the engine also links `libEGL` and `libGLESv2`, so their
    development packages are needed (`libegl-dev` and `libgles-dev` on Ubuntu,
    as `.github/workflows/build-linux.yml` installs them). `configure` does not
    check for them; without them the link of `libm3graphics` fails.
  - Windows build hosts and Android targets need more; see `doc/building.md`.
  - `--with-skia=none` keeps `jdk.m3.graphics` Java-only.
  - #3501 documents these requirements in `README.md` and `doc/building.md`.
    `doc/building.html` was not regenerated and still matches upstream.
- **Windows x64:** the build failed in the Skia step until #3503 added the
  SPIRV-Cross sources it needs on 2026-11-30. With them, windows-x64 release
  and debug build in CI (run 46348768852 on the branch of #3503, and run
  46366975406). Windows is not a claimed platform for this preview.

## Known limitations

- **Platforms.** Only linux-x64 is intended for the preview. The other Linux
  architectures, macOS x64 and aarch64, windows-aarch64 and, since #3503,
  windows-x64 build in CI but are not claimed.
- **Two G1 tests fail on windows-x64 only**
  (`gc/g1/TestMixedGCLiveThreshold.java#25percent` and
  `gc/g1/TestSkipRebuildRemsetPhase.java`). This is recorded as a known
  Windows-only regression. jdk21u has the same tests and does not ProblemList
  them, and they are not ProblemListed here either. #3505 traces the failures
  to the startup heap, not to a G1 defect (see "Test status").
- **`-XX:+UseM3StringStorage`** is experimental and much slower.
  - In the triage in #3494, a 40,000-script workload took 3.5 s with the flag
    off and 400 to 500 s with it on (about 140×).
  - 13 M3 String tests fail in tier1; 12 of them run with the flag.
    Canonical M3 String storage is not claimed.
- **Vitals** sampling is on by default (see above).
- **Testing.** These notes report tier1 only, and tier1 fails (next section).
  No release candidate has been built from the current `master`; the
  2026-11-09 integration candidate (`1528a255c477`) predates it (see
  `m3/release/RELEASE_PREPARATION.md`).

## Test status at the time of writing

- `OpenJDK GHA Sanity Checks` does not run on pushes to `master`
  (`.github/workflows/main.yml`).
- **Current `master` (`7a03e465f752`, 2026-12-04):** no tier1 run. The
  `OpenJDK GHA Sanity Checks` push run on it (47304915082) skipped its build
  and test jobs after its "Prepare the run" job was cancelled. The later
  merge of #3557 (`eba3214343ca`) is documentation only; its push run was
  still queued when checked. jdk/tier1 is not green on `master` and has not passed as a
  release gate. The observations below are dated and predate the 2026-12-04
  merges.
- The nearest complete run is run 46269203523 (2026-11-29), a push to branch
  `m3/os-memory-pressure-20261129` at `70f916aa05a`, which is an ancestor of
  `master`. Its tree differs from `42427b5cd4d6` in four files: a test fix
  (`M3ScheduledProgress`, #3494), one row of `make/data/m3regex/REGEX_SITES.tsv`,
  one workflow and one document. #3503 then added the SPIRV-Cross sources.
  - **Builds:** linux-x64, linux-x86 and the HotSpot build variants, the five
    Linux cross-compiles, macOS x64 and aarch64, windows-aarch64 and docs pass.
    windows-x64 debug and release fail on the missing SPIRV-Cross sources,
    which #3503 later added.
  - **linux-x64 tier1:**
    - jdk part 1: 1,260 tests, 1,243 passed, 16 failed, 1 error;
    - jdk part 2: 1,100 passed;
    - langtools: 4,448 tests, 4,440 passed, 8 failed;
    - jdk part 3, lib-test, every hs/tier1 group (including `runtime/Vitals`)
      and the M3 native graphics job pass.
  - **macos-aarch64 tier1:**
    - jdk part 1: 1,251 tests, 1,236 passed, 15 failed;
    - jdk part 2: 1,100 passed;
    - langtools: 4,448 tests, 4,440 passed, 8 failed;
    - hs/tier1 serviceability ended without a result after about 60 minutes;
      #3494 reports that the hosted runner lost communication;
    - the other hs/tier1 groups pass.
- **Failures in that run that #3494 also lists for earlier runs:**
  - the 4 launcher tests (see "Launcher");
  - `MethodRefStuck`, `CompletionSuggestionTest`, `JavadocHelperTest` and
    `DefaultStaticInvokeTest`, which follow from the API additions;
  - `DotFileTest`, which follows from `java.desktop`'s new
    `requires transitive java.management`;
  - `M3RuntimeCompatibilityHold`, which expects 6 virtual `Object` methods while
    the VM now has 7;
  - 13 M3 String tests (12 of them run with `-XX:+UseM3StringStorage`).
- **Linux-only failures that come and go:**
  - `M3CompositeBuilderTest` timed out after 480 s;
  - the performance guard `M3NumberParseAtomsPerf` failed (float 159.2 versus
    115.3 ns/op, against a 1.25× allowance). #3494 saw 1 failure in 6 earlier
    runs.
- **Fixed since the runs triaged in #3494:** `M3ScheduledProgress` (#3494) and
  `AndroidProcessRuntimeChecks` (#3487).
- **First windows-x64 tier1 run:** run 46366975406 (2026-11-30), a push to the
  branch of #3504 at `36a1f7d8c020`. Before #3504 the Windows test jobs could
  not check out the repository. The run's tree is `master` without #3505 and
  #3506. #3505 triages its windows-x64 failures.
  - **Passed:** the release and debug builds, jdk parts 2 and 3, lib-test, and
    the hs/tier1 compiler, runtime and common groups.
  - **Failed:** hs/tier1 gc (372 tests, 370 passed, 2 failed), hs/tier1
    serviceability (336 tests, 335 passed, 1 failed), langtools (4,438
    passed, 8 failed), the M3 native graphics job (1 failed) and jdk part 1.
  - **The 12 triaged failures:**
    - 8 in langtools, known from linux-x64 and macOS: the 4 launcher tests,
      `MethodRefStuck`, `CompletionSuggestionTest`, `JavadocHelperTest` and
      `DotFileTest`, with the same messages as on linux-x64 in this run;
    - `serviceability/sa/ClhsdbDumpclass.java`, fixed by #3505. The tree
      carried JDK-8242152 without its follow-up JDK-8310618, so javap ran
      without `-verbose` and printed no `StackMapTable:`. Linux CI skips the
      test because SA cannot attach there. #3505 backports JDK-8310618
      (byte-identical to openjdk/jdk `370b8b2644e8`); on its branch the
      windows-x64 serviceability job passed 336 of 336 (run 46430046025);
    - `jdk/m3/graphics/NativeGraphics.java`, fixed by #3506. Skia's
      DirectWrite font manager returns no face for a null family, so the test
      measured an empty typeface. On Windows only, the test now falls back to
      the legacy default face and checks that it has glyphs; on #3506's branch
      the M3 native graphics job passed on windows-x64 and linux-x64 (run
      46484999466);
    - `gc/g1/TestMixedGCLiveThreshold.java#25percent` and
      `gc/g1/TestSkipRebuildRemsetPhase.java`, Windows-only. Windows does not
      map the CDS archived heap, so the startup objects are created at runtime
      and their live set spills past one 1 MB region; #3505 names M3's larger
      boot module graph as the likely source of the extra bytes, without
      attributing them to one commit. Both tests are byte-identical to jdk21u.
      They still fail on #3506's branch (run 46484999466).
  - **jdk part 1, triaged after #3505:** 1,256 tests, 1,239 passed, 17 failed,
    the same 17 in runs 46430046025 and 46484999466.
    - 15 also fail on linux-x64 in the same run with the same messages: 13 in
      the M3 String qualification tests (for example
      `M3StringConcatLengthOverflowTest` runs out of heap in `String.repeat`,
      and `M3StringJniShadowLifetimeTest` still looks up the removed
      `M3String.compatibilityValue()`), plus `M3RuntimeCompatibilityHold` and
      `DefaultStaticInvokeTest`, which count the extra public `Object` methods.
    - 2 are Windows-only, with the same cause: `M3StringLexiconHashIndexTest`
      and `MapGuardTest` delete or rewrite a file while it is still
      memory-mapped. Linux allows this; Windows refuses until the mapping is
      released by garbage collection. The fixes are test-only and are not yet
      delivered.
  - In the same run, linux-x64 failed only in jdk part 1 and langtools, as in
    run 46269203523, and most macos-aarch64 test jobs were cancelled.

## Versions

- `make/conf/version-numbers.conf` gives version 21.0.14, date 2027-01-19 and
  `DEFAULT_PROMOTED_VERSION_PRE=ea`, as `jdk21u-dev` has them (#3257).
  `.jcheck/conf` also names 21.0.14.
- With the repository's default configure options and branding:
  - `make/conf/branding.conf` sets the product name to `OpenJDK` and the
    company name to `N/A`;
  - `make/autoconf/jdk-version.m4` sets the version-pre string to `internal`,
    so `java -version` reports a version that starts with `21.0.14-internal`.
- The release workflow (`.github/workflows/m3-release.yml`) adds only
  `--with-version-opt=m3.<n>[-qualifier]`, taken from the tag.

## Release contract status

`m3/release/release-contract.json` names the intended release:

Tag: `m3jdk-21.0.14-m3.1-preview` · Branch: `release/m3jdk-21.0.14-m3.1-preview` ·
Tier: `P0_TECHNICAL_PREVIEW`.

The tag does not exist. The branch exists, but holds a single commit dated
2026-10-31 on top of `890adb6410da`, and does not match `master`.

**Platforms.** The contract says the preview ships **linux-x64 only**. Every
other platform is `NOT_CLAIMED`: macos-x64, macos-aarch64, windows-x64,
windows-aarch64, linux-x86, linux-aarch64, linux-arm, linux-ppc64le,
linux-riscv64, linux-s390x, android-arm64 and ios-arm64.

**Gates.** All eleven `mandatory_release_gates` need a receipt bound to the
release commit and tree. `master` has no release evidence manifest
(`m3/release/queue/current/evidence.json`), so no gate has a receipt for the
current tree. The latest public results:

| Gate | Latest public result |
| --- | --- |
| `M3_FOUNDATION_TESTS` | Job "immutable text foundation" passed in the last dispatched `M3 first release admission` run, 46125594528 (2026-11-28, `master` `e27ab8d5166`). |
| `PRECOMPUTE_JAVA_DIFFERENTIAL`, `PRECOMPUTE_JNI_NATIVE_PARITY` | Job "Java and JNI precompute parity" passed in the same run. |
| `RIGHTS_AND_LICENSE_BOUNDARY`, `SOURCE_TREE_AND_UPSTREAM_BASELINE`, `RELEASE_CLAIMS_VALIDATION`, `PROOF_PACK_SHA256` | Job "release contract and provenance" failed in the same run. #3485 fixed two of its test failures and states that the job stays red because of the `M3Arrays` receipt chain. |
| `OPENJDK_SANITY_MATRIX` | Fails: tier1 failures on linux-x64 (see "Test status"). |
| `M3_MAVEN_CONTROL_REACTOR` | The contract names `hsoliwal/M3jdk21` as the owner. **PENDING — receipt produced inside M3jdk21 required.** The producer is on HOLD: it does not start while 796 retained recipe sources remain (#3486). |
| `STRING_UTF16_CONTRACT`, `M3_CHANGED_ATOM_COVERAGE` | No job in `m3-first-release-admission.yml` produces them, and no result is recorded. |

The admission jobs run by dispatch, on pull requests that change `m3/**` and on
pushes to `release/**`. They have not run on the current `master` commit.

**Recipe custody/owner policy.** The contract blocks the release while legacy
recipe sources remain (`legacy_recipe_sources_block_release`). Migrating or
retiring the 796 retained sources is an owner decision (see "Open before
release").

**Naming.** The whole-tree naming fixed point is not reached: the
`M3JDK naming standard` job reported 406 package-layout violations on
`42427b5cd4d6` (run 46334805597).

### Non-claims

The contract marks each of these `NOT_CLAIMED`, and this preview does not make
them:

- `java.lang.String` backed by M3 String storage
  (`java_lang_string_backed_by_m3_string`);
- full regex precompute (`full_regex_precompute`);
- full jtreg compatibility (`full_jtreg_compatibility`);
- better performance than OpenJDK 21
  (`performance_superiority_over_openjdk21`);
- qualified arrays, collections, or SWT/Eclipse IDE integration
  (`arrays_qualified`, `collections_qualified`, `swt_eclipse_ide_qualified`).

The optional TornadoVM runtime is conditional on an exact matched-image receipt
(`optional_runtime_capabilities`), and no such receipt exists.

## About this file

This file replaces the candidate notes of 2026-11-12. Those notes described the
2026-11-09 candidates and carried a platform table marked as a
"Historical CI snapshot only" (2026-10-31 observations, not 2026-11-07 current).
They remain in this file's Git history.

The 2026-12-04 refresh adds "Changes merged 2026-12-01 to 2026-12-04" and
notes in the sections those changes affect. Dated observations from earlier
checks are kept as written.

The 2026-12-18 update corrects or adds the entries named at the top of this
file. It does not refresh the other sections.
