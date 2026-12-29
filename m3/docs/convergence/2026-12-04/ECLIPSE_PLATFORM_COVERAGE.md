# Eclipse Platform + SDK — Complete Scope and Ownership Matrix

**Source composition anchor:** `hsoliwal/eclipse.platform.releng.aggregator` master `1a94ba0d0d5084c842416c416338bb89ac7e456c`, `.gitmodules` blob `6c23355c6a61cd1823602cc429aa8b8b387742a6`. Its **12 Gitlinks** are reproduced with exact pinned SHA and fork remote in `ECLIPSE_GITLINKS.tsv`; its **17 top-level Maven reactor modules** are listed below. A Gitlink or module declaration establishes **source inclusion**, not a compiled, tested or installed product.

## 17 top-level modules

`eclipse-platform-parent`, `eclipse.platform.releng.prereqs.sdk`, `eclipse.jdt/`, `eclipse.jdt.core`, `eclipse.jdt.core.binaries`, `eclipse.jdt.debug`, `eclipse.jdt.ui`, `eclipse.pde`, `eclipse.platform`, `eclipse.platform.ui`, `eclipse.platform.common`, `eclipse.platform.swt`, `equinox`, `equinox.p2`, `eclipse.platform.releng`, `products`, `sites`. Additional native Equinox/SWT binaries are tracked Gitlinks and must also be qualified; top-level module count is not total bundle count.

## Platform area → M3JDK21 substrate → contract/certification gate

| Area / Eclipse owner | M3JDK21 candidate/current substrate | Tests still required beyond a source census |
|---|---|---|
| Platform runtime, IAdaptable/adapter manager | class identities, M3Class/metaspace metadata, primitive lookup indexes | classloader/order/extension and adapter invalidation |
| Equinox OSGi registry, bundles, services, DI | existing OpenJDK21 services, indexed discovery | OSGi TCK, bundle/classloader lifecycle and dynamic wiring |
| Equinox launcher/native platform bridges | JDK native launcher/JNI; existing Equinox binaries | Win32/macOS/GTK launcher compatibility; signed binary release |
| Equinox event/log/config/preferences | Event/Config/Preferences service and native java.util concurrency | service order, dynamic dispatch, persistence, concurrent callback identities |
| Jobs/JobManager/ISchedulingRule | `ExecutorService`, scheduled defaults, Futures, M3 progress | symmetric scheduling-rule conflicts, nesting/family/priority and restart/cancellation |
| Progress/SubMonitor | M3 progress contexts, child budgets and borrowed monitored Runnable/Callable | fractional accounting, interruption, done-once, cancellation and UI progress |
| Workspace IResource/IProject/IWorkspace | M3File/M3FS snapshots, primitive metadata/delta indexes | linked resources, session tree, scheduling rules, refresh, markers, undo, participants |
| EFS/IFileStore filesystem providers | native M3FS/SQLite JNI, directory pages, stat batch | symlink/alias/cross-provider copy, no-op read-only, mounts, cancellation, error codes |
| Files/streams/shadow streams | java.io InputStream/OutputStream progress and shadow patterns | strict stream read/EOF/append/offset, byte-level exactness, progress contracts |
| IResourceDelta and change listeners | `java.util.ChangeJournal`, positional delta/AST facts | event order, generation overrun, stable resource identity and workspace transactions |
| Markers/annotation/properties/problems | Eclipse Platform markers, M3MarksPlugin AST/grep signal inventory | marker persistence/ids, Problems view sorting/filter/delta, no mark = implementation claim |
| Platform UI 3.x workbench | JFace/viewer, `java.desktop`, SWT original owners | workbench lifecycle, commands, perspectives, focus, disposals and workbench jobs |
| E4 UI model, CSS, DI, data binding | M3 primitive signal/index substrate, original E4/OSGi model | runtime model, injection, binding cycles, theme and CSS propagation |
| SWT widgets/controls | original SWT plus `java.desktop` and native JNI primitive geometry | Win32/GTK/Cocoa/Android/iOS UI thread, selection, layout, native resources |
| SWT lists/tables/trees virtual/nonvirtual | M3 window, state masks, primitive row/column ordinals | setData/range/dirty repaint, overscan, backed selection, accessibility |
| JFace viewers/filtered/sorted wrappers | `java.util.CollectionViews`, `jdk.m3.collections` mask/index APIs | equality/comparator stored representative; view refresh and reentrancy |
| JFace resources/text/editors | M3String/regex/facts, Java2D/SWT original rendering | editor/document edit/version, text layout Unicode, annotations and cursor |
| Draw2D, GEF Classic/Nebula, NatTable | viewport arithmetic, Z layers and native paint batches | hit testing, clipping, z-order, damage regions, dragging, pixel/theme/parity |
| Swing/AWT/JavaFX semantics | `java.desktop` and only source-proved functional JNI ideas | EDT/disposal/LAF/accessibility/IME; no SWT equivalence claim |
| JDT core/ECJ/compiler.batch | javac/JDT attributed AST, M3AST indexing, Java 21 compiler tools | ECJ/javac differential, binding error recovery, working copies and ABI |
| JDT UI/refactoring/ASTView | M3AST semantic deltas, Eclipse JDT original infrastructure | textual edit ownership, refactor undo, across-project/import scopes |
| JDT debug/launching/JDI | JDI/JVMTI/JFR, compiler/source/bytecode maps | breakpoints, hot swap, source maps, virtual threads and launch lifecycle |
| PDE core/UI/build/annotations | Maven/Tycho/OpenRewrite, modular metadata signals | OSGi manifest/feature resolver, PDE API Tools and baseline versioning |
| Equinox p2 and update manager | Maven/JMOD/artifact identity and checksums | repository metadata, provisioning, rollback, signed product installs and update sites |
| Ant, Maven, EGit/team, compare | M3 smart incremental Maven, M3File deltas, original SCM semantics | launch config, workspace dirty state, merge/compare/rename case and VCS identities |
| Help, UA, terminal, intros/tips | runtime help services / native console | help indexing/webapp, browser dependencies, packaging and localization |
| SWT native GPU/Skija/rendering | original JNI + bounded GPU primitives and OS graphics | GC native pointer lifetime, device loss, resource disposal, GPU throughput |
| Mobile & all platforms | explicit Android NDK/iOS target profiles, GTK/Win32/Cocoa | platform ABI, 32/64bit, little/big endian, different event loops, CI artifacts |
| SDK products, examples, releng, sites | original Tycho reactor/product packaging | reproducible build, full test suite, API baseline, installation smoke and checksum |
| Optional EMF/Eclipse Collections | parent-indexed filtered/sorted/change-journal candidates | EMF notifications/containment/undo, Eclipse Collections API closure; external to core SDK |

