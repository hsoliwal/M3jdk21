# M3JDK21 Native Product / Synexia Recipe Invariants

## I. One product, original implementation owners

M3JDK21 is the Java 21/JDK/HotSpot/JNI distribution itself. Not `M3 + OpenJDK`, not a bolt-on service, not a bridge package, not another `M3ArrayList` overlay to replace a `java.util.ArrayList` reference without its contract. Qualify code at its **real original owner**: OpenJDK `java.base`, `java.desktop`, original M3JDK21 `jdk.m3.collections`, `jdk.m3fs`, `m3/file`, `M3AST`, native library, compiler, or Eclipse/SWT owner where a toolkit contract remains authoritative. Keep Java public and binary behavior, reflection, serialization, resource lifecycle and library-specific API compatibility; any optional *new* API is separately admitted and versioned.

`com.synexia`, local convergence workspaces and donor forks are authoring/testing/catalogue places only. Existing Synexia recipes, code-quality signals, parallel candidate generation and historical evidence are reusable. Never create a product runtime dependency on Synexia or a second source of truth.

## II. Array / offset / mask representation

- Own values with dynamic `Object[]` or typed primitive arrays. Track capacity, logical count, free spans, physical head and stable slot IDs explicitly; prefer primitive `int[]` and `long[]` indexes/prefixes/offsets, `byte[]` state planes, and `long[]` bitmaps.
- Keep entry identity distinct from value equality. A slot can have flags for LIVE, VISIBLE, DIRTY, DEFERRED, RESIDENT, TOMBSTONE, ownership, visibility, etc. Flag names and bit widths must be source-owned, not accidentally collapsed to bool or truncated by JNI. Parent-owned objects may materialize a facade **only** when the public API requires it.
- Paired lanes must move atomically with respect to failure: stage all replacement arrays before publication; copy/compact reference and mask lanes through identical physical coordinates; on native calls do not retain unrooted Java heap addresses.
- Use high-/low-span copies for wraparound rings, prefix/suffix bit scans, stable in-place compaction, rank/select/prefix counts, segmented indexes and lazy sorted/filtered projections. Prefer O(1) additional scratch when the contract permits; bounded O(k) output/index scratch is justified for viewport windows or snapshots.
- Distinguish immutable independent snapshots from live filtered views. A sorting/filtering wrapper must preserve comparator equivalence, stored representative, range admission, traversal order, null/duplicate behavior, mutation policy, exceptions and callback evaluation order. `Set` and `NavigableSet` equality is not a general substitute for comparator equivalence.
- Filtering and sorting are operation categories, not blanket permissions to change observable behavior. Stable ties, reverse views, `Spliterator.SORTED/DISTINCT`, `getComparator()`, `forEachRemaining`, iterator invalidation and concurrent mutation semantics are first-class contracts.
- Preserve backward-compatible original `java.util` implementations where clients depend on concrete class identity, serialized shape, subclass hooks or reflection. Do not replace every JDK collection with a new class merely because it is array-backed.

## III. Java/JNI split

Move bounded primitive masks, offsets, native OS metadata, syscall batching, index scans and drawing primitives across JNI only with explicit pin/release, error, ABI, platform and observability gates. Java predicates/comparators, `Runnable`, `Callable`, `Future` and progress callbacks remain managed Java executions by default; no speculative native callback or native object-address cache. JNI is never a substitute for thread/GC lifetime proof. Existing M3FS native/SQLite and collection selector owners have priority over any new native engine.

## IV. Eclipse convergence is substrate convergence, not replacement of Eclipse semantics

Eclipse `Job`/`JobManager` integrates scheduling rules, job priorities/families, `IStatus` and UI lifecycle; Java executors are a substrate, not evidence of full JobManager equivalence. `IResource` and EFS integration must preserve handles, linked resources, workspace transactions, markers, change events, delta visitors, refresh depth and provider identity. Equinox owns OSGi lifecycle, service registry, classloading, extensions and bundle wiring. SWT/GEF/Nebula own platform widgets, UI thread, native resource disposal, accessibility, paint damage, input capture and Z-order; do not infer these from Swing EDT tests. JDT AST/compiler integration requires exact binding scopes, working copies, Java language, error recovery, output ABI and source/bytecode agreement. PDE/releng/p2 own manifest/API-baseline/product/install/update guarantees.

