# M3JDK21 / Eclipse Full Program — Ordered, Reviewable Passes

This is a finite ordered next-action programme for an **open-ended source inventory**, not a claim that every task has already been executed. Commit small, exact source-sealed PRs rather than one unreviewable thousands-file change. Work independently only on read-only candidate discovery; mutate each file serially.

## Gate 0: pin and stabilize full source census

Clone aggregator commit `1a94ba0d0d5084c842416c416338bb89ac7e456c`, initialize all 12 Gitlinks at `ECLIPSE_GITLINKS.tsv`, verify every Gitlink object's existence and non-drift, enumerate all nested Maven/Tycho modules, poms, manifests, Java classes, native headers, resources, tests and marks. Run the Synexia coverage recipe #12853 on actual files, not just its synthetic fixtures; preserve all old source handles. Generate `CENSUS_STATUS.tsv` with `MISSING`, `VERIFIED_SOURCE`, `MARKED_CANDIDATE`, `RECIPE_QUALIFIED`, and `PRODUCT_QUALIFIED` separately.

## Gate 1: converge and prove current collections/JNI

Review arrays/offsets/masks across `java.util` and `jdk.m3.collections`, starting with merged deque ring spans (#3372), selected ordinal native path (#3374), masked survivor-run (#3440), `CollectionViews`, sorted/navigable range facade and `ChangeJournal`. Verify current master's exact source blob. Run original JUnit/real JNI C test and synthetic independent counterexamples, compare membership and sorting semantics with unmodified Java 21. Recover anything still unique to closed unmerged #1764 only after new exact-source review. Merge only if full source module gates pass.

## Gate 2: core jobs/progress/runtime

Unify `ExecutorService` monitored single/bulk defaults, `ScheduledExecutorService` and progress/child lifecycle with original Eclipse Job/JobManager scheduling rules. Test cancellation/rejection/future order/timed outcomes in installed image. Do not replace JobManager's priorities, families, begin/end rules or dynamic plugin authority by assumption. Keep task Java callbacks off JNI by default.

## Gate 3: M3File/M3FS/EFS/workspace resources

Run EFS native provider tree copy/delete/symlink/alias/no-op/readonly/monitor fixture across live JNI and cross-provider destinations. Extend provider-native stat batches and row/status masks only through original M3FS owner. Add `IResourceDelta` and marker change streams with correct workspace lifecycle, snapshot and generation semantics; bind hashes/mtime/length conservatively without false equality.

## Gate 4: JDT/AST/compiler and incremental build

Pin Eclipse JDT core/ECJ/JDT UI/debug and original javac M3AST fact reader. Derive lexical/symbol/semantic/ABI source deltas at compilation; decide file→package→module invalidation. Test Java 21 syntax, records/sealed/lambdas, broken working copies, SourceAttachment, Java model, reconcile/annotation/undo. Gate Maven/Tycho build cache on real ABI/resource dependencies, not estimated source text similarity.

## Gate 5: SWT/JFace/E4/GEF/Nebula/UI

Inventory and freeze viewport/selection/model/damage/paint contract for each List/Tree/Table viewer. Improve original JNI-backed SWT windows using primitive logical rows and masks; layer Z-index/damaged regions only with exact native input/accessibility proof. Cross-check Win32/GTK/Cocoa separately; Android/iOS experimental until platform binary acceptance. Reuse Photoshop-like layers/GIMP/GTK/Skija rendering ideas conceptually; never copy GPL/EPL/other donors without rights/provenance and original API parity.

## Gate 6: Equinox/OSGi/PDE/p2/SDK release

Run original OSGi TCK, PDE API Tools/manifest export baselines, signed launchers and p2 end-to-end installation/update/rollback, Tycho tests in `verify`, product/site content checks, smoke test features/headless and GUI. Verify no Synexia runtime checkout is needed to run installed M3JDK21 and Eclipse SDK.

## Gate 7: ongoing catalogue and evidence maturation

For each edited atom, record comparison category, incumbent vs candidate algorithms, complexity/heap/GC/CPU, exact source/donor rights, adversarial unit/JNI oracle and why selected/rejected. Maintain immutable counterexamples, known duplicate atom clusters (logic hash+SimHash), pass-by-pass evidence and append-only histories. Adapt future files mechanically through recipes instead of repeatedly hand-editing targets.

## Not automatic steps

Do not merge all open PRs blindly. Identify what is master vs feature stack and what old code remains unique; preserve additive supersets and do not rebase/force-push. Do not publish a universal performance claim from isolated benchmark wins. Do not promote unexecuted full E4/Equinox/SWT/p2 tests to green. Do not use mass source copies from LeetCode/HackerRank/GFG without independent rights. Do not alter canonical registries from truncated source readbacks.
