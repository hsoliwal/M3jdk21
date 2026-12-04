# Serial File-by-File Behavioral Atom and Recipe Protocol

**Purpose.** Mechanical, continuously improving transformations across indefinitely many source files. A proof for one file is a proof for that exact admitted file and contract, not authorization to mutate unrelated files or a blanket claim about all observable behavior.

## For each file, in strict sequence

**Pass 0 — Freeze.** Record `repository`, `branch`, immutable `commit`, `path`, `Git blob SHA`, complete UTF-8 SHA-256, module/build topology, Java/JNI visibility, public/protected members, caller graph, existing marks and pending PRs. A partial source read is an error. Preserve a baseline binary/JUnit behavior witness, serialization/symbol/exception class and order as applicable.

**Pass 1 — Atomize.** Identify each semantically cohesive operation: e.g. a ring's index geometry, bitmap admission, copy run, iterator state, comparator selection, native stat page. Build exact atom IDs/logic hashes (with M3AST hints and SimHash only for *nomination*). Preserve source reconstruction and mapping; keep comments/strings/text blocks/regex unmodified unless separately in scope.

**Pass 2 — Patternize and compare.** Classify the problem in `ALGORITHM_CATALOGUE.tsv` (dynamic grow, packed flag, sort/rank, spatial window, lexer/regex, stream, parallel scheduling, JNI stat, etc.). Search existing M3JDK21 & canonical Synexia owners before external donors. Record asymptotics, allocations/peak residency, error/exception surface, invalidation costs, source/donor legal rights; LeetCode/HackerRank/GFG guide problem taxonomy and adversarial cases, not source copying.

**Pass 3 — Master canonical recipe.** Add or improve an existing Maven/OpenRewrite class-backed source-sealed recipe. Own targets as path/prehash/posthash/absent-before rows, complete source templates, change-notice/LICENSE. Run adversarial JUnit fixtures trivial→pathological; exact diff, compiler and independent differential; reject stale sources and absent required modules. Check no-change fixed point and deterministic replay across trial schedules/worker widths with serial mutation per file.

**Pass 4 — Materialize into original M3JDK21 file.** Do not import another framework. Keep one owning array hierarchy, indexes, flags and native entrypoints. If contracts conflict, refuse or request explicit API review rather than silently change observable effects. Stage new files and data arrays completely before publishing a partially valid owner. Only source-sealed and license-qualified postimages may be committed.

**Pass 5 — Qualification ladder.** Verify exact readback, diff and API signature → lint/format/checkstyle → javac/JDT/HotSpot compilation → JUnit/jtreg/JCK → JNI with `-Xcheck:jni`, OS-native test → SWT/JFace/Equinox/Tycho where relevant → throughput/heap/GC latency. Keep before/after measurements repeatable and separate cold/warm cases. A test that was never run is `PENDING` rather than successful.

**Pass 6 — Publication.** Canonical recipe PR first; M3JDK21 receiver PR second. Preserve immutable base commits, append-only failure oracles, source provenance and release notes. Reviewable PR may remain draft where gates are missing. No silent merges, no unsafe force push/rebase, and no claim that a parent feature branch merge reached `master` without current-source readback.

## Evidence authority

Original diff and source/hash identity > static compiler/linter checks > executed JUnit/JNI/runtime probes > benchmarks > intuition/LLM. One synthetic old-vs-new algorithm oracle is valuable but **not** equivalent to compiling/testing the actual product class in the installed image. An API change needs separate version and reflection admission even when JIT performance improves.

## Sample behavioral atom record

`owner=jdk.m3.collections.M3ArrayDeque#removeIf`, `shape=ring_masked_stable_compaction`, `input=Object[] values+byte[] states+long[] rejected`, `assertions=one predicate per source occurrence; no write on predicate failure; identical reference/state/selection after commit; same head and epoch`, `candidate=word-scan survivor runs`, `comparison=source scalar O(n) copies vs System.arraycopy O(r) spans + bitmap O(n/64) control`, `JNI=unchanged`, `oracle=physical-ring differential`, `product=M3JDK21 #3440`, `canonical=Synexia #19235`, `status=merged source, full installed image pending`.

## Third-party sources

When donor material is under GPL/EPL/Apache/MIT/BSD, preserve declared original licenses and notices, check compatibility **at the destination file/module** and avoid copying editorial code from challenge sites without rights. GitHub provenance needs exact commit/path/hash—not a vague repo name. A contest solution is only a research clue until independently licensed and tested.