## V. Atomization → patternization → recipe-first invariants

1. Inventory the exact Git revision, caller closure, existing source owners, older strongest known proofs, donors, licenses, symbols, markers, and AST/bytecode signals.
2. Freeze the observable contract (public and protected surface, package-private cross-module contract, reflection, JNI names, I/O, exceptions, ordering, identity, callbacks, synchronization, GC, serialization and resource states). Preserve baseline fixtures and preimage SHA-256/Git blob IDs.
3. Decompose **one file** into coherent, replaceable behavioral atoms. No arbitrary fragmentation or new framework; a file can have unlimited atoms as long as the composed behavior is unchanged. Use logic hash + SimHash and catalogue lookup to find previously solved shapes.
4. Catalogue by problem type and compare incumbent, OpenJDK/Synexia implementations and legally usable GitHub donors, plus LeetCode/HackerRank/GeeksForGeeks as *category/test-shape references*—not as automatic copy permission. Record complexity, cache/GC costs, cold/warm effects, license/NOTICE, chosen/rejected algorithms and facts.
5. Improve the **reusable source-sealed Maven/OpenRewrite recipe** in Synexia. Generate trivial, ordinary, complex, hostile and pathological Java/native fixtures; validate decoy code in comments, strings, text blocks and regex. Check permutations of recipe order, deterministic serial replay, independent bounded parallel candidate trials, and convergence to identical roots.
6. Execute exact recipe on exact source, one file at a time. Reject absent/drifted before sources, unregistered paths, duplicate identities, partial connector reads, missing generated tests and incompatible imports. Product receives only materialized postimages, with a linked canonical recipe receipt.
7. Gate in order: diff/manifest → lint/format/API metadata → compiler → JUnit/jtreg → native/OSGi/SWT runtime → performance/resource measurement. An unexecuted gate is `PENDING`, never `PASS`. Test run with zero tests or skipped tests is a failure, not green.
8. Freeze minimized counterexamples `(stage, kind, signature)` as append-only hashes, improve recipes, and re-run historical cases. No rebases, force-push or silent behavior changes to historical evidence.
9. Escalate mutation scope only where contracts force it: FILE → PACKAGE → MODULE → REACTOR → API. For source-compatible JDK changes also inspect `javap`, reflection and the Java SE/OSGi baseline contract.
10. Publish first the Synexia canonical recipe and tests; then the M3JDK21 original-owner PR. A merged PR alone is not delivery: the installed JDK image, packaging, native binaries and downstream Eclipse applications need independent checks.

## VI. Existing design directions preserved as candidates

M3File and M3FS: content-addressed snapshots, metadata-gated change detection, shadow streams following primary reads, progress-aware InputStream/OutputStream, provider-specific native stat, partitioned deltas and change journals. M3AST/JDT: byte/AST/semantic delta and compilation/indexing for incremental Maven, direct eclipse AST facts, Javac/JDT parser differences, class metadata lifecycle. M3String/regex: immutable interned atoms, slices/ropes, token-aware regex, JVM/OS intern channels and canonical Unicode boundaries. DOOPS: parent-owned flags with lazily materialized child facades, compiled lifetime/ownership evidence, pressure-aware eviction and viewport overscan. M3 compute/PMem/GPU: option-specific native/NUMA and mapped-memory qualification, not an implied universal speedup. UI: layered/Z-axis viewport, damage-aware painting, native widgets GTK/Win32/Cocoa/Android NDK/iOS, and Skija/GEF comparisons without dropping original SWT contracts.

## VII. Nonclaims

This discussion did not establish universal JDK21 Java Compatibility Kit conformance, production-ready all-platform SWT, full Eclipse Tycho/Equinox/p2 products, or proofs that arbitrary semantic source refactors preserve *all* behavior. No current document is a promise of those results until relevant executable gates and source identity are verified.