## Input/measurement rules

- The Synexia 109-family matrix includes source sightings/marked candidates, **not 109 implementations**. It is the detailed candidate list: https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/runs/20261021-eclipse-jdk-gap-pass/M3_ECLIPSE_CAPABILITY_MATRIX.tsv.
- Earlier mark counts of 3,733 source locations and 3,235 additional UI-thread candidates are mark **candidates**, not test passes.
- A prior `M3MarksPlugin` test for `org.eclipse.ui.ide` reported 4,319 AST marks. That scope is only one bundle and not a complete Java/OSGi census.
- The source inventory recipe Synexia PR #12853 is merged and checks Gitlinks, reactors, all tracked files, Git object identities and marked/unmarked Java. The full installed aggregator all-source scan and Tycho release gate must still be executed at current 12 pinned Gitlinks.
- The aggregator `.gitmodules` now points all 12 submodule remotes to `hsoliwal` repositories, which is progress since the October upstream-submodule baseline. This alone does not prove all pinned commits are fully qualified or upstream-compatible.

## Release gate (must all be real receipts)

1. Build the complete 17-module reactor with initialized, verified 12 Gitlinks and native binaries at exact pinned commits.
2. Compile and test original bundles under Java 21 and correct Tycho test lifecycle (`mvn verify`); do not count `mvn test` as a Tycho UI test run.
3. Verify PDE API baseline/semantic versions and original JDT/ECJ/Javac/JDI behavioral differential.
4. Execute Equinox OSGi TCK and p2 end-to-end install/update/rollback.
5. Run SWT/JFace/E4 native UI, headless/virtual display and interactive suites across supported OS/arch combinations.
6. Execute M3JDK21 source-built JDK/jtreg/native/JNI regression and compare public API and serialization identities against original contracts.
7. Publish checkable SHA-256 provenance, build/test reports, plugin/feature resolution, product images, startup/install smoke and signed release notes. Do not infer these from documentation, merged PRs or local synthetic Java tests.
