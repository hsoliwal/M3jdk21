<!-- SPDX-License-Identifier: Apache-2.0 -->
# Start here: M3 and MOP in one page (owner, 2026-12-20)
<!-- MOP-SIMPLE-CORE-PREAMBLE-2026-12-20-1 -->
<!-- MOP-ONE-SCOPE-PER-LLM-PASS-2026-12-20-1 -->
<!-- MOP-STUB-LOG-FILL-2026-12-20-1 -->
<!-- MOP-LOCAL-CHROME-LLM-2026-12-20-1 -->
<!-- MOP-EASE-RECORD-2026-12-20-1 -->

Everything else in this file is detail. **Consolidation is priority #1:** Before new feature work, reconcile and verify existing work in the affected scope against its canonical owner; prioritize fixes that unblock this. Preserve the compatible additive superset, record what is verified or on hold, and keep all existing acceptance gates. The work itself is one loop:
Everything else in this file is detail. **LDD (SYNEXIA-LDD-PROGRESSIVE-SCAFFOLDING-1):** Start from a chat prompt or TODO as a candidate, not an approved contract. Seal the public contract and scope, scaffold top-down (repository → project → module → package → file → class → method; inventory imports and caller/callee edges), and log each down/up review handoff and bounded observed behavior. Atomize and patternize only when behavior, effects and public interfaces are preserved. Fold code and docs upward after independent diff, lint, compile, tests and runtime checks; missing evidence stays NOT_RUN. Keep raw logs and exact source pins; MOP/M3 and CPULLM summaries are navigation only. No stub, summary, unchecked dependency or model output can approve promotion. This applies to repository, nested project and agent guidance without overriding stricter rules. The work itself is one loop:
**Design roles:** inventory contracts/interfaces, shared abstract behavior and concrete implementations as needed; preserve contracts, no empty hierarchy. **SDK >> JDK:** integrated, verified backward-compatible complete JDK superset. See full rules below.

Everything else in this file is detail. The work itself is one loop:

1. **Pick one unit:** a file, package, module, project or recipe, at a pinned revision. One LLM
   pass works on one unit and never edits a file outside it.
2. **Pack it:** the unit's bytes and hashes, its parent's public contract, the rules that apply,
   the gates, and earlier evidence for the same input.
3. **Run one pass:** an existing recipe first, the local Chrome model next, a larger model only for
   what is left. A model answer is only a candidate; the gates decide. New code and refactoring: a
   recipe scaffolds stubs that log every call and state WHAT the method does, HOW, WHY, IN, OUT,
   EFFECTS, COST and EXAMPLES; a driver runs them; each body is synthesized from that description
   and its logged examples, one method per pass, and enters the source only through a recipe.
4. **Gate it:** a gate that did not run, for any reason (not configured, skipped, no runner), has
   the result NOT_RUN: never FAIL, never PASS. Other results are PASS or FAIL. Run diff, lint,
   compile, tests, runtime, in that order, never failing fast (Maven `-fae`).
5. **Record it:** if this input and pass were already recorded, reuse that result instead of
   rerunning; otherwise keep the new one. Summarize a log cheapest first: compiler codes first,
   then CAESAR goal classes, regex rules, Luhn ranking, and a model last.
6. **Widen** to the parent unit only when every child passed.

Recipes do two things to the code they read: they atomize it and patternize it. The same hand edit
in more than two units becomes a recipe. A recipe bug is fixed in the recipe, with a JUnit that
fails before the fix and passes after; the fixed recipe then runs on every copy of the bug, and a
second run on its own output changes nothing.
Agents: one session commits; each helper prepares one unit's candidate and never commits. Model
sessions and worker threads come from the measured CPU, RAM, GPU and VRAM, never a fixed number.
Kept easy on purpose: each way M3 was made easy for LLMs is recorded with its reason. Add to it;
never remove without the owner's dated decision. This page stays first and under 40 lines.

Full rules: owner invariants SYNEXIA-MOP-SIMPLE-CORE-1, SYNEXIA-MOP-ONE-SCOPE-PER-LLM-PASS-1,
SYNEXIA-MOP-STUB-LOG-FILL-1 and SYNEXIA-MOP-LOCAL-CHROME-LLM-1, kept with `tools/mop/mop.py` in the
owner's private Synexia workspace. This repository's own rules, licences and history stay in force;
never rebase or force-push the default branch; licensing is the owner's call. Policy record only:
not evidence that any code here has been processed or verified.


SYNEXIA-LDD-1/M3-FAQDD: reuse first; log first divergence; red/green; stub gaps. Source-bound FAQs.
Read AGENTS.md: M3-DCD-LDD-1/SYNEXIA-LDD-1; reuse first; log first divergence; red/green; stub gaps.
## Owner invariant — Interface / abstract base / concrete implementation (2026-12-27)

<!-- MOP-CONTRACT-BASE-CONCRETE-2026-12-27-1 -->
For every new or changed software unit, identify and document the **contract/interface**, the justified reusable implementation/**abstract base**, and the **concrete implementation**, in that scaffolding order. Reuse existing owners; separate declarations are required only as necessary. Record every role's status and reason, including reuse, lawful composition, or explicit inapplicable/refused cases. Do not manufacture empty interfaces, abstract classes or wrappers. Use actual language equivalents; preserve existing superclass/finality, API/ABI, observable behavior, dispatch, reflection, serialization, native and resource contracts.

Apply LDD and the existing Synexia atomization/patternization, recipe-first and independent ordered gates; give each MOP pass a single contract-sealed implementation slot and retain typed unresolved roles. Canonical policy: SYNEXIA-UNIVERSAL-API-ATOM-PATTERN-EVOLUTION-1, owner addendum 2026-12-27 ([canonical policy PR](https://github.com/hsoliwal/com.synexia/pull/21622)). The existing M3InterfaceAbstractBaseRecipe and class/API evolution owners remain in Synexia; no new receiver-side recipe or tooling. This policy pointer is not evidence that existing source has been inventoried, transformed or qualified. Merge only after the canonical policy is admitted and repository-specific gates are met.

## Priority 0 — M3Scale mechanical build-failure admission (2026-12-06; existing canon, not a new authority)

The [locked M3Scale v3.3 system anchor](https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/M3Scale.txt) already requires **BLLSE** (Build/Lint Log Signal Extraction), **PSE** (Patch Structure Extraction), **CCPS** (Commit Chain Patch Signal Extraction), **LSEM/LLDCIM** (source/leaf localization), and **TOT** (diff -> linter -> compile -> configured tests -> required runtime). These rules are also present in the original v3.0 witness. This section makes their use discoverable at the product agent entry point; it does not copy/rewrite the locked canon or supersede the stricter MOP, clean-output, licensing, full-history or release gates below.

Before claiming an M3JDK21 build/test/CI error fixed, proposing a source repair or approving a receiving PR:

1. **Identify the exact run**: record repository/HEAD and tree, target source/blob hashes, workflow/job/step, toolchain, environment, command, log provenance and available complete log scope. A log excerpt or historical CI result cannot certify the current HEAD.
2. **Run BLLSE before diagnosis**: extract distinct, bounded compiler/linter/jtreg/JUnit/JNI/build errors and first actionable failure sites, suppressing repeated transport/progress noise **without discarding source lines**. Generic `Process completed with exit code N` is a downstream symptom, not a root cause. Multiple independent failures remain separate candidates. Report any unavailable logs as `NOT_RUN`/`UNKNOWN`.
   **LSEM Unix-first tools are mandatory for the mechanical first pass:** use bounded, non-mutating regular-expression scans with `rg`/`grep`/`git grep`; extract surrounding lines and stable fields with `sed`/`awk`/`cut`; correlate and count with `sort`/`uniq`/`wc`, and enumerate exact paths with `find` where appropriate. For patch and ancestry evidence use `git diff`, `git show`, `git log` and `git blame`. Preserve raw build logs, first-occurrence locations, exact source paths and all independent diagnostics; ANSI/timestamp stripping and regex grouping may alter only **derived views**, never the evidence bytes. Bind the locale, input order, regex version and shell pipeline exit status; a zero-match query is not a green build. Quoted paths and bounded scans are required. On Windows, prefer compatible installed Unix tooling when available, or equivalent native read-only commands with recorded behavior. Regex/grep findings are diagnostic signals—not AST, compiler, test, ABI, or semantic equivalence proof.
3. **Run PSE and CCPS before edits**: inspect the relevant patch, all applicable merge parents, earlier commits, renamed/deleted paths, PRs and source blobs. Detect potential lost or superseded code; never infer delivered functionality from PR merge status, a title, a matching hash or an abbreviated ancestry scan. Record bounded history coverage explicitly.
4. **CPU-first leaf repair**: classify the diagnostic (`SOURCE_OR_RECEIPT_DRIFT`, `COMPILATION`, `TEST_ASSERTION`, `RUNTIME_OR_JNI`, `BUILD_INFRASTRUCTURE`, or `UNRESOLVED`); link it to the exact owner and affected reverse-consumer contracts. Use an **existing** deterministic, source-sealed Synexia recipe where recognized. An LLM may suggest only a bounded candidate for typed unresolved residue and may not certify or self-promote its proposal.
5. **Fail closed**: preserve exact Java 21 source/binary/API/overload/reflection/serialization/behavior and native lifecycle contracts. Keep the original BLLSE/PSE/CCPS observations and recipe execution evidence in Synexia; this clean product may receive only independently qualified postimages, product-native tests and permitted data-only references. Do not modify/disable failure checks, tests, gate order or historical features to manufacture PASS.
6. **Run TOT against the actual changed source**: diff -> linter/static -> compile -> configured tests -> required runtime/JNI/jtreg and release-admission gates where applicable. Capture executed commands, exit codes, exact source identity and receipts; mark each `PASS`, `FAIL`, `HOLD` or `NOT_RUN` truthfully. Do not publish or claim a qualified JDK image until all existing mandatory gates pass.

An agent instruction is **not** an executable enforcement gate. If the independent host/verifier or complete proof is absent, the work stays candidate-only / `HOLD`; it cannot become accepted merely because an LLM states that these steps were followed.

## Priority 0 — MOP SDK canonical source and product-receiver rule (2026-11-21)

Follow exactly one canonical Synexia MOP SDK rule: [SYNEXIA-MOP-SDK-CORE-INVARIANTS-1](https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/invariants/SYNEXIA-MOP-SDK-CORE-INVARIANTS-1.md), beneath the locked M3Scale v3.3 system authority. Its [source and 13-to-25 axiom crosswalk](https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/invariants/SYNEXIA-MOP-SDK-AUTHORITY-20261121.md) retains lattice, unknown-pattern, semantic-algebra and dependency-closure supplements; the product-native documents `doc/mop-sdk-core-invariants.md`, `doc/m3sdk-mop-core-invariants.md` and `AGENT.md` remain compatible guidance, not alternative recipe or promotion owners. All later MOP paragraphs in this file remain mandatory details of this same Priority-0 contract despite having non-priority headings; existing clean-product, JDK API/ABI, rights, history and target-native proof constraints retain full force. A Git merge or source hash does not certify unexecuted behavior or full product readiness.

Before generating or changing code, follow [MOP SDK core invariants](doc/mop-sdk-core-invariants.md): top-down repository -> project -> module -> package -> file -> declarations/atoms inventory and contract freeze; bottom-up atom -> file -> package/interface -> module -> project -> system patternization with dependency-closed, proof-gated promotion. Model each file as documented meaningful private/static/instance atoms composed by higher methods where semantically safe; explicitly record NO_SAFE_EXTRACTION when necessary. Independent sealed files may be prepared concurrently, but each file has one writer and serial verified refinement. Preserve JDK/HotSpot/JNI public interfaces, effects, behavior, native lifecycle, existing owners, original rights and qualified additive history. The M3JDK21 product receives only source-sealed, executed Synexia recipe postimages and target-native tests; no recipe or memory store is copied here. No source, API, optimality or runtime claim may be promoted from documentation or unrun tests alone.


**FLLDCIM agent handoff scaffold:** Before asking an agent to continue any M3JDK21 source fix, [use the existing MOP SDK's FLLDCIM context/recovery section](doc/mop-sdk-core-invariants.md#flldcim-agent-handoff-and-context-projection-non-executable-scaffold). Preserve a **source-reopenable, minimal context projection**: exact repository/ref/tree/blob and historical coverage; original JDK owner and contract; depth-first parent-to-atom frontier; unresolved typed residue; verified leaf evidence; affected caller/JNI/module closure; and the next bounded proof gate. Reopen omitted or stale source/history instead of reconstructing it from LLM recollection. The returning agent must recompress *only independently verified* leaves upward through the same owner/contract graph, with existing BLLSE/PSE/CCPS, TOT and Synexia recipe gates. **Parallel analysis is allowed; canonical write/promotion is serial.** This is an entry-point pointer to the existing locked M3Scale/MOP rules, not an executable implementation, another canon, or a claimed JDK build pass.

## Owner merge directive — history-complete additive superset (2026-11-18)

For every candidate change, treat earlier verified M3/JDK capabilities and upstream-compatible behavior as a protected subset. Inspect applicable historical commits, branches, tags, PRs, renamed paths, source blobs and tests back to available roots before proposing a merge; a merged PR or ancestry alone is not proof of delivered source. Recover losses via the canonical Synexia source-sealed recipe. Choose the best compatible atoms and add API only with source, binary, reflective and behavioral gates. Keep JDK product code and target tests here; keep history-loss review and its dated last-checked ledger in `hsoliwal/com.synexia`, not this clean-output repository. Preserve OpenJDK and every third-party license/NOTICE; Apache-2.0 for separately original, eligible work does not relicense GPLv2/OpenJDK material. Independently developed algorithms must not copy protected donor code or bypass patents.

# M3JDK21 agent instructions

## Clean output rule (owner directive, 2026-11-14) - read first

This rule overrides any older text in this file, including text that allows
receipts or qualification evidence in this repository.

- This repository is clean output: the JDK in its OpenJDK layout (`src/`, `make/`,
  `test/`, `doc/`). M3 work lives inside the JDK's own modules and classes. It is
  not stamped across folders.
- Do not add new files under `m3/`, in any subfolder: `m3/qualification`,
  `m3/evidence`, `m3/tooling`, `m3/release`, `m3/docs` or any other.
- Do not add any of the following anywhere in this repository. They belong in
  `hsoliwal/com.synexia`, the convergence workspace:
  - qualification bundles;
  - `ADMISSION_DECISION`/`WORK_ORDER` files;
  - evidence, receipts and benchmark tables;
  - donor copies (`*.original`, copied LICENSE/NOTICE files of donors);
  - recipe engines, recipe resources and recipe tests.
- Do not add parallel `M3`-prefixed types, or new `jdk.m3.*` modules or packages,
  where a JDK class already owns the behaviour. Change that JDK class in place.
- A pull request here contains only the product change, plus its tests under
  `test/` (jtreg) or the module's own test layout. Put the proof bundle in the
  paired `com.synexia` pull request and link to it.
- The existing `m3/` tree is being moved out: product code into `src/`, everything
  else into `com.synexia`. Edit existing `m3/` files only where a build needs it.




## MOP SDK compatible atom/pattern details (included in the same Priority-0 rule; 2026-11-18)

For every source-changing JDK/SDK coding task, follow the canonical Synexia MOP SDK invariant linked above, together with the existing file-atom, recipe-first and M3Scale locked rules. MOP means **contract-sealed top-down inventory and atomization** (repository -> project -> module -> package/interface -> file -> fields/methods/native symbols -> behavioral atoms), followed by **bottom-up multipass patternization** (verified atoms -> file -> package/interface and callers -> module -> project -> repository/installed SDK). Every newly affected dependency requires a fresh downward discovery pass before upward promotion.

Independent files may have bounded parallel **candidate preparation** only when their writes/effects are conflict-free; mutation review inside each file and canonical owner promotion remain serial and externally proof-gated. Prefer documented private/private-static implementation atoms and higher-level composition only when language, API, ABI, reflection, stack/effect, JNI/GC, performance and behavior contracts allow them. Never extract helpers solely to satisfy a form. Require actual catalogue patterns, documented contracts, algorithm/data-structure identities, owning Synexia recipes and reproducible qualification; do not let an LLM, pattern label, similarity hash or finite test claim code is inherently optimal. **Only Synexia** owns recipes and their evidence/memory; M3JDK21 receives qualified JDK product postimages and target-native tests. The clean-output, licensing and receiving-order rules above remain controlling.

### Machine-tagged semantic-pattern residue

Every source owner must attempt exact, versioned lookup of **known algorithms and patterns** before any transformation. Classify recognized candidates as `KNOWN_ALGORITHM` or `KNOWN_PATTERN` only when the canonical Synexia catalogue supplies stable identity, typed roles, applicability/contract/effect constraints and relevant proof. Otherwise record `UNKNOWN_ALGORITHM`, `UNKNOWN_PATTERN` or `UNPROVEN_MATCH` in the **private Synexia semantic inventory** with exact revision, symbol/atom, dependencies, effects, provenance, refusal reason and review state; link those facts from valid Javadoc/docstrings or an already supported annotation where safe. Never invent a Java annotation, alter JDK source just to mark an unknown, or treat a hash/LLM label as correctness. Unresolved novelty remains candidate-only until a versioned recognizer, validator, template, independent tests and owner approval establish admissibility. Keep M3JDK21's clean-output rule intact; this AGENTS policy change supplies no runtime implementation or proof. See [merged MOP lattice and preflight PR #18784](https://github.com/hsoliwal/com.synexia/pull/18784).

## Priority 0 — additive best-of-best API superset, full-history merge custody (2026-11-18)

Before any code merge, preserve the accepted upstream plus fork-specific **backward-compatible superset** (public API/ABI, behavior, fixes, native lifecycle, optimizations and applicable test contracts). Compare competing historical branches, tags and PRs and choose the best *proven* algorithm/implementation; never silently overwrite or delete an earlier accepted capability. Review earliest reachable ancestors through all relevant heads, both merge parents, merged/closed/reverted PRs, rename/delete history and regressions; never rebase `develop`. Record in the canonical Synexia last-checked register a pinned ref/head SHA, checked date, scope, oldest ancestry covered, last verified SHA, PR/branch coverage, lost-code findings, and PENDING/PARTIAL/VERIFIED/HOLD. A new HEAD snapshot is **not** a complete history audit. Source changes remain recipe-first and qualified in Synexia; this clean receiving product accepts executed postimages and product-native tests, not recipe copies or evidence crates. Prefer Apache-2.0 for newly authored separable contributions, but retain original OpenJDK/Eclipse/upstream licenses and NOTICE; LLM rewriting of donor code does not erase copyright or license obligations. Canonical policy: [Synexia full-history superset merge](https://github.com/hsoliwal/com.synexia/blob/governance/superset-history-last-checked-20261118/docs/M3-SCALE/invariants/SYNEXIA-ADDITIVE-MERGE-FULL-HISTORY-20261118.md). Initial 236-repo inventory is PENDING, not a certified historical audit.

## Hard boundary: postimages only, never recipes

**Synexia (`hsoliwal/com.synexia`) is the exclusive convergence, Maven/OpenRewrite
recipe-authoring, recipe-storage and recipe-execution workspace.**
Release qualification is not: every mandatory release gate, including the
`M3_MAVEN_CONTROL_REACTOR` receipt, is produced inside `hsoliwal/M3jdk21` from M3JDK21
sources (`execution_evidence.gate_owners` in
[`m3/release/release-contract.json`](m3/release/release-contract.json)).
This public M3JDK21 repository is a **receiver**: it may contain only the actual
executed Java/HotSpot/JNI/native/product postimages, target-authoritative tests,
license/NOTICE material and data-only source/recipe-ID/execution-gate receipts.
No Synexia-owned recipe Java/YAML/descriptor, Maven recipe crate, transformation
template, recipe executor, mastery fixture, copy of a recipe engine or recipe mirror
may be introduced or run in M3JDK21. Recipe improvement-memory events, lesson stores,
indexes and their writers/retrievers also remain exclusively in Synexia; no recipe
or improvement-memory mirror belongs in M3JDK21 or another public product fork.
Conceptual design documentation may describe these mechanisms, but is not an
executable recipe, memory store or permission to install either downstream.

Any new change must be re-created by improving and executing the named recipe in
Synexia against the exact pinned M3JDK21 preimage, followed by verified postimage
transfer, JDK/API/ABI/JNI/jtreg/runtime gates and a receiving PR. Existing
`m3/recipes/`, `.m3/openrewrite-recipes/`, `.m3/task-crates/` and similar recipe
copies on historical M3JDK21 branches are **migration residue, not permission**:
inventory them, seal exact content and dependencies in Synexia, then migrate with
a separate reviewed content-preserving cleanup. Do not delete historical source
before verifying its Synexia owner and affected callers. No new recipe assets are
admitted to the public target during migration.


## M3JDK21 is the SDK product, not "M3 + JDK"

**Do not implement or describe M3 as an overlay over an otherwise unchanged JDK.**
M3JDK21 is one integrated Java/HotSpot/JNI SDK and the product authority for
all admitted runtime capabilities. Public Java SE classes retain their actual
`java.util`, `java.lang` and `java.util.concurrent` names and exact JDK
contracts; M3 names identify the owning array/index/mask implementation atoms.
New non-JDK capabilities must ship as M3JDK21-owned modules/APIs with verified
module/package/installed-image evidence, not as a mandatory Synexia runtime.

The five collection compatibility families are **JDK, Guava, Eclipse Collections,
Apache Commons Collections and Spring Framework**. Each retains its correct
provider interface names and distinct null, equality, ordering, cardinality,
backed-view, concurrency, serialization and mutation contracts. Converge their
validated algorithms on the **existing** M3 dynamic Object[]/primitive array,
integer offset/physical-slot, bitmap/mask, generation and index owners; do not
invent another retained per-entry Node/Entry/Cell store. API-required Entry or
other objects may be projected at the API boundary while preserving observable
JDK/vendor semantics and stable ownership.

A copied upstream source tree, renamed Java package, Maven module, optional
interop adapter, source catalogue or green finite oracle is **not** completed
runtime integration. Qualify source-built JDK/module packaging, public ABI,
all affected behavioral contracts, ownership and GC/JNI, mutation/version
invalidations, comparative CPU/heap/native memory and installed-image execution.
Keep the canonical Synexia Maven/OpenRewrite recipe, exact before/after
source seals, tests and donor attribution first. Fix/regenerate the recipe;
never manually patch its product output. Reuse existing array/mask owners and
the existing checked bulk-JNI selectors before creating native symbols.
Preserve append-only Synexia develop and the String -> arrays -> collections
admission order. Do not declare any of the five libraries fully implemented
without completed per-contract integration evidence.

Read and follow the existing [porting and naming invariant](m3/docs/m3jdk21-porting-invariant.md)
and [naming/migration map](m3/docs/name-mapping.json) before M3 source work. They remain the target
policy authorities; this file makes the existing invariant discoverable to repository agents.


**Naming, formatting, and implementation promotion:** use the [M3JDK21 naming admission
workflow](m3/docs/m3jdk21-naming-admission-workflow.md) when a donor candidate becomes an existing
JDK class implementation, an M3 internal helper changes class/package/method spelling, or an
authoring agent formats or relocates Java sources. Record the stable capability ID in the existing
`m3/docs/name-mapping.json`; preserve the public JDK class name, constructors and ABI, and keep
M3 helpers internal. The canonical Java21 Maven/OpenRewrite naming admission and its synthetic
fixed-point/refusal proof live only in Synexia. A candidate may enter target code only after a
distinct source-sealed recipe and the actual target compiler, runtime, JNI/GC and performance gates.
A naming preflight PASS is not a JDK backend promotion.

Synexia (`hsoliwal/com.synexia`) exclusively owns authoring, execution and storage of recipes,
mastery fixtures, source seals and convergence evidence. M3JDK21 owns only the receiving
Java/HotSpot/JNI postimages and its independent target acceptance. The target stores data-only
receipt references to Synexia revision, recipe ID, execution and gate roots; no target-local
recipe runner, recipe project or compatibility mirror may remain after migration.
Return every transformation correction to Synexia, then receive its newly executed result.

Eligible, generated Synexia postimage source may be received under its applicable license,
with exact execution evidence, NOTICE, attribution and change notices. A recipe's permissive
license does not authorize storing or executing that recipe in the public product.
Recipe source, fixtures, catalogues, task crates and runners remain exclusively in Synexia. Preserve OpenJDK and other upstream licenses per file/payload; the recipe license does
not relicense generated target code or embedded donors. Do not introduce a Synexia runtime service
or Maven/package dependency into Java/HotSpot/JNI to borrow its source.

M3Index-family ownership is additionally pinned by the Synexia invariant
`docs/M3-SCALE/invariants/SYNEXIA-M3JDK21-CANONICAL-OWNERSHIP-1.md` in the donor repository.
Within this target, `m3/m3-import/m3index-family-receiver.tsv` is receiver evidence only:
`M3Index/MIndex`, IndexString, AST/compiler, data structures, precompute API, DB and reusable
recipes continue to evolve canonically in Synexia. Recipes and their improvement
memory are authored, stored and executed exclusively in Synexia. Any retained material under
`m3/vendor/synexia/` must satisfy the postimage-only receiving boundary above;
its path or exact provenance does not authorize recipe or improvement-memory copies.
Historical recipe assets remain migration residue subject to the reviewed,
content-preserving cleanup described above. OpenJDK runtime integration remains
M3JDK21-owned.

Preserve public JDK contracts and use the existing target owners and naming map. Qualify exact
source/target preimages and postimages with compiler/behavior, recipe fixed-point/refusal and
applicable jtreg/native/runtime gates. Resource-sensitive changes require CPU, retained-heap and
native/process-memory evidence. Do not equate a finite donor pass or merge ancestry with complete
target delivery; retain pending gates and partial coverage explicitly.


## MOP SDK additional composition and proof detail (included in the same Priority-0 rule)

MOP requires top-down `repository -> project -> module -> package
-> file -> interface/type -> fields/methods -> semantic atom` and
bottom-up `verified atom -> file -> package -> interface/API
-> module -> project -> SDK/system`. Prefer documented private
static/instance atoms and thin composed methods behind **unchanged
public APIs**, unless original effects, exceptions, JNI/JMM,
synchronization or resource ownership forbid the extraction.
Independent files may prepare in parallel using deterministic
shards; each file has exactly one serial writer and only
verified candidates advance canonical truth.

Agents must consult the actual code, inline semantic docs,
existing Synexia source-bound pattern and earlier history.
A shorter method or matching hash is not correctness proof,
and no agent may assert globally optimal code without a
defined search space and independent evidence.
Use existing private Synexia Atomizer, Patternizer,
Maven/OpenRewrite recipe and L0-L5 documentation owners.
Read [M3SDK MOP core rule](doc/m3sdk-mop-core-invariants.md);
the live Synexia `M3Scale.txt` v3.3 Locked Canon remains
unchanged by this product policy.

## Full Synexia lineage is mandatory

Read `m3/compatibility/m3-full-family-pin.tsv`, `m3/docs/m3-full-family-catalogue.json`, and the M3-SYNEXIA-RECEIVER-1 section of the canonical porting invariant before MIndex*/String/AST/precompute work. Also read the current successor snapshot under `m3/synexia-import/current-full-borrow/` and run `m3/compatibility/check_m3_full_borrow_receiver.py`; the successor snapshot adds exact current Synexia family-tree identities but does not supersede historical catalogue evidence or advance any target phase. The pinned Synexia source catalogue covers4,770namedpaths within13checkedroots and keeps every row unevaluated until exact target evidence exists. Carry the whole canonical String/data-structure/AST/static-regex lineage forward; representative tables or the literal replacement atom do not prove full receiving parity. Preserve Apache-2.0 Synexia first-party attribution, `Copyright 2026 Hitesh Soliwal and contributors`, and per-file third-party/OpenJDK licensing.

Repository policy distinguishes the copyrighted first-party work from abstract ideas: Synexia-original implementation/source, recipes, tests, fixtures, original expressive design documentation, manifests/schemas and original generated configuration retain `Copyright 2026 Hitesh Soliwal and contributors` and Apache-2.0; abstract ideas/algorithms/concepts/methods are not relabeled as copyrighted source expression. Third-party/OpenJDK rights remain unchanged.

## Remember the ordered M3JDK21 receiving invariant

**String -> arrays -> collections -> AST/compiler -> remaining families.** Read `m3/docs/m3jdk21-porting-invariant.md`
and its existing machine plan before each continuation. String qualification is the active stage;
no phase advances from a donor test, catalogue count, copied snapshot or merge alone. Preserve
public JDK contracts, one canonical payload owner, original copyright/Apache-2.0 expression and
per-file OpenJDK/third-party rights. Implement each change through the Synexia-owned recipe and
record target evidence or an explicit pending/excluded disposition. Repository policy, not chat
memory, carries this invariant into every later task.

## Recipe-owned improvement memory is mandatory

Follow [SYNEXIA-MOP-RECIPE-MEMORY-1](m3/docs/mop-recipe-improvement-memory.md) whenever an LLM,
coding agent or developer corrects a recipe. **Atomize -> Patternize -> Annotate -> Document**
each correction: identify the contract-bearing atom, reusable pattern and applicability, structured
annotations, and human-readable explanation. Record the triggering failure, correction, rationale,
applicability, before/after source seals, regression fixture and actual verification outcome in
append-only memory owned by the canonical recipe. Record failed or unverified attempts without
promoting them as qualified improvements. Read applicable prior lessons before the next change;
chat-only recollection is not sufficient. Author, execute and retain the recipe and its
improvement memory only in the Synexia convergence workspace. M3JDK21 and other public
product forks receive executed results and data-only provenance/target acceptance evidence,
not recipe sources, execution machinery, memory events, lesson stores or mirrors.
Link exact Synexia recipe/event identities without copying the recipe or its memory.
Memory is evidence, not authorization; it cannot override repository policies, licenses or gates.
This specification establishes an agent workflow contract, not a claim that an automatic memory
writer, verifier or runtime implementation has already shipped.

Design rationale and the proposed Java interface are in the
[MOP technical paper](m3/papers/MOP_RECIPE_OWNED_IMPROVEMENT_MEMORY.md).

## Public JDK naming and formatting: required pre-edit map lookup

Before formatting, renaming, moving or replacing any M3/JDK implementation,
read [M3JDK21 name and package contract](m3/docs/M3JDK21_NAME_AND_PACKAGE_CONTRACT.md)
and resolve the exact `m3/docs/name-mapping.json` `migration.records[].id`.
Use only the canonical Synexia Maven/OpenRewrite recipe, source-pinned staged
transformations and exact target receiving tests; never treat a faster isolated
M3 class as permission to rename a public JDK type. Public JDK class names
remain `String`, `Class`, `HashMap`, `Pattern`, etc.; their selected
implementations are incorporated **inside the original JDK owners**, with
internal M3 helpers retained wherever their contracts require them.

Run `python3 m3/tooling/name-contract/check.py` before proposing changes.
It is a candidate/queue gate, **not** installed-JDK runtime admission.


## Directional JDK superset and cross-language expansion

M3JDK21 is a one-way Java 21 compatibility superset: required Java 21 programs,
APIs and runtime behavior must continue to work in M3JDK21, while M3-only
extensions need not compile or run on stock JDK 21. Treat new language, compiler,
VM and primitive/value features as separately specified, proof-gated M3 candidates,
preserving Java 21 source/binary/runtime contracts and existing receiving gates.
Borrow suitable cross-language ideas and lawfully reusable implementations through
canonical Synexia recipes with provenance, licensing and target tests. Fix
demonstrated defects in the existing owner/recipe first, retain regressions and
previously proven capabilities, and never infer M3-extension rejection solely
from stock-JDK inexpressibility or a Java 21 backport rejection.

## Enduring Apache-2.0-only JDK destination

**SDK >> JDK whole-product invariant.** M3JDK21 is the
integrated product; its long-term Apache-2.0-only SDK is intended
to be a **verified backward-compatible superset of the complete
JDK**, not only a faster JDK or a library overlay. Deterministically
inventory, atomize and patternize every JDK/SDK owner (Java,
HotSpot/VM/JIT/GC, compiler, JMOD/tools, native OS/JNI, desktop,
build, tests and packaging), with explicit unqualified coverage.
Compare best algorithms from all JDK donors, `com.synexia` and
qualified private repositories while preserving private rights
and existing JDK names, interfaces and behavior. Reuse Synexia's
canonical hashes, CAS and Maven/OpenRewrite recipes; never add
parallel owners or skip compiler, runtime and licensing proof.
The strict Apache-2.0 distribution remains a separate unfinished
release track.

The standing destination is a genuinely **Apache-2.0-only M3JDK SDK**,
with Apache Harmony and other lawful JDK implementations evaluated
per file and atom. The current OpenJDK-derived JDK is not Apache-only.
Read the [Apache-only convergence roadmap](doc/apache-only-jdk-convergence.md)
before donor and naming changes. Preserve source rights, existing JDK
public names, Java 21 behavior and the String -> arrays -> collections ->
compiler admission sequence. Do not infer the owners or meaning of
JMO/Flex/Flexi atoms without an exact source/contract inventory. This
roadmap authorizes neither source copying nor a skipped Synexia recipe,
JDK build, runtime or licensing gate.

## Compatible defaults, overloads and abstract classes

Follow [compatible API evolution](doc/api-evolution.md) for API additions. Use
useful interface defaults and delegating overloads, and concrete fallbacks in
existing abstract classes. New skeletal bases are optional; preserve direct
implementations and established superclass choices. Do not impose new abstract
obligations on existing concrete providers. Preserve existing descriptors,
virtual hooks, validation owners, callback order and specified behavior.

Check old binary execution, unchanged-source recompilation and behavioral
equivalence separately. Check null/lambda/method-reference overload selection,
erasure, inherited default conflicts and class-method precedence where relevant.
Include overloaded functional-interface selector calls; a different argument
count can still change method-reference exactness and break existing source.
A Java binary-compatible classification alone is not complete compatibility
evidence. Retain negative fixtures for unsafe additions. Existing ProgressMonitor
and monitored-I/O owners are the implementation examples; no parallel API family
is required. Recipes and proof records remain exclusively in Synexia; product
sources, documentation and target regression tests are received here.

## MOP SDK cross-repository agent read gate (2026-11-18)
<!-- MOP-AGENT-2026-11-18-1 -->
Before any source analysis, refactor, PR, merge, licensing decision, or history checkpoint, also read [AGENT.md](AGENT.md). It governs bidirectional atomization/patternization, documented contract-sealed atoms, additive best-of-best API supersets, complete available-history loss checks, dated last-verified proof, Apache-2.0 eligibility and upstream rights. Existing stronger project-specific and locked-canon constraints remain in force. Installation of this pointer does not establish that a source or historical audit has run.

## M3 source as a documented semantic algebra (2026-11-18)

Before any LLM-assisted change, read
[`M3-MOP-SEMANTIC-ALGEBRA/1`](m3/docs/M3_SEMANTIC_ATOM_ALGEBRA_20261118.md).
Descend repository -> file -> meaningful contract-bound atoms, recognize
catalogued patterns, then recompose and verify affected parent boundaries.
Use the canonical **Synexia-owned Maven/OpenRewrite recipe** and its recorded
correction-memory/algorithm decisions; M3JDK21 receives only source,
tests, accepted contracts and passive provenance/qualification receipts.
File-local mutation is serial even when independent analyses fan out.
Unknown patterns, missing evidence, native/JNI proof and unverified API
changes remain HOLD, never silently PASS. Use the existing
[`M3ImpactFrontier`](m3/tooling/atom-census/contract/M3_IMPACT_FRONTIER_V1.md)
for read-only dependency impact planning; it grants no change authority.


## Superset merge and history-audit rule (2026-11-18)

Read [.github/MERGE_RULE.md](.github/MERGE_RULE.md) before changing an existing implementation or integrating any branch or PR.
Preserve the supported additive API/behavior superset and select implementations by correctness, predictability, measured performance, then elegance.
Audit all reachable history back to every root, all branches/tags and all PR states for lost code or regressions; preserve append-only history.
Record actual UTC coverage and remaining work in [.github/HISTORY_AUDIT.tsv](.github/HISTORY_AUDIT.tsv); policy installation is not a completed source-history audit.
Prefer verified Apache-2.0 sources and independent implementations while preserving all existing third-party rights; LLM rewriting does not remove license obligations.
Detailed private recipe/proof records remain in canonical Synexia; the compact local policy and checkpoint make the rule discoverable here.
<!-- MERGE-SUPERSET-HISTORY-20261118-2 -->

<!-- m3scale-mop-lock:begin -->
## M3Scale protocol for Machine-Oriented Programming

M3Scale is the scaffolding protocol for Machine-Oriented Programming. FLLDCIM is how the machine moves through it. Apply this protocol to source transformations in this repository.

1. Inventory the project, module, package, file and code element. Identify the observable contract before editing. Extract cohesive private atoms where the caller can compose them while preserving results, effects, evaluation order, exceptions and resource ownership.
2. Prepare independent files in parallel from a sealed baseline. Apply passes serially within each file. Give each pass a bound and record its fixed point, refusal or remaining obligation.
3. Resolve dependencies and affected consumers, including same-package calls and relevant runtime bindings. Use normalized logic hashes, structural hashes and SimHash to nominate reuse. Record pattern roles and the evidence for substitution.
4. Before accepting the combined edits, check each consumer assumption against its provider’s declared guarantees. Bind the combined verification result to the exact source revisions and dependency context. Hold changes with stale or incomplete evidence. Use the repository’s existing review and verification gates for publication.

Policy ID `SYNEXIA-MOP-SDK-CORE-INVARIANTS-1`. Canonical clause SHA-256 `9e649643fd9672b47f0536c4df4394f7bf4b25cce39c4513ae2f439527e80a73` at Synexia revision `43223a4d8673a6c9325de94c28685ee19d27f562`. This local instruction records adoption. Verification of a particular transformation requires its own evidence.
<!-- m3scale-mop-lock:end -->

## Priority 0 — M3Scale / Machine-Oriented Programming code-entry invariant (owner-locked 2026-12-06)

Every change that enters this repository follows owner invariant **SYNEXIA-OWNER-LOCK-M3SCALE-MOP-1**, kept in the private Synexia convergence workspace. M3Scale is the scaffolding protocol for Machine-Oriented Programming, and FLLDCIM is how the machine moves through it.

- **Downward:** project → module → package → file → code element. Extract cohesive behavior into private atoms so each upstream method reads as a composition of private and public atoms, and keep its contract unchanged. Cohesion matters more than line count.
- **Across:** independent files may be transformed in parallel. The unit of independence is the **sealed contract**: API/ABI, behavior, exceptions, state, ordering, concurrency, serialization and resources. A change that crosses it is widened to the parent and verified there.
- **Upward:** rebuild dependencies from imports, then resolved symbols, then runtime evidence. Exact, normalized-logic, structural and SimHash fingerprints nominate reuse candidates. They never prove equivalence.
- **Code becomes protocol:** an admitted atom states what it requires, guarantees and can affect, and what evidence makes substitution safe. Unrecognized structure is recorded as typed residue, never guessed.
- **Parallel candidates, serial truth:** workers produce candidates and proofs. Only verified changes advance shared state, through serial admission and merge commits. No model or agent certifies its own output.
- **Verification order:** diff → linter → compile → tests → runtime. Results are recorded literally as PASS, FAIL, HOLD or NOT_RUN.
- **History decides:** inventory history and every PR state before changing an owner, preserve the additive superset, and restore lost code from exact history.

Existing license, provenance, custody and repository-specific rules stay in force. This pointer is a policy record, not evidence that any code has already been transformed or verified.

## Invariants shown by the history (2026-12-18)

These rules were mined from the commits and pull requests up to master b3bde0403bc and this
change. Each rule ends with where it is stated (STATED) or shown by code and fixes (INFERRED),
then the check that enforces it today, or "no check". The full tables, the violations found and
the open questions are kept in the convergence workspace audit record. This list records rules;
it does not show that every rule passes today.

### Owner rules

- Text lives once, as interned OS-mapped byte arrays in the lexicons. A String's `value` is a
  JNI read-only copy of them: `String(M3String)` sets `value = materialize()`. Never build
  `value` outside the lexicon; every String holds its own bytes. (STATED owner 2026-12-18;
  e2b90599b6d made the results of concatenation, `join`, `repeat`, `substring` and the strip
  methods pair their storage with bytes laid out from the operands, and 92615107f32 makes
  them by `String(M3String)` again; M3StringOwnBytesTest, no check yet for where `value` is
  built. Open: constructors that lay out bytes first, such as `String(byte[], byte)`, the
  `Charset` decoders when they decode outside the storage (`String.java:599-604`), the
  deprecated `hibyte` constructor and the late admission of
  `ensureM3()`, keep the private bytes they built and admit a copy of them, so the String's
  `value` and its storage hold the same text but `value` is not copied from the storage)
- `Object.toAdapter` stays and its misspelled twin `Object.toAdpater` is removed, a deliberate
  removal of public API. (STATED owner 2026-12-18, 8443409ef03,
  `doc/m3jdk-invariants.md:58-60`; ObjectToAdpaterLegacyBinaryTest, TypesAddedToJava21)
- Java 21 programs keep working; M3-only additions need not run on stock JDK 21. (STATED this
  file, #3673; jtreg tier1)
- No new packages; the package layout baseline only shrinks. (STATED owner 2026-11-08,
  `doc/m3jdk-invariants.md:21` (#3238); `package_gate.py`, and for a pull request
  `package_gate_delta.py`, which fails for the violations it adds and for any change to the
  frozen baseline (6cce7675b37, #3555))
- The absorbed collections libraries live under `jdk.m3.collections.*`. (STATED owner
  2026-10-24, 91fac174efc with "the owner-approved R2 naming exception", #3138 #3149 #3157;
  fe35ea98841 renamed `com.m3` to `jdk.m3`; no check) See the open questions for the
  upstream-package line.
- Recipes atomize and patternize; they do not change product code. A bug found in the product
  is a defect of the recipe that should have caught it: the atomizer or patternizer that owns
  its shape gets a JUnit case that fails before its repair and passes after, and every copy
  it then finds is repaired. Every atomizer has its own JUnit tests. This holds for every
  repository the owner owns or forked. (STATED owner 2026-12-19: the point of a recipe is to
  atomize and patternize, not to change code; the whole point is fixing the recipes, with
  JUnit tests for every atomizer; these are invariants for the repositories the owner owns or
  forked. The recipes and their JUnit tests live in the convergence workspace. Open: the
  repairs of this pull request were made in the product with
  tests here, and their bug shapes are not yet patternizer rules: window loops with a fixed
  stride, tests that expect Latin-1 without reading `COMPACT_STRINGS`, admission of a live
  array, named temporary files without deletion, and merges that drop a parent's content)
- The recipes are the framework for every invariant: each rule of this section, and each INV
  row of the history record in the convergence workspace, maps by its ID to a recipe check
  with its own JUnit tests, through one registry of invariant, recipe, JUnit test and kind
  (source recipe, history check, build or test check, review only). A rule that no machine
  check can cover is marked review only, with the reason. (STATED owner 2026-12-19: the
  recipe is the invariant framework for all invariants. Open: no rule here is keyed to a
  recipe check yet; the registry and the first four checks, for the bug shapes above, are
  being built in the convergence workspace)
- Builds and checks never fail fast. One pass runs the compiler with every error and warning
  (`-Xmaxerrs`, `-Xmaxwarns`, `-Xlint:all`), every linter, API differ and static check that is
  available offline, and every test: Maven with `--fail-at-end`, jtreg and JUnit reporting
  all their failures. All the errors are then fixed together and the build runs once more.
  Logs are read through regex error keys and ranked summaries, with the names of projects,
  modules and files as the first signal, not read raw. One checked example fix for each error
  key is the template for the rest. A check that did not run is NOT_RUN, never a pass. The
  build logs of every project go through one build-log analyzer in the convergence
  workspace, modelled on CAESAR (github.com/alexscheitlin/caesar, MIT, d985691e449): a
  Maven build-log parser, a goal-log parser, a classifier of goals and an error model.
  (STATED owner 2026-12-19: maximum Maven plugins, linters, differs, Sonar and full compile,
  not fail fast, regex accelerators, Luhn-like summarizers, scaffolding from examples; CAESAR
  should be the invariant across all projects, and more such tools should be found. Open:
  CAESAR is not absorbed yet; Sonar, revapi, PIT and the SpotBugs engine are not available
  offline there)

### Java 21 API compatibility

- Types and members added to Java 21 classes go in javac's Resolve lists. (STATED 645a71bc3be;
  TypesAddedToJava21)
- That includes an override that a Java 21 class declares of an added default method, and a
  class that must override every public method of its Java 21 parent overrides the added ones
  too. 4c6e25e1077 gave Hashtable, Vector and the copy-on-write collections overrides of the
  monitored bulk calls without Resolve entries, and Properties did not override them; a type
  name with a digit in the Resolve lists must also be an exception in CheckResourceKeys.
  2a3dc3187f4 and 51539108b4c repair them. (INFERRED 2a3dc3187f4, 51539108b4c;
  TypesAddedToJava21, CheckResourceKeys, CheckOverrides and MonitoredBulkCalls, which run in
  the langtools and jdk tier1 jobs only)
- An overload added to a Java 21 method gets its own name, so method references stay exact.
  (STATED 727a67c6d3d, #3584; M3StringMethodRefExactnessCompat for String,
  M3MethodRefExactnessCompat for six functional interfaces)
- A Serializable Java 21 class that gains members keeps its JDK 21 serialVersionUID and its
  serialized fields. (STATED 3167b3c3bea for the UID, INFERRED for the fields from its "The
  serialized fields are the same"; SerialVersionTest, 13 classes)
- Interfaces gain default methods only. (STATED `doc/m3jdk-invariants.md`; no check here)
- Accepted API is not renamed as a release cleanup. (STATED `doc/m3jdk-invariants.md:57-58`;
  review only. The alias `Object.toAdpater(Class)` was removed by the owner's decision of
  2026-12-18, :59-60)
- A pull request lists its new public members; no public `M3*` types under java or javax.
  (STATED `doc/m3jdk-invariants.md`, 2e1559904b1; `check_public_names.py`, names and paths)
- A new module exports nothing until its API is admitted; internal packages use qualified
  exports. (STATED 4cc4c4b58b2, INFERRED from its qualified export for the second half;
  M3CanonicalApiBoundaryTest)
- Changed lines of M3-owned Java: at most 100 columns and no tabs. A new method name has at most
  6 words and 40 characters, a new type name at most 7 words and 48 characters, and a
  `static final` field other than the serial fields is named as a constant (`UPPER_CASE`).
  (STATED 91a3aeb2f48, `NameQuality.java:15-18` and `JdkStandardPlugin.java:62,220-228,273-281` in
  `m3/compiler/jdk-standard`; ChangedNameGate, M3-owned files only)
- java.base state that only a rare path uses, such as the exception for rejected text or byte
  array views, lives in a nested holder class, so a common call loads no class that JDK 21
  does not load there. (INFERRED b5e42c70218; bug8234913, AcceptedTextLoads, which
  b5e42c70218 adds and which already fails on master b3bde0403bc: the initializer of
  `M3FastDoubleSwar` from d51b01e296e builds four byte array views, and b5e42c70218 moves
  them into the holder `ByteViews`)
- A fork class that a JDK 21 method reaches makes no parser or other state in its class
  initializer, and when such a class failed to initialize the JDK's own code decides: a
  StackOverflowError in a first call must not leave the method throwing NoClassDefFoundError
  for the rest of the VM. Classes that common String methods need are initialized in
  `System.initPhase3`, as 5b61d81d8d6 does for `String$RegexMemo`, which a2fe4d96a7f added.
  (STATED 4d90a284628, fa0efda9c17, 43dc1755c1d; StringAfterStackOverflow,
  ParseAfterStackOverflow; no check for other fork classes)
- A change to the virtual methods of `Object` changes `Object_vtable_size` in HotSpot's
  `classLoader.cpp` in the same commit. (STATED 8443409ef03; ObjectVtableInventoryTest)
- A fast path of a JDK method keeps Java 21 behaviour: no new exception, never stricter than
  the JDK, user callbacks in stock order. (STATED #2703, "no new exceptions, never stricter
  than the JDK"; the tests of each path)
- A fast path that relies on how a class behaves applies to that exact class only; a subclass
  gets the general path. (INFERRED 95be18525d2 of #3673 for `DefaultComboBoxModel`, STATED
  7cddf96da15 for `HashMap`; c5dcbb63c02 gives the general path only to a subclass outside
  the package; no check)
- A backport from a later JDK keeps the specified Java 21 behaviour, or it is taken out or
  listed as an incompatibility in the release notes. A backported file is taken at its final
  GA state. (STATED #3673, which took JDK-8325730 out because Java 21 promises a new `String`,
  7cddf96da15, and #793, "The final GA donor wins"; no check)
- A backport is compared with the JDK 21 code it replaces as well as with the upstream
  commit, and keeps every check, platform case and fast path of that code. JDK-8310902 lost
  the overlap check of `transferTo` from a file channel to itself (12449cd4882) and its
  sendfile path to pipes (a45e8db422e); JDK-8307858 kept macOS, added iOS and lost AIX
  (a84eeb3899b); the JEP 458 launcher lost two Java 21 main-method checks (e736c9042ee).
  (STATED in each; the tests of each repair; other backports not checked)
- A member added to a Java 21 class does not take the name of a popular Kotlin, Groovy or
  Scala extension of that class, unless it behaves the same or is listed as a Java 21
  incompatibility: such a member can take over calls that resolve to the extension today.
  (INFERRED from agent comments on #3254 and #3350; no check; open: `String.capitalize()` and
  `uncapitalize()`, `String.java:8725,8743`, added by 8a9f925f28f, an owner question)
- Names, keywords and commands are case-converted with `Locale.ROOT`, never by the rules of
  the default locale, and tests read output in a fixed locale. (INFERRED 45427228ef6,
  4b17d2df9d9; 36d86191758 and fc58994ea2a repaired the 12 `args[0].toLowerCase()` calls in
  `jdk.internal.m3.collections` and `IPointer.parse`, with OpsCommandLocaleTest and
  PointerTextLocaleTest; no shared check; open: the absorbed OpenNLP code in `jdk.m3.search`
  keeps its upstream default-locale calls, such as `TrainingParameters.java:566-572`, under
  the open question on upstream behaviour)

### String

- A String is a composite of M3Strings; flat arrays are shadows, never owners. (STATED HANDOVER
  I2; no check)
- M3String has two fields: owner and packed coordinate. The pool keeps text only in mapped
  lexicons, weak native atoms and the fixed `long[]` pages of short immediate words. (STATED
  #1536, `M3StringPool.java:129`; `check-m3string-invariants.py`)
- Admission order is lexicon, immediate, native atom; a refusal returns null and the String
  stays flat. (INFERRED from `M3StringPool.internCodePoints`, `M3StringPool.java:195-289`,
  its sibling intern methods and `String.maybeAdmit`; no check)
- M3LEX001 v2 records are contiguous and their dimensions are bounded before use. (STATED #3403
  #3638; the V2 reader tests)
- `value` holds the text from construction in the canonical coder, and `coder()` is value's.
  (STATED 3d382da0639, 085dc06fa25; StringLayoutInvariantTest)
- A Latin-1 coder proves content; a UTF-16 coder never does. (STATED HANDOVER 4b; no check)
- Reads and compares use `value`. Facts and hashes only prove absence, in O(1); an exact compare
  decides. Every facts field is a monoid with a seam rule. (STATED 2bef6c5e77a, HANDOVER I4;
  M3StringValue*Test, M3StringFactsCompositionTest)
- `chValue` is lazy, filled once by a compare-and-set from null, and never handed to Java
  code. It and all precompute are derived, never a second spelling store, and no String keeps
  a permanent secondary store. (STATED
  f3a24409b0b, #3597, #1552; StringConstCharsOnceTest, M3StringPositionInvariant6Test)
- GetStringCritical pins `chValue` and deduplication may swap it; do not "repair" that.
  (STATED #3597; not verified)
- The regex trigram gate serves `find()` only, never `matches()` or `lookingAt()`, and fails
  open when out of memory. (STATED
  `m3/runtime-integration/check-m3string-invariants.py:763-765,790-793`, 60e681a0006;
  that checker, which fails 22 of its rules at master b3bde0403bc already)
- M3 storage exists only with `-XX:+UseM3StringStorage`. (STATED HANDOVER 4b; no check)
- M3 storage runs in the interpreter only. The flag sets the interpreted mode, turns off
  `OptimizeStringConcat` and shared spaces, and refuses JVMCI, string deduplication, CDS
  archive operations and Flight Recorder at startup. A test's time limit in M3 mode is set for
  the interpreter, and a slow M3-mode run of an interpreted oracle is the cost of the mode,
  not a regression. (STATED `src/hotspot/share/runtime/arguments.cpp` since 26320a320fe; the
  startup refusals. M3StringCompilerAdmissionTest demands the interpreter)
- With the flag off, `String` keeps no M3 storage: `m3()` tests a constant that HotSpot sets
  as it sets `COMPACT_STRINGS`, so the JIT folds it, and no method admits text to the pool.
  (INFERRED a2e8616163b; M3StringValueReadsTest, StringExpandTabsTest. Some M3 code still
  runs with the flag off, as found on 2026-12-19: `valueOf(char)` reads `M3String.ready`
  (26320a320fe), so `M3String` initializes at startup; the literal lane of `split`
  (c2eca9406b5, pinned by M3StringSplitDelimiterOwnerTest), the two-way fallback of `indexOf`
  (d39796a60ed; 43dc1755c1d initializes its classes at startup) and the trigram gate of
  `Matcher` (60e681a0006) run too, builder appends call `liftable`, which returns at once on
  `M3_JOINED_STRINGS`, and HotSpot loads the storage field. See the open questions)
- Code that holds the lock of a `StringBuffer` reads another builder without calling its
  synchronized methods, as JDK 21 does. (INFERRED f967a732826; CompareToLockTest)
- String and pool code that can run while the VM starts uses no lambdas or method
  references: `java.lang.invoke` makes Strings while its own classes initialize, so such a
  lambda can meet a class that is not ready. On the default module boot of a jlinked image
  this stopped the VM. (INFERRED fea764f90a8; StringAfterStackOverflow) fea764f90a8 removed
  five such lambdas from M3StringPool and missed the one in `internTuple`. With `-esa`, as
  jtreg runs tier1, InvokerBytecodeGenerator's initializer asserts `checkClassName`, which
  joins Strings through that lambda while it is being linked, so every M3-mode run stopped at
  startup. 40ae2cddf33 removes it and the six other lambdas and method references of the M3
  classes of `java.lang`. (INFERRED 40ae2cddf33; M3StartupWithoutLambdas starts with `-esa`
  in both modes and reads every `java/lang/M3*.class` for LambdaMetafactory,
  StringConcatFactory and SwitchBootstraps)
- Startup work does the same with and without the CDS archive. A call that is there to
  initialize a class does not use an archived object, such as a literal, which may already
  hold its state. (INFERRED 1cc9879847b; StringAfterStackOverflow on an image with an archive)
- A test's run without `-XX:+UseM3StringStorage` checks that contract: no String carries M3
  storage or facts. Its M3 checks go in a second run with the flag, and its flat oracle
  Strings are built without M3 storage. (INFERRED c1903df6cd7, 43eebd6dab6;
  M3CharSearchRegisterTest, M3StringFactsAccessTest, StringScalaLinesTest)
- A test that checks admissions against an accounting reading, such as pool bytes or heap
  use, keeps every object the reading counts reachable until its last check. A collection in
  between frees garbage that the reading counted, and the next admission gives those bytes
  back: M3StringPoolBoundsTest failed 8 of 12 runs with M3 forced that way, and passes 12 of
  12 since 87ae2c070ee holds the atoms of each window. (INFERRED 87ae2c070ee; that test,
  repeated)
- Code that needs the search plan of a text prepares it itself
  (`M3StringSearchPrecompute.prepare`). It does not count on a search to build one:
  `String.indexOf` searches a long target directly first and builds a plan only when that
  search gives up. (INFERRED 8362977e134, d39796a60ed; M3StringRegexReplacementTest)
- Text that is hashed, digested, interned or stored keeps unpaired surrogates distinct: no
  digest of a plain `getBytes(UTF_8)`, which turns each of them into `?`. Digests of
  well-formed text stay as they were. (STATED bc09afbd557, INFERRED from c45642b92f4 and
  other repairs; f4a2ea7db11 is the same care in regex search; tests of those digests, no
  shared check. cc08b65ab37
  repaired the digests of `DigestOps` and makes the signal image parsers refuse such text,
  with UnpairedSurrogateTextTest; `SelectionDigest` hashes ASCII text only)
- A data race in user code never crashes the VM or breaks String equality: reads of an M3
  builder are bounds-checked, and an absolute read uses no shared cursor. A value that is
  both stored and hashed comes from one read of its source: 95e43ae4786 copied the units of
  a source that another thread may still edit, such as the live array of a builder, and then
  hashed the source again, so 127 of 300 Strings made while another thread edited the
  builder had a hashCode that is not the hash of their chars; 46b42f58258 hashes each copied
  window. (INFERRED 79b3be14a03, f23e4b4f719, 46b42f58258; CompositeBuilderRaceTest,
  M3StringRacingSourceHashTest)
- An allocation in the VM that has its own fallback is retryable, so it runs no
  out-of-memory action: no ExitOnOutOfMemoryError, heap dump or JVMTI ResourceExhausted.
  (INFERRED 39af67bf917; its test)
- M3 string assembly applies the stock String length limits, with the same OutOfMemoryError,
  before it builds M3 storage. (STATED #2911; holds in `StringConcatHelper.m3Concat`, other
  paths not checked)
- Text goes into and out of storage by bulk copies. A payload whose coder matches the storage
  is stored with one `copyMemory`, or for UTF-16 one `copySwapMemory`, as `copyWideUnits`
  reads it out; a loop per unit needs a reason, such as a coder conversion or a refusal.
  A copy out of storage allocates one value in the coder of the result, with at most a
  bounded window more, and keeps the stock limits and order of OutOfMemoryError: 7250c96f96c
  narrows the Latin-1 text of a UTF-16 owner through a window of 8192 units, where
  92615107f32 allocated three times the text and threw the UTF-16 length error. A bulk copy
  that replaces checked reads of an array comes after a check of the whole range:
  `internCompactBytes` runs `Objects.checkFromIndexSize` before c2756678efe copies the
  UTF-16 units of its fingerprint into a char window of at most 2048 with `copyMemory`; the
  mix stays one unit after another, so the fingerprint bits are the same.
  (INFERRED from the owner rule on text living once, b465ddea325, 95e43ae4786, 7250c96f96c and
  c2756678efe; AtomBulkStoreTest, M3StringNarrowShadowTest, PoolFingerprintTest; dfbbf098f19
  stores a Latin-1 atom of `localLatin1Bytes` a window at a time, M3StringRacingSourceHashTest.
  Open: the mixed-coder conversions, the UTF-16 branch of `localLatin1Bytes`,
  `localCodePoints` and the scan of `internCompactBytes` for a unit above 0xff still go unit by
  unit)
- A test that expects a coder reads `String.COMPACT_STRINGS` and expects Latin-1 only when it
  is true; `-XX:-CompactStrings` is a supported mode, in which the pool keeps every text in
  UTF-16. PoolFingerprintTest of c2756678efe expected Latin-1 for every narrow text and failed
  with the flag, with the pool right; 0ff9a4f2f78 reads the field and adds a run with the
  flag. M3StringBuilderRangeBulkTest, M3StringPoolBoundsTest and the `LANE_LOGICAL_CODER`
  pattern of `strings.java.tmpl`, which generates M3StringBuilderLaneAtomsTest, expected
  Latin-1 the same way and failed with `-XX:-CompactStrings`; 511f049cc56 makes them read the
  field. (INFERRED 0ff9a4f2f78, 511f049cc56; those tests. Open: no check finds a new test
  that expects Latin-1 without reading the field)
- Text from a caller's array or from a live builder is admitted from a copy: the String copies
  first, as stock JDK 21 does after JDK-8311906, then scans the copy, chooses the coder and
  admits the copy. Another thread may write the caller's array meanwhile; 46b42f58258 made
  the store hash each window from one read, but the coder scan and the pool fingerprint read
  the array again. A scan of the caller's array may only filter, as the UTF-8 decoder's
  all-ASCII check does; the scan of the copy decides. An admitted String's `value` is still
  `materialize()` of its storage, never the copy. Up to 641ba189ef1, with M3 storage, the
  builder constructor passed `asb.getValue()` itself to `admitCompactBytes`, and the
  ISO-8859-1 and ASCII decoders, `m3JoinCharRanges` and the builder lane's `compose` admitted
  live arrays too, so a racing writer gave IllegalArgumentException from `M3StringAtom` or an
  atom whose fingerprint is not of its units; 9d5ff214d46 makes all four admit a copy.
  (INFERRED 46b42f58258, 9d5ff214d46 and stock `String(AbstractStringBuilder, Void)`;
  M3StringRacingCoderTest. Open: no check finds a new admission of a live array)
- A loop over windows of a text or array whose length is an int steps by the units it read
  (`at += count`, with `count = Math.min(WINDOW, length - at)`), never by a fixed stride, and
  computes no unguarded `at + WINDOW`: a fixed stride wraps below zero when the length is
  within one window of `Integer.MAX_VALUE`. 5afe24100b0 repairs `M3String.narrowShadow`, whose
  stride of 8192 from 7250c96f96c wrapped that way. (INFERRED 5afe24100b0;
  M3StringNarrowShadowTest. A sweep of the 3,165 first-party M3 files under `src/` on
  2026-12-19 found four more, which 3dc9920a603 repairs: `CodeTextSignalBatchNative.analyze`
  (rows by 256), `LongSelect.select` (`group += 5`), `M3SorterLanes.sortLane`
  (`lo + MIN_RUN`) and `RoaringIntSet.OrdinalSpliterator` (`next + BLOCK`), which a set of
  2^31 - 1 values in about 1 MB reaches. The other 102 strided loops are bounded. Open: the
  top-level `m3/` tree was not swept; upstream and vendored loops stay)
- A bound on such an index is written by the units left, `length - at < k` or
  `at + Math.min(length - at, k)`, never `at + k > length` or `Math.min(length, at + k)`,
  which overflow in a Latin-1 String near 2^31 units. 8a6c3e6cc95 repairs five such reads in
  the escape readers of String, which threw IndexOutOfBoundsException or
  NumberFormatException or refused an escape, and c5b787a2d30 the sidecar readers of
  SharedLexiconCatalog and SharedRelatedLexemeCatalog. (INFERRED 8a6c3e6cc95, c5b787a2d30;
  StringUnescapeMaxLengthTest and the second run of CorpusManifestTextTest, both 64-bit with
  10 GB. Open: the same form in the held lexicon copy under `m3/qualification` and the text
  snapshots under `m3/tooling/module-packs/nlp-search`)

### Collections, arrays, images and PMem

- A changed or new collections source gets a receipt-chain step in `m3-donation.json` at the
  pull request tip. Old receipts are never edited, and a moved verifier pin keeps the old one.
  (STATED #3451, 35f9d83f437; `verify_donation.py`)
- `jdk.m3.collections/share/classes` builds without providers on stock Java 21. (STATED #3238;
  the bridge build)
- No `uses`/`provides` for the 239 Eclipse factories. (STATED d551a1904b3;
  EclipseFactoryLookupTest)
- Native libraries are optional and Java is the oracle; UnsatisfiedLinkError or
  SecurityException means absent. (STATED eee92181f2e; its tests)
- A test of a native library does not pass without running its native part: its run line
  gives it the library of the tested JDK where that library is built. (INFERRED f4bc0e153b0;
  M3NcmNativeTest, PmemAcceleratorJUnitTest)
- JDK libraries load by explicit path or from the image, through one loader. (STATED #3209
  #3670; the library tests) Whether they may also come from `java.library.path` is open: 22
  `System.loadLibrary` calls in `jdk.m3.collections` can still reach it, and
  `jdk.m3.graphics` only with an opt-in property.
- JNI keeps no heap address and uses the copy it checked. Library names match the Java loads,
  headers come from `javac -h`, and only JNI symbols are exported. (STATED ab0b87e59e1, #2884;
  NativeSecondReadRace, the export census)
- Data lives in array lanes, with no Entry or Node per element; a `Map.Entry` is a fresh
  projection per request. (STATED #3238 for the lanes, `doc/m3jdk-invariants.md:32`, and
  `m3/docs/m3jdk21-porting-invariant.md:437` for `Map.Entry`; the per-class tests)
- Rewrites keep serial form, iteration order and members. (STATED for LinkedHashMultimap in
  `doc/collection-invariants.md:34` (#3237), INFERRED for the rest from
  `doc/m3jdk-invariants.md:34` and e282e89c3fd; differential tests, review)
- Provider tests run in a JVM with `-XX:-OmitStackTraceInFastThrow`, so the JIT does not drop
  the exception messages an oracle compares. The original tests and oracles are not rewritten,
  and a provider does not throw an exception without a message to match a dropped one: #3428
  did that in three `BitSet` paths, the oracle failed again, and 24d07bcd9b7 restored the
  original `BitSet`. (STATED 015ababcaf6,
  `m3/collections/qualification/VAVR_BITSET_FASTTHROW_ORACLE_PARITY.md`; the object stream
  proof job checks the flag in `make/m3/collections/test-provider-junit.sh`)
- Strategy containers use their strategy everywhere and refuse serialization; fail-fast
  iteration goes through the owner's modCount. (STATED e282e89c3fd, 8c4145debb1; their tests)
- Memory pressure evicts only derived data and keeps in-use projections; the heap is sampled
  only when PRESSURE_AWARE, with no allocation per call. (STATED 45ce509e71a, 604e51f61bb;
  residency and allocation tests)
- Snapshot arrays are complete before publication. (STATED a445cff10eb; no check)
- Mapped images are checked by root hash and refused if damaged. PMem capabilities are not
  hardware proof, and a missing PMDK fails closed. (STATED f336677f29b, `m3/optane`; tests)
- A fix to a generated source also goes into its template; nothing regenerates these sources
  automatically. Templates belong in the convergence workspace, but the 384 Eclipse templates
  under `m3/collections/implementations/` and the 104 web widget templates under
  `m3/ports/swing-viewport/webwidgets/gen/templates/` are still here (open question). (STATED
  #3195 for the regeneration, INFERRED from #2178, 9b08da3638b and the clean output rule;
  no check)
- Classes that keep data in several arrays allocate everything first, then change the
  fields, so a failed allocation leaves them as they were; counters change only after the
  store succeeded. (INFERRED #3672 for 52 owners, f56fc5b8de3, cd38bbcfb5d; GrowthFailureTest
  and their tests)
- A method added to an interface gets an override, with its lock or snapshot, in every class
  that promises thread safety. (INFERRED fb7638b1797, bcbd56eb8f1; their tests. 4c6e25e1077
  added the monitored bulk calls of `Vector`, `Hashtable`, `CopyOnWriteArrayList` and
  `CopyOnWriteArraySet`, with MonitoredThreadSafeCollections; a check of the 41 methods the
  fork added to upstream interfaces found no other class left out)
- A class that native code looks up while a library loads does not load that library from
  its static initializer. (INFERRED 9e2c6059e70; its test)
- A native call that passes the native memory of a Java object is followed by a reachability
  fence for that object. (INFERRED 81198b42c82; NativePointerFences, for `jdk.m3.graphics`)
- Native file code takes a path in the encoding of the platform. (INFERRED 6f520aa3a0e; its
  test)
- Native code keeps large scratch arrays off the thread stack: the VM guarantees native code
  only the shadow zone, 32 KB on Windows x64. (STATED 8c7e95a50d2, 8a9cfc302d5;
  AdaptivePackedDeepStackTest for those coders; open: about 72 KB per frame in
  `m3_packed_codec_jni.c:60-61,97-98`, held for a hash pin)
- Recursion whose depth depends on the input is iterative or bounded, with a stated refusal
  instead of a StackOverflowError. (INFERRED 1b409ac6d87, b51e0bd1055, c45642b92f4,
  c835b09c690; tests of those places only. 8d043247033 bounds the cursor regex and token
  pattern parsers at 96 open groups, as `EbnfGrammar`, and 69838c2c509 walks `deleteTree`
  without recursion; DeepNestingRefusalTest and DeepContextTreeTest. 65d7a0ed8fb and
  fc181c4236d walk the combinations of `BacktrackingAlgorithms` and `M3TreeRows.pathOfKey`
  without recursion, with the same calls in the same order; DeepBacktrackingTest and
  DeepTreeRowsTest. Open after a sweep of 502 recursive sites on 2026-12-19: `TreeList` merge
  and split, which chosen insertion indexes make deep, held for a hash pin. Not open: depth
  bounded by a result that cannot fit in memory. The subsets, permutations, parentheses and
  n-queens methods of `BacktrackingAlgorithms` overflow the default stack only from n of
  about 2,800 up (2,843 pairs of parentheses, 5,437 for permutations, about 6,500 for subsets
  and n-queens), where each result has more than 10^1700 entries; the largest complete result
  in 700 MB is at 22 for subsets, 10 for permutations and 14 for the other two, as measured
  on 2026-12-19)
- A work budget that fails closed comes from a reason the work must end, so it refuses only
  runs that never end, and all forms of one API apply the same budget. Work shown to be empty
  is skipped, not paid for. (INFERRED 63b29289df1, which replaced the budgets of 046226b76c1:
  the stream form and the token-array forms disagreed, and a doubling grammar needed
  exponential steps; GrammarPredictiveParseTest)
- Sizes, offsets and counts near the int or long limit never wrap: long or `*Exact`
  arithmetic, growth that refuses, and untrusted counts bounded before allocation.
  (INFERRED 4b59edb93e3, 99f37fb201d, c535abda119 and about ten more; tests of those places)
- A limit is the same where it is checked and where it is used: a grammar production that
  compiles at the right-hand-side limit also parses. (INFERRED ed76fbb0b5b;
  GrammarSpecificationLimitsTest)
- A timed wait returns at its timeout: it cancels or abandons the work and never joins it
  (closing an executor joins), and the caller keeps its interrupt status. (INFERRED
  86feb412658, 4d5e5407e73; TimedWaitTest. 7ecfe945536 repaired `supplyAsync` and `runAsync`
  of `ScopedExecutor`, and d115bf9f227 the javadoc example of `IExecSpec`; a check of every
  other timed wait the fork added found none that leaves its task running)
- An interrupt of one thread does not close a resource that other threads share. It closes a
  FileChannel for all of them, so the owner opens the same file again, checks that it is the
  same file, and the thread keeps its interrupt status. (INFERRED 78ac1f653fa and four more
  repairs; their tests)
- `PmemRegion.isOpen()` says whether `close()` has completed, not whether the next access
  works. When the region cannot open its file again after an interrupt, every later access
  refuses with a message that says why, and only `close()` makes `isOpen()` false; this is
  the contract, not a defect. (STATED
  `m3/optane/recipe/pmem-region-core-20261106/pmem-api.tsv:11`, "True until successful
  close", from a1cbdc6d0e2; 78ac1f653fa, which stopped one interrupted reader from closing
  the region for every other one, and a862cff1b57; PmemReaderInterruptTest)
- A null file key (always on Windows) does not show that two paths name one file: compare
  them with `Files.isSameFile` or refuse. Size and times cannot replace the key. (STATED
  a862cff1b57, d71dda25ccd; PmemFileBackendJUnitTest. Checked on 2026-12-18: the other
  `Objects.equals` of two keys in `jdk.m3.io` and `jdk.m3.llm` that pass when both are null
  are backed by a re-hash of the content or a null-key path; open:
  `ChromeMlPathPolicy.requireUnchanged`, whose check after a run passes on Windows)
- A file written for later reading is complete or absent: it is written under a temporary
  name and moved, or deleted on failure. (INFERRED a35a21336e5; a0066970980 and 6b302a0f08b
  repaired five writers, with ImageWriteFailureTest and PoolAndSortWriteFailureTest; writers
  whose readers refuse a partial file by its seal or record counts stay as they are; no
  shared check)
- A temporary file that keeps its name while in use is deleted at close, when its owner is
  collected without close, and when the JVM ends. 1a300d1c3a9 replaced `DELETE_ON_CLOSE` with
  a RandomAccessFile, and the Windows swap file of FileSwapStore then stayed in
  `java.io.tmpdir` whenever close() was not called. f4a5caa3945 restores the deletion: a
  cleaner action that holds only a weak reference to the store, one shutdown hook, and one
  method that all three paths call under one lock, which takes the file out of the set of
  open files last. (INFERRED 1a300d1c3a9, f4a5caa3945; SwapStoreExitTest. Checked on
  2026-12-19: of 20 first-party places that make such a file, 641ba189ef1 repaired
  `M3Library._extract`, which left its file after a failed copy, and 4b742d13c9d `PagedArray`,
  which kept its spill files until close with no cleaner and no hook: it now registers them
  with one cleaner and one shutdown hook, which never takes the array's lock;
  PagedArrayExitTest covers six ways to end. The file is also deleted when an Error stops
  the open that made it: a46b557b797 makes FileSwapStore's cleanup catch every Throwable,
  and cc1575161f7 makes the record of a named file, whose class adds the shutdown hook,
  inside that cleanup as its last step; SwapStorePermissionTest)
- What a module loads at run time ships in the image and is declared: native libraries, data
  files, a `uses` line for each ServiceLoader lookup and the licence texts of bundled code.
  (INFERRED a007de79bf1, c3c26684a46, f7518bfcc07; PackagedArrayLibraryTest and the legal
  test; no check for `uses`. Checked on 2026-12-18: every ServiceLoader lookup has its `uses`,
  every `provides` names an existing class and every data file is in the image; open: 15
  native libraries that only a CMake sidecar builds are not in the image, each guarded or
  without a product caller, and three of them have no native source)
- An object that keeps caller-supplied mutable data, such as arrays or BitSets, keeps a private
  copy, made without calling a subclass's `clone()`. (INFERRED b6c8a1b713a, 117f9ab5e2d; its
  test; not checked beyond `LongBitmapFilterPlan`)
- A user callback or codec that throws, an Error included, leaves its owner in the state it
  had before the transition: no slot stays in a passing state such as SWAPPING, and no later
  call spins. (INFERRED 17aab27f4f1, #2614; its tests; not checked beyond `ObjectResidency`)
- A bundled third-party library is relocated completely: it reads no system property meant
  for the original library, and its messages name the JDK module. (STATED #3214, "so an
  application's own SLF4J is never shadowed", 632d97a031b, f7518bfcc07; no check)
- A view decides membership as its owner does (comparator, identity) and tests the stored
  element. Its spliterator never claims SIZED or SUBSIZED for a filtered view, keeps
  DISTINCT and SORTED with the owner's comparator, and never calls the predicate to answer
  metadata. (STATED #1789, #1068, 1a1130df856; CollectionViewsParityTest, CollectionViews
  only)
- Copies of one class are repaired together: a `jdk.m3` copy of a `java.util` class gets
  every repair of the original. (INFERRED dce4f1d325d, #3672; CollectionViewsParityTest for
  that pair only; other copies not checked)
- An empty or removed object slot holds a private static final sentinel, never null, and the
  sentinel never escapes. (STATED owner 2026-11-17 in #3291, 947fc77f133; their tests)
- Native mappings never use `MAP_FIXED`, which replaces what is mapped there. (STATED #1553;
  holds in `M3PrimitiveFixedArena.c`)
- An index is checked against its documented range before it addresses a ring buffer: a mask
  turns an index outside it into a write over a live element. Bifurcan 0.2.0 `LinearList.set`
  checked only `idx > Integer.MAX_VALUE`; 1698c6c2286 refuses an index below 0 or above the
  size; e3a53805109 records that change in the file header and `bifurcan.md`. (INFERRED
  1698c6c2286, review 6208863223 of #3580; LinearListIndexBounds, which no `TEST.groups` entry
  names; other ring buffers not checked)

### java.desktop

- Without `-Dm3.swing.viewport=true`, Swing behaves as stock JDK 21; with it, answers match
  stock and every difference is registered. Default-on needs an owner decision, and `=false`
  stays a kill switch. (STATED #1569, #1001; tests run both ways, not in tier1)
- An unconditional change to a stock Swing or AWT class is only a backport or a registered
  upstream defect; hidden-component savings are gated by the switch. (STATED #1471,
  42dc61c7c15 and dd993f3929e for hidden components; tests)
- Without the switch, a Swing class also costs what it costs in stock JDK 21: no M3 row
  objects, client properties that act only with the switch, and no extra work for each row.
  (INFERRED da7bae770e9, b341deb7ba3, a072ecd9ac5; SuspendedRedrawDifferential,
  ListMeasureRendererResidencyTest, TreeRendererPaneEventsTest)
- Hooks sit in the original owners, with no new public API, and subclasses keep stock
  behaviour; new Swing API is additive and marked as not Java SE 21. (STATED #1404 #3448
  #3165; partly by code gates)
- No per-row objects, only objects the API returns, from small caches. Paint never loads data;
  resident rows are the visible rows plus overscan. (STATED #3301, #3449 for the objects;
  `m3/docs/m3-swing-awt-viewport.md:98,175-176` for paint and overscan; port tests)
- The component stays the one control, with no wrapper or extra scroller. (STATED
  `m3/docs/m3-swing-awt-viewport.md:95`, #2482 for the scroller; no check)
- Stock TreePath identity, and removed nodes are freed. (STATED 8a5d541a267; RowPathIdentityTest)
- Swing state changes only on the EDT, in stock listener and event order; full events stay
  full, with no inferred deltas; accepted damage is never lost. (STATED #1715, #1476, #2126,
  #3667; requireEdt, port tests, SuspendedRedrawTest)
- `jdk.m3.swing` builds with `--release 21` on public API. (STATED 1a300d1c3a9,
  `m3/ports/swing-viewport/run-tests.sh:4`; that script)
- java.desktop stays GPLv2 with the Classpath exception. No SwingX (LGPL-2.1) or Nebula
  (EPL-2.0) source is copied; Nebula is a behavioural donor, SwingX an optional dependency.
  (STATED `m3/docs/m3-swing-awt-viewport.md:15-17`, #3301; no check)

### Process, checks and legal

- A third-party edit is recorded in the file header, as a "Modified 2026 by ..." line, and in
  `share/legal/<lib>.md`. (STATED `doc/m3jdk-invariants.md`, #3238; review only)
- A HotSpot header includes the headers whose names it uses, before it uses them. The
  precompiled header hides a missing include, so only builds without it show the error:
  c77e5e72437 included `vmError.hpp` in a vitals header ahead of `os.hpp`, and nine tier1
  builds (minimal, zero, nopch, optimized and five cross-compiles) failed with "'os' has not
  been declared" while the default builds passed. baf0e440a2d repairs it. (INFERRED
  baf0e440a2d; the tier1 builds without a precompiled header. Before a push, compile each
  changed translation unit with `-DDONT_USE_PRECOMPILED_HEADER -fsyntax-only` from its
  `.o.cmdline`)
- A legal file's sentence such as "nothing else changed" or "same members and instructions"
  covers only the change it describes; every later behaviour edit adds its own header line
  and its own entry. cbad0fe8557 changed eight eclipse-collections files with no header line,
  `commons-collections.md:69` says that nothing else changed, and fbbede4934f added 262 lines
  to vavr `BitSet` after its absorption. A sweep on 2026-12-19 found 83 behaviour edits in 21
  commits after absorption with neither record, 80 of them outside Bifurcan; e3a53805109 and
  00ed6d5c352 to 30840579957 add the header lines and legal entries (86 Java files and 7 legal
  files, in comments only). (INFERRED from those; review only. Open: the header of vavr
  `BitSet` waits for the owner; native sources were not swept)
- A hash pin moves with its file in the same change, and the old value is kept as superseded.
  An edit that only adds a tag or a comment still moves the pinned bytes, so the files of a
  change are searched for hash pins before it is committed: checks pin 20 of the 428 untagged
  JUnit files in `jdk/m3/collections`, so 20500aab379 held them back. The search covers
  every version that the change replaces, also of files it deletes: 8443409ef03 deleted
  `libObjectToAdpaterNativeTest.c`, which line 19 of the object-toadpater `verify_candidate.py`
  still pins, and a scan of modified files only does not see it. A pin of a file in a fixed past
  commit that a check checks out names that commit's bytes and does not move: e97e115001e
  moved the Lib.gmk pin of the state histogram gate to master's file, so the gate failed on
  its own commit until 6494f9a8a45 put it back. (STATED #3666, #3676; the pin jobs)
- Workflow edits go in the member file plus `filters.json`, then `generate.py build`. (STATED
  7ac2e359f06; `generate.py check`, which no hosted job runs)
- Merge commits only; history on shared branches is never rewritten (no rebase, squash or
  force-push). Commit messages say what was checked and what was not run, as PASS, FAIL, HOLD
  or NOT_RUN. (STATED `doc/m3jdk-invariants.md:47-48`, and for the four results the code-entry
  invariant of this file; review only)
- No new `m3/` files, receipts or recipes here. Template, register and generator changes go to
  the convergence workspace. (STATED owner 2026-11-14; recipe paths only)
- Waits and time limits in tests grow with the jtreg timeout factor (`test.timeout.factor`),
  so a slow or busy runner does not fail a correct test. A fixed JUnit `@Timeout` is removed
  (f1b09852404 removed five); where that would change a declaration line, the line stays and
  the run line turns the limit off with `junit.jupiter.execution.timeout.mode=disabled`
  (021d1a6766e). (INFERRED f1b09852404, 021d1a6766e; TokenRegexTest,
  M3NcmHierarchyNativeTest)
- Tests that a Maven bridge also compiles build under its `-Xlint:all,-module -Werror` flags.
  (INFERRED f5a92d8343c, 7e39f1455ee; LibraryLoadDenied, NcmLibraryLoadDenied)
- A test that writes into its working directory leaves the source tree as it was checked
  out: a Maven bridge starts its tests in the build directory, which `mvn clean` removes, and
  jtreg in its scratch directory. Every Maven run of m3/paradigm left
  `m3/paradigm/tool<digits>/child.log` next to the sources until 240b9a3c541 set surefire's
  `workingDirectory` to the build directory, as f99665e21d6 did for the precompute port.
  (INFERRED 66c42df9d51, f99665e21d6, 240b9a3c541; no shared check. On 2026-12-19 the other
  tests under `test/jdk/jdk/m3` and `test/jdk/jdk/internal/m3` that write there run under
  jtreg only, apart from two of the precompute port)
- A change that moves code a Maven bridge or a pinned proof script compiles, or gives that
  code a new dependency, updates the bridge or script in the same change. The regex-cursor
  bridge compiles only `jdk/m3/regexcursor` and has stopped at compile since that code began
  to import `M3TokenIndex`; the pinned seek proof script still compiles the path from before
  the move into java.base. Their jobs run only for changes to that folder or on dispatch. A
  new test that a bridge cannot compile, because it needs `test/lib` or a package the bridge
  leaves out, is excluded in the bridge's POM in the same change: four tests added to the
  test roots of the collections bridge (36d86191758, 7c98b948b7e, 7fdfe94f802, 239611484cd)
  stopped its test compile with 28 errors until 7767f0e51fa excluded them, as fc132d90e0d had
  excluded BitSetPrefixAllocationTest. Under jtreg, `tier1_part3` names the three property
  tests (`test/jdk/TEST.groups:67-69`), and no group names OpsCommandLocaleTest: only the
  catch-all groups tier4, jdk_all and all reach it, and no workflow runs those. All four pass
  on an image patched with the chain's jdk.m3.collections sources and fail without them, each
  on the fault its commit fixed. (INFERRED cb987c861b3, 046226b76c1, 7767f0e51fa;
  `m3/ports/regex-cursor/pom.xml`, checks-superset-06, `m3/collections/pom.xml`; local runs
  of 2026-12-19 compiled every bridge at master and on the chain, with no failure caused by a
  chain commit; their list and results are in the paired com.synexia record, not here)
- Every test file has a jtreg `@test` tag, with JUnit tests run in the module or package they
  test, so jtreg runs it even when no Maven bridge does. A bridge that stops at compile runs
  none of its tests: no check ran the regex-cursor JUnit tests from 2026-11-18 on. (INFERRED
  36dfe2f6b7b, ac22fce58dc, a61cbc6cf3c, c8a9846efee and more "Run ... with jtreg" commits;
  open: 663 JUnit files under the M3 test folders had no tag, 428 of them in
  `jdk/m3/collections`; 4ce109283e9, 37caf426dbd and 94cd7f29fc5 tagged 233 of them, those of
  `jdk.m3.arrays`, `jdk.internal.m3.compression`, `intern` and `collections`, and no tier
  group names them. In `test/jdk/TEST.groups` a quick regression goes into `tier1_part3` by
  its path, one commit at a time (ba6ce3ea256, 1ffb918e4c8 and later), and a test that takes
  minutes into a `jdk_m3_*_long` group of `tier3_part1`, which no workflow runs (88e01280eb8);
  no commit gives a rule for tests tagged in bulk (open question). 20500aab379 tagged 404 of
  the 428 in `jdk/m3/collections`; 20 more are
  held because checks pin their bytes, and 4 failed under jtreg: 165ae6fc7f3 and 8b74c7cd27d
  tagged FourLibraryBagsTest and IntIntHashMapConditionalRemoveDifferentialTest after fixes,
  and BitSetWordOpsOracleTest and TreeTraversalLanesTest, which need longer time limits and
  are pinned by checks, stay untagged. Checked on 2026-12-18, 239 of
  the 413 test files changed after master
  b3bde0403bc run in no workflow job, among them all 26 in `test/jdk/m3/paradigm`)
- A patch of java.base built by hand for a test or a measurement is compiled with the build's
  javac flags, above all `-XDstringConcat=inline` (`make/modules/java.base/Java.gmk:30`; also
  set for jdk.compiler, jdk.jartool, jdk.jfr and jdk.internal.vm.ci). Without it javac uses
  invokedynamic concatenation, which changes bytecode, allocation and startup order: under
  `-Xint`, `String.indent` allocated 7,450 B per call as the build compiles it and 5,051 B
  without the flag. (STATED for the build, and for patches by
  `make/m3/spec-supply/tests/verify_java_base_integration.py:52`; no check for other patches.
  A test that only adds its own classes to java.base with `@compile --patch-module` needs no
  flag, as the upstream ReferencedKeyTest; 147 such lines were checked on 2026-12-19)
- A patch given to jtreg through `-javaoptions` does not reach a child JVM that a test starts
  with `ProcessTools.createLimitedTestJavaProcessBuilder`, which drops `test.java.opts`. Such
  a test counts as evidence only on an image built with the change, or when its children get
  the patch: AcceptedTextLoads failed in a patched run on 2026-12-19 and passes when its
  children get the patch. (INFERRED from that run; no check) A VM flag given through
  `-javaoptions`, such as `-XX:+UseM3StringStorage`, does not reach those children either, nor
  a child started by the test's own ProcessBuilder: an M3-mode jtreg run then checks the test
  JVM only, unless the test passes the flag on. On
  2026-12-19 NativePrecomputeLoadingTest passed 9 of 9 JUnit methods in an M3-mode run whose
  child JVMs ran in default mode. (INFERRED from that run's jtr file; no check)
- A test that starts a child JVM gives it the module setup of the route it runs on. Under
  jtreg, which sets `test.classes`, the child gets `--patch-module <module>=<test.classes>`,
  and `-m` when its main class is in the module; under a Maven bridge it gets the class path
  of its parent, and the jtreg command stays as it was. (INFERRED 94cd7f29fc5, 20500aab379,
  61271c77f2e; PackedNativeTest, SparseCopyFailureTest, ChromeMlWindowsArgumentsTest, which
  failed 2 of 5 on the Maven route before 61271c77f2e). A repair of one copy of a test
  pattern is applied to every copy: 61271c77f2e repaired the Chrome runner test of m3/llm,
  but ToolProcessWindowsArgumentsTest of m3/paradigm (d4fea471f1a), which starts its child
  the same way, failed on that route until 678bc07f104 gave it the same child command: the
  Maven run of the module went from 1 failure in 299 tests to none, and jtreg stayed at 4 of
  4. (INFERRED 61271c77f2e, 678bc07f104)
- A correctness fix that adds work to a load or a precompute is measured for that work too,
  and its test bounds an operation count, not a wall time: 63b29289df1 bounded the parse and
  changed no true or false answer in its probe of 10,677 cases, nor in 34,996 differential
  cases of a local check on 2026-12-19, but each grammar load then looked up the symbols of a
  production once per decision, 102,402,048 table lookups for 1,024 lookaheads and 100,000
  symbols (compile from 0.7 s to 6 to 30 s). aefb42b584d makes it one lookup per distinct
  nonterminal of a production per decision, 3,072 there, and GrammarLongNullableProductionTest
  fails at the first lookup over 4,096 in a load. (INFERRED
  63b29289df1, aefb42b584d; that test in tier1_part3. Open: m productions of d distinct
  nullable nonterminals, all predicted for k lookaheads, still cost k * m * d lookups)
- A check fails when it ran nothing: an empty test list, an unknown profile, zero reports or
  an unmet precondition fails it. A step that lets Maven pass when no test matched
  (`-Dsurefire.failIfNoSpecifiedTests=false`) is followed by a check that each class it names
  has a report with tests in it. A jtreg result "Passed" for a JUnit test counts as NOT_RUN
  for each method its engine skipped, did not start or aborted on an assumption.
  (STATED #3666, "refuses an empty test list", f967a732826; 4ce109283e9 and 94cd7f29fc5 count
  the skipped, aborted and not started methods and list those as NOT_RUN; INFERRED
  5fa086d5198: after 86161fde738 renamed three tests, the focused Maven steps of two members
  still named M3IndexMaskCompactorTest, M3CountedBagTest and M3SpanIndexTest, and the flag
  would have let those steps pass with nothing run; f70efdb7220 named them again. Master
  passes the flag in 17 workflow files; 5fa086d5198 removed 6, and each of the 11 left has
  that report check. 9 need the flag, because `-am` also builds modules whose tests the list
  does not name; `m3-full-delivery-a3.yml:59` and its copy at `checks-superset-01.yml:3339`
  build only `m3-import` and do not)
- No pull request check of the fork runs the upstream tier groups. `main.yml` runs them, with
  `test.yml`, on a push to any branch but master and `pr/*`, and on a manual dispatch
  (`.github/workflows/main.yml:31-36`).
  A change is pushed to its branch and the tier1 result of that run is read before its pull
  request merges; until then its results on Windows and macOS are NOT_RUN. (INFERRED
  a2e8616163b, which broke M3RegexOwnerFactsTest, a tier1 test, in default mode: a local run
  found it and 81a7d9f35ae repaired it on 2026-12-18 (UTC); the branch was not pushed, so no
  check ran the test. Run 50136123309 of `main.yml` on 3a68bc01675 had tier1 green on
  linux-x64 and windows-x64, with the macos-aarch64 builds cancelled. Open question)
- A refusal in a shell step is an explicit `if ...; then exit N; fi`. Under `set -e` a line
  `! cmd` stops nothing unless it is the last command of the step. (STATED #3445; no check;
  8fc1a4d0420 repaired the seven refusals in five workflows that broke it, 14 lines with
  their shard copies; an earlier count of 16 wrongly took in `checks-superset-05.yml:1006`
  and its member `m3-direct-spring-multivalue-20261017.yml:67`, which are last commands)
- A workflow that runs on push or pull_request has the concurrency block of #2106, one group
  per workflow and ref with cancel-in-progress. (STATED #2106, 442 workflows; e709ed337ce
  gave it to 21 of the 23 workflows added later; left out on purpose:
  `m3-collections-installed-source-audit.yml`, whose bytes a receipt pins, and
  `m3jdk-intlane-sparse-jmh-audit.yml`, which also starts on workflow_run)
- A rename or move updates, in the same change, every place that names the file or class:
  workflow path filters and commands, `@run` lines, test selectors and `Class.forName` names,
  and every path it writes exists after the change. A path read from a fixed past commit, as
  in `git show <commit>:<path>`, keeps that commit's spelling and is not renamed: on
  2026-12-19, 10 such paths on 9 lines of 9 workflows, 20 on 18 lines with their shard
  copies, named files their commit does not have, because the renames of fe35ea98841
  (package names) and 754d737f01e (module paths) rewrote them: fe35ea98841 last wrote 2 and
  754d737f01e 8, and 7 of the 10, among them the `M3FilteredDeques.java` read of
  `filtered-deque-owner-contract.yml`, were rewritten by both.
  (STATED #3669 for 106 filters of 36 check
  members, #3671; JtregEntryPointBindingTest for `@run` only. Open: after 86161fde738,
  f70efdb7220 renamed the names in three check members and counted fourteen more; on
  2026-12-19, 85 members still named at least one file by its old M3 name, and baff68ccd90
  renamed those of six, leaving 79. 754d737f01e rewrote the copy commands of the two viewport
  fixture jobs, `m3-sparse-viewport-geometry` and `m3-viewport-family-composed`, to copy
  `M3SparseExtents.java`, `M3HeapGrowth.java` and `M3WindowPlan.java` from
  `src/jdk.m3.collections/share/classes/jdk/m3/collections/`, paths no ref ever held;
  their generated copies in checks-superset-05 and -09 have the same commands, so they stop
  before Maven and their 12 fixture tests run nowhere. Test selectors still name
  47 classes by the names they had before 86161fde738 (40), e75aa23906b (4) and 0a4bd1dea3e
  (3), in 106 places; none of the selected classes was lost, and each such step fails with
  "No tests matching" rather than passing empty. Of the `{@link}` targets, 3d6f6b3e6fb
  repaired eight in product code and 34946f51249 62 in tests; the last, in a preimage fixture
  whose bytes FIXTURE_SHA256 pins, stays. Moves also left a build script behind, found on
  2026-12-19 in m3-eclipse-core-optional-jmod: 30324b999e3 moved the jdk.m3.text sources into
  java.base but left the root in `m3/eclipse/optional-jmod/build.py`, the sparse checkout
  list and `git diff` pathspec of that workflow and the path in its Builder-seal manifest;
  754d737f01e left that script's collections source root and NOTICE path; 11014bf0eed renamed
  M3Utf16ArrayView to Utf16ArrayView with its users in m3/collections, but not in the eclipse
  core, which then no longer compiled; 836bdbb9d0c restored build.py from the retained copy
  of #1538 without the image self-test it compiles, and c8c3e8164eb removed that copy;
  453f3e12ba5 made m3/file depend on m3-arrays and m3-collections snapshots that the job
  never installed. e9cb9015cf1 repaired the script, the workflow and the eclipse core and
  restored the self-test; steps 3 and 4 still stop on October identities, an owner question)
- A file restored from history comes back with the files it needs to compile and run, and
  takes only the renames made since its blob was written; its other bytes stay as they were,
  with lines over 100 columns wrapped between tokens, so that the file with whitespace removed
  equals the restored blob with those renames. (INFERRED 836bdbb9d0c, which restored
  build.py without the self-test it compiles, and e9cb9015cf1, which restored that test
  from blob 61784093b17 with the renames of 86161fde738 and 453f3e12ba5; no check)
- A rename never changes a wire or data identity, such as a protocol literal, system property
  or schema id, without its readers, and never renames attribution, donor identities or
  proof bytes; files that name them on purpose are listed in `NAMING_KEEP.tsv`. (STATED
  #2991, 58ca79a3e6b, INFERRED #2782; no check that the list is complete)
- Tests run on every supported platform and locale: ASCII file names or a requirement for
  them, one mapped test image per test in the scratch directory, `@requires` for native
  variants where they are built, pixels compared at UI scale 1, and `@modules ...:+open` when
  the test source imports the package. (STATED b1a98dcaaaa for `:+open`, INFERRED
  2fd49c7a0a6, 66c42df9d51, 2197800c4fc, ffb9d1e9d0a, 3b51df57b4d; no check)
- The checks of a test that pass stay cheap enough for its jtreg time limit in every mode it
  runs in, including `-XX:+UseM3StringStorage`: failure text is built only when a check
  fails. (INFERRED 9e2291dab7c, where text built for 417,387 passing cases used about 991 s
  of the 1,200 s limit; M3PatternAsciiFrontierTest, still about 1,032 s with M3 forced. With
  two tests at once it, M3RegexFrontierShortCircuitTest and M3PatternQueryTest run past the
  1,200 s limit in M3 mode on master b3bde0403bc too, because the flag runs them in the
  interpreter, as found on 2026-12-19; open)
- A path check that refuses symbolic links also refuses Windows junctions, by testing
  `isOther()` on each part's own attributes. (STATED 82e2999e88f, dd8e1c79c18, which
  repaired four more classes; their link tests, which make a junction on Windows only; no
  shared check; `IntRowKernel.loadNative` checks only the library file, which
  `isRegularFile(NOFOLLOW_LINKS)` already refuses)
- A child process gets its arguments quoted on Windows and no secret of the fork in its
  environment. (INFERRED 5a13b0976b4, d4fea471f1a, c790c4fe68b; no check)
- A test that changes `java.home` first opens the runtime image, by reading a resource such as
  `module-info.class` through each module it needs; loading a class is not enough when the
  class comes from a patch. The system module finder opens `java.home/lib/modules` at its
  first use, so a class first loaded after the change fails with ExceptionInInitializerError
  before the code
  under test runs: LibraryPathNotSearched failed that way from 6f4633a7709 on and never
  checked what it was written for, until 5154604f98c read `module-info.class` of
  `jdk.m3.graphics` first. The mutant that proves such a repair fails on the checked
  behaviour, not before it. (INFERRED 5154604f98c; LibraryPathNotSearched, on the image and
  with a patch; no workflow runs it)
- A VM feature of the fork that is switched off prints no section in hs_err files or
  `VM.info`. Vitals is on by default (`EnableVitals`, `globals.hpp:521`). (STATED
  47af08acd02; TestVitalsOffOutput; open: `VM.vitals` stays registered with Vitals off)
- A stacked pull request merges into master or into a base that is still open, and once its
  base merges it is retargeted to master. Pull requests merged into an already merged branch
  never reached master: #3090 and #3091 (restored by #3667), #3521 and #3554 (#3668).
  (INFERRED from #3667 and #3668, whose commits state the losses; no check)
- An upstream jdk21u merge is reviewed beyond its conflict hunks: a clean auto-merge of
  8311906 broke the fork's `compress(...) != null` check in `String.java`. (STATED #1502;
  no check)
- A merge carries the content of every parent it records. A merge that keeps one parent's
  tree, or one parent's copy of a file that only the other parent changed, records history
  only: it neither lands nor closes the pull request it names. 0890555a47c, with six
  parents, kept its first parent's tree, so none of the 300 paths of #1080 reached master
  (b1df0c0d60c); fc917d80ea3 wrote its first parent's files for `jdk.m3.logging`
  (991c19c1740); 72 tests of October pull requests were never on master (88e01280eb8); the
  freeze merges c39cf21d516 and e2f10f42ebf of 2026-11-01 changed no file, yet GitHub marks
  #2226, #2244 and #2255 merged. (STATED b1df0c0d60c, 991c19c1740, e30499de831,
  88e01280eb8; no check. Counted on 2026-12-19: of 3,234 fork merges from 2026-10-01, 167
  kept the unchanged side of a path the other parent changed, two of them on purpose; none of
  the 602 from 2026-11-15 on did)
- A landing that folds many pull request heads into one merge lists, for each head, every
  changed path where it kept master's side, and a copy of the head's side stored elsewhere in
  the tree is not a landing: the pull request stays open until each such path lands or is
  refused. #2489 kept master's side on conflicts and stored the other side under
  `retained-variants/`; 58 pull requests closed as "contained" or "No content is lost" had
  only such copies, which 72e47480582 (#2939) deleted on 2026-11-10. (INFERRED #2489; #2517,
  "162 paths the superset landings dropped"; #2767; no check)
- A conflicted file is resolved hunk by hunk, never by taking one side's whole file, and the
  lines both parents added are checked in the result. The landing of 2026-10-28 took one
  side per conflicted file: #1363 lost the no-op mask return of `M3CollectionMaskCompactor`
  (684b79f4cd2), a retain merge kept the 21.0.9 `ThreadPerTaskExecutor`, whose `close()`
  then returned before a cancelled task ended (1bd62d12e04), and the pull request copies of
  other files waited under `retained-variants` until 2026-11-06 (5d846e834db, 5b19c60014c,
  a1d954c4014). (STATED in each; no check)
- Every file a merge changes is compiled and tested, not only the conflicted ones, and a
  change lands only with the code it calls. The #1381 merge auto-merged `M3RX7.java`, which
  both sides had rewritten, and java.base failed with duplicate members, as the resolver had
  compiled only the modules of the conflicted files (9acd293b65e). 4a3b9841f57 called
  `M3ASTPC.relationshipFacts`, which was never merged, so jdk.compiler failed from
  2026-11-02 to 2026-11-06 (25c1a49fec6). (STATED 9acd293b65e, 25c1a49fec6, 5d38828298a;
  widens the upstream-merge line above to fork merges; no check)
- Losses found on 2026-12-19 and not yet restored: the JEP 493 runtime-link files of
  cdf285660c2 and the test of 8122712fa07 never reached master; `rangeBoundaryFailures` of
  5f1ac46f5a6 in `CopyMethods.java` and the contract tests of 6603a4d75ff and 987f7436580
  were dropped by later landings, while their code holds; merge 816953bec63 kept #2103's
  copies of six shared tests and so dropped the oracles of #2115. (Checked at 641ba189ef1;
  34295ca88e5 restores #2115's membership oracle and cursor failure check next to the current
  tests; its cursor-boundary probe, which expects a cursor #2103 replaced, waits for the owner)
- A tool that edits files changes only the bytes it must and keeps paired lines such as
  `#if` and `#endif` whole; its diff is read and its output built before it lands. The
  installer 49791e92b1c of #1704 re-serialised every pom it touched and so broke custody pins
  (d86e4ccd589 gave 406 poms their earlier bytes back), and a strip removed the `#endif` that
  closes `#ifdef LINUX` in `vmError.cpp`, so linux-x64 HotSpot did not build (a43ad41dd1c).
  (STATED d86e4ccd589, a43ad41dd1c; the line-ending and YAML/JSON lines below are special
  cases; no check)
- A record that others cite, such as a handover, a ledger or a seal table, is extended, never
  replaced or overwritten in place. #3261 replaced the 652-line String lane handover
  (39a326416a3 put it back and appended), and e579ea6c026 resealed the filtered-navigation
  ledgers over their historical rows (5c869df7848 put them back as epoch records). (STATED
  39a326416a3, 5c869df7848; no check)
- A versioned image or bundle keeps the bytes of its version; new data goes into a new
  version or a sidecar. 5b2d8b38a94 put phrase rewrites into the m3lex-family-v2 set and was
  reverted the same day (f903588dbcb); the M3LEX001 version 3 index came back with version 1
  and 2 images unchanged and `write()` still writing version 2 (3131855487b). (STATED
  3131855487b, INFERRED f903588dbcb from its subject; no check)
- Before an agent opens a pull request it searches the open and recently merged ones for the
  same change, and an agent that restarts first reads what its earlier run left open.
  (INFERRED #2767, a pre-restart copy of #2763; #1955, the same one-line change as #1954;
  #463; no check)
- Closing a pull request keeps its branch, which is history and evidence like a commit.
  (STATED in 54 closing comments, such as #463, "no merge or branch deletion", and #2767;
  the 147 closed-PR branches checked on 2026-12-19 all exist; no check)
- A cross-compile job is compile evidence only, never runtime or device evidence: the Android
  NDK and iOS arm64 jobs of `m3-jni-common.yml` (lines 82, 111-112) build and run nothing.
  (STATED #2110, ad2661aaf90, 1b37e4999c6 and review 5696069854, "iOS remains compile-only
  even if green"; `test_platform_ci_workflow.py:36-58`)
- A Windows job sets `core.longpaths` before `actions/checkout`, as `m3/native/README.md:75-77`
  says: the tree has 513 paths longer than MAX_PATH under the runner's checkout folder.
  (STATED that README; 20 of 32 Windows jobs do; open: six that check out the whole tree
  without it, three of them in `checks-superset-04/06/08.yml` on push and pull request)
- A performance change is adopted only if it behaves identically and meets thresholds set in
  advance, and an allocation saving does not overrule a CPU veto. (STATED #2597,
  `m3/qualification/jbcoll-mask-compactor-perf-20261106/README.md:47-48` at 33ada768178:
  "adopt only when the idea is behaviour-identical (differential: 0 mismatches) and the
  geometric mean of its target cells is <= 0.85 x base on every CPU set and no affected cell
  is slower by more than 5% on any CPU set"; #1652; no check)
- Changed atoms have at least 90% line and branch coverage, or a reviewed exemption that
  names path and line. (STATED #2931, coordinator decision; no check for newer atoms)
- A merge or edit leaves data and workflow files valid: no duplicate JSON keys, no workflow
  that fails at startup with 0 jobs. (INFERRED #3044, #2994; no check)
- Records and pull request bodies state only counts that were counted. (STATED
  988df4fe057; review only)
- A change prepared on an older commit is applied by a three-way merge from that commit,
  never by copying its files onto a newer tip. 6b302a0f08b copied `ExternalLongPairSort` as
  it was at ed76fbb0b5b and so took back the junction check of dd8e1c79c18; 36f355399b0 put
  it back. A check of the 282 first-parent commits up to 6b302a0f08b found no other such
  loss; the branch's one merge, b7ee838554a, is the clean automatic merge of its parents, and
  its two side commits, 3cd8550c033 and 3a68bc01675, start from bbea4876e9c, the commit of
  #3676 that this line also starts from. (INFERRED 6b302a0f08b, 36f355399b0; no check)
- A workflow that reads a fixed past commit checks out full history or fetches that commit; it
  never takes the moving pull request base as that baseline. (INFERRED b3de4ad0792,
  f13ac186c5d; no check; open: the indexed-snapshot job, `checks-superset-04.yml:6027`, reads
  a4415af418a with `fetch-depth: 25` and compiles the October names of four classes that
  d188963e9aa and 86161fde738 renamed (`IndexPathMasks`, `IndexMaskCompactor`,
  `IndexedListSnapshot`, `IndexedSnapshotSingleOwnerProof`); its ABI step reads
  `M3IndexedListSnapshot.java` at a4415af418a under the module path, which that commit does
  not have (the class was then `com.m3.collections.M3IndexedListSnapshot` under
  `m3/collections/src/main/java`), so it cannot pass and guards nothing. The proof it ran is
  a `main`; 20500aab379 gave the renamed file, `IndexedSnapshotSingleOwnerProof`, a jtreg
  tag)
- A test tolerates only the failure it expects and never swallows a broad exception type.
  (INFERRED 8ba721be71e; review only)
- A release is a single fork commit on a separate release branch, while master stays
  append-only; that policy changes only on an explicit owner unlock. (STATED
  `m3/release/release-contract.json:8-10`, which #2116 tried to change; the contract file)
- A tree-wide rewrite runs on the whole tree, never on a sparse checkout, and keeps each
  file's line endings. (INFERRED #2216, which redid #2201; no check. Of the 23 fork files
  outside `m3/` and `test/` that mixed CRLF and LF lines (466 in the whole tree, the rest
  under `m3/` and `test/` or upstream data such as the cacerts files), 1fe1bdbf892 gave the
  21 LF lines that a4dc241ccd4 added to
  `doc/collection-invariants.md` the file's CRLF endings. The others keep their bytes: proof
  captures, vendored Skia files, the upstream `skia.md`, and the `module-info.java.extra` of
  `jdk.m3.search`, whose CRLF lines 393376bcfa5 restored on purpose after 9c263401db7
  rewrote them. A Java file with CRLF endings cannot be edited at all under the changed-name
  gate, which applies the `.jcheck/conf` whitespace rules to changed lines: aa78312f287 gave
  `PackedNativeTest.java`, the only one of the 277 Java files under
  `test/jdk/jdk/internal/m3/collections` with CRLF endings, LF endings before it was
  tagged, and its lines then met the gate's names and widths)
- A gate step never has `continue-on-error`; only a step named as a report may. (INFERRED from
  an agent comment on #416; holds at five uses, all reports or upstream; no check)
- A tool that edits YAML or JSON finds keys by parsing, not by spelling. (INFERRED from agent
  review comments on #2106; no check; open: `m3/tools/ci/add_workflow_concurrency.py:18`
  writes a second top-level `concurrency` key for `concurrency :` or a quoted key, and a
  column-zero `jobs:` inside a quoted string stops it. The tool rewrites workflows, so by the
  rule above its fix goes to the convergence workspace, as those comments say, not here)
- A change to a class runs the tests that name it, also by a string for reflection, before
  it is committed. A nested class adds atoms even without code of its own: its implicit
  constructor is a declared constructor. (INFERRED b5e42c70218, which added the private
  holders `Rejected` and `ByteViews` to two parsers of `jdk.internal.math`;
  M3NumberParseEveryAtomTest, which lists those parsers by name, failed in tier 1 on all
  three platforms with "atoms without a test"; 883f2f6eeab adds a check for each holder.
  Check: that test; no check maps a changed class to the tests that name it)
- A test that compares two measured times uses a clock that resolves the measured work on
  every platform: `System.nanoTime` over a batch of calls, not the thread CPU time of one
  short call, which moves in ticks of 15.6 ms on Windows and reads 0 there. (INFERRED
  479d9ea47a7 and 21b883f6ab7, whose timing checks failed in tier 1 on Windows only with
  "0 ns" on both sides; db528e1f226 repairs both. A slack added to such a comparison makes
  it vacuous: `CompositeBuilderWorkTest` passed with 0 and 0 because of its `+ 1_000_000`,
  repaired by ca6dfe94fb3. Check: M3CoarseClockTimingSearchRecipe in the convergence
  workspace, com.synexia #21168, which marks all three tests before their repairs)
- A fix set goes through the fail-at-end lint lane before it is committed: javac
  `-Xlint:all` with doclint, Error Prone, PMD, checkstyle, CPD, forbiddenapis and japicmp,
  with findings reported on added lines only. jtreg never runs doclint on tests, so tier 1
  cannot catch a malformed doc comment. (INFERRED db528e1f226 wrote `0 < 0` in a doc
  comment, an error for doclint; the lane found it on its first run, and ce16c2619f2 writes
  `{@code 0 < 0}` with byte-identical class files. Check: the lane, which still runs from
  the convergence workspace's scratch and not in CI)
- A red check that was skipped on the previous head is compared first with the known stale
  seals and broken workflows: a path filter can start an old check that never passes on
  today's tree. (INFERRED c7c5219b506, where a change to `M3RegExpCompiler` started a
  custody check that refuses an October seal of `M3GpuToolJoinManifest.java`, unchanged
  since fe35ea98841, and another started check compiles `core/src`, which does not exist;
  no check)
- A commit gate runs the tree's own naming checks, not only line checks:
  `package_gate_delta.py` (no new package, source root or `M3`-prefixed type),
  `check_public_names.py` (no dated or versioned new path) and `jdk_naming.py plan` (moves=0
  rewrites=0 refusals=0). A check that was already red on the previous head is still read: a
  new failure hides behind the old one. (INFERRED c7c5219b506, which added
  `M3ModuleImageSelfTest`, `M3CodecIsAnimated`, a receipt named with a date and "M3JDK21" in
  a comment; all three naming checks were red on the earlier head as well, so the list of new
  reds missed them. ee18fc33891 renames the tests and fixes the comment. Check: the three
  scripts, which CI runs as "M3JDK naming standard" and "Public JDK naming contract")
- A rename covers a generator's inputs together with its outputs: templates, spec rows and
  the generator itself. Regenerating from a committed tree writes nothing. (INFERRED
  c9a1d41baaf, the JDK naming pass, which renamed the generated web widget files to
  `jdk.m3.swing.viewport` but not two `.tmpl` templates and a row of `ADAPTERS.tsv`, so
  M3WebGen wrote `com.m3.swing.viewport` back into four files; 44336ccafce fixes the inputs
  and adds `.tmpl` to the text suffixes of `jdk_naming.py` and its Java mirror. Check:
  `jdk_naming.py plan` for templates; no check runs M3WebGen)
- A step that picks which files it builds decides by what each file needs, not only by its
  folder: a new file can land in any folder. (INFERRED 239611484cd, 36d86191758 and
  4b742d13c9d, which added five jtreg tests outside `test/jdk/jdk/m3/collections/providers`;
  the standalone compile of `m3/collections/verify_donation.py` left out tests by folder, took
  these five in and failed with 36 javac errors on #3677. 0f465d67a97 reads each test's
  imports. Check: `test_verify_donation.py` and step 03-test-compile of "M3 collection
  contracts")
- A reader of a ledger accepts every kind of entry its writer can produce. (INFERRED
  ab0b87e59e1, which changed the sealed native source `m3_long_address_kernel.c`; the drift
  audit listed it, but `installed_source_triage.py` accepted only `.java` paths and refused
  the whole review queue. ea0f8e34772 lets a drift row be a `.c` or `.h` file. Check:
  `installed_source_triage.py --self-test` and "Original 13-stage receipt composition")
- Every jtreg test that is added runs in a CI job: a tier group or a job lists it. A test that
  no job runs proves nothing. (INFERRED 36d86191758 and 4b742d13c9d, whose tests no group
  listed; 533c6ac6cfb adds them to `tier1_part3`. No check yet)

### Open questions for the owner

- Web widgets: `m3/ports/swing-viewport/webwidgets/GENERATED.tsv` lists 464 of its 466 files
  under their old `com/m3` paths and one stale hash (`M3WebComponent.java`, changed by
  04ff2f92633 without the manifest). A regeneration rewrites it, but its sha256 is sealed by
  the live recipe check `caller-visible-damage-20261112`, and `bindings.tsv` of that recipe
  pins the port's `M3WebModel.java`. The port copies of `M3ViewportKind` and `M3WebModel`
  still have the int overflows that 8bcc38f0fc6 repaired in java.desktop. Renew that seal,
  so the templates can be fixed and regenerated?

- Seals that repairs on #3677 broke: "M3 Object toAdpater source and historical binary
  qualification" pins `classLoader.cpp` and `Object.java` as they were before 8443409ef03,
  which removed the misspelled `Object.toAdpater` twin as the owner asked; "M3 DB parse
  proof" pins `SemanticFingerprint.java` as it was before c45642b92f4. Renew these seals to
  the current bytes, or retire the two checks?

- Fork overloads were renamed for exact method references (727a67c6d3d, 70297bb2ad0), while
  accepted API is not to be renamed as a cleanup.
- "Library forks keep their upstream packages" (#3238) holds for Lucene, not for the
  collections libraries renamed on 2026-10-24 or for SLF4J.
- New first-party files: "Apache-2.0 OR EPL-2.0" in `doc/m3jdk-invariants.md`, Apache-2.0 in
  this file and `M3-SYNEXIA-NOTICE.md`.
- The clean output rule bans receipts, while the collections chain and runtime seals still grow
  under the 2026-12-07 decisions.
- String history: "no char[] backing field" against `chValue`; "JNI read-only copy" against
  shadows filled in Java (decision 50: `doc/m3/string-lane/STRING_LAYOUT_INVARIANT.md:17,53`,
  085dc06fa25, 2bef6c5e77a); the October sentinel design against decision 47;
  OptimizeStringConcat off in HANDOVER against the stock default in decision 51.
- HANDOVER asks for no AI co-author trailers (`doc/m3/string-lane/HANDOVER.md:180,726`);
  commits carry them since 2026-10-07.
- Decision 41 keeps pattern marks out of product code; String.java has 16 FLLDCIM anchors.
- The 100-column rule covers all changed Java lines in `doc/m3jdk-invariants.md`, but the gate
  checks only M3-owned files.
- Does an upstream behaviour change in an absorbed library need an owner decision? No commit
  or document found says so; it was cited to #3238 and e282e89c3fd.
- Post-21 API: #127 and #173 say that public SE API after Java 21 is never a default Java 21
  feature and that Stream Gatherers are opt-in, but `java.util.stream.Gatherer` (`@since 24`)
  and `Stream.gather` are public by default: Gatherer since a1431ca1801, both since #173
  (5fae2d55e40) and, on master's first-parent line, since 26320a320fe; they still are.
- Stubs: #1385 marks unfinished code with `M3NotYetReceived`, while #3672 repaired classes
  whose every method threw; `AddressedBits` in the exported package `jdk.m3.arrays` still
  only throws. Counted on 2026-12-19: 22 classes only refuse (7 throw from every method, 2
  are empty shells, 13 are scaffolds), no code or test uses 21 of them, and 7 are public types
  of the exported `jdk.m3.arrays`; they came with the October scaffold batches 7c2accec550,
  0779a14c158, e6809c1b6a3, bec1ebbaa35, ce0c31883f3 and 43152c6b09b, and all ship in the
  image. Leave them out of the image, or keep them as declared API that refuses?
- Graphics: `jdk.m3.graphics` is in the image, but `libm3graphics` is built only with
  `SKIA_ENABLED` (`Lib.gmk:6`), so its classes fail with UnsatisfiedLinkError and then
  NoClassDefFoundError. Build Skia into the release image, or leave the module out of it?
- Standalone tools: #2185 and #2186 (closed 2026-10-31) kept legacy recipe files restorable
  from seals, while #3025 (2026-11-14) moved workspace tooling to the convergence workspace.
  Which of the two holds for tooling that checks still call?
- Standalone: #2236 records the user rule that M3JDK builds, tests, gates and releases without
  com.synexia, while verifier pins need their recipes qualified there again.
- Recipe first: October pull requests fix the recipe and never the output (#1184; #1050 says
  the same, but its merge 630e8fcf831 never reached master), while the clean output rule of
  2026-11-14 and the December repairs edit the product directly. Answered by the owner on
  2026-12-19 for the recipes that find bugs: see the owner rule on recipes above.
- Kotlin and Groovy: `String.capitalize()` and `uncapitalize()` (8a9f925f28f) take the names
  of Kotlin and Groovy extensions of `String`. Rename them, or list the clash as a Java 21
  incompatibility?
- An agent comment on #2234 reports a "Chrome rule", a user decision of 2026-10-31: new
  production classes go through Chrome local AI, one call per file. No record holds it. Is it
  still in force?
- Lexicon copy: should a String that lays out its own bytes before admission (see the owner
  rule on text living once) take `value = materialize()` after admission, at the cost of one
  more copy per admitted String, or is a `value` with the same text as its storage enough?
- Growth cost: since 92615107f32 a String that grows by a different unit at each step copies
  every leaf of its composition, and 4,000 such steps take 24.5 s of CPU time in M3 mode
  (1.8 s before, 52 ms on stock JDK 21). Merging short pieces into larger leaves would remove
  most of it but changes the canonical identity of a composition, which four DAG tests pin.
- `jdk.m3.fs` lives only in the Maven module `m3/fs`; `src/jdk.m3fs` has one file and no
  `module-info`, so the two tests under `test/jdk/jdk/m3/fs` cannot run on the image. Make it a
  JDK module, or move the tests to `m3/fs`?
- Native libraries: 15 that only a CMake sidecar builds are not in the image. Build them in
  `jdk.m3.collections` as e97e115001e and fa94347ed8a did for others, or keep them optional?
- Source receipts: 25 changed files have no place in the receipt chain, because a row maps only
  Java under the moved roots: the absorbed provider classes, their legal files and the C files
  of `libm3arrays` and `libm3collections`. Give the chain a mapping for them, or keep them
  outside it?
- Flag off: with `-XX:-UseM3StringStorage` no String keeps M3 storage, but `M3String`
  initializes at startup and the paths listed under the flag-off rule run M3 code. Should each
  of them test the flag first, so the flag-off VM runs the code of JDK 21, or is keeping no M3
  storage enough?
- Tier1 on pull requests: no pull request check runs the upstream tier groups; only a push to
  a branch or a manual dispatch runs them, through `main.yml`, which on 3a68bc01675 was 67
  jobs. Should tier1 also run for pull requests into master, at that cost per run, or stay on
  branch pushes read by hand before each merge?
- Tier groups: no group in `test/jdk/TEST.groups` names the 233 tests tagged in bulk, the 230
  changed tests that run in no workflow job, or the 404 that 20500aab379 tagged, so no tier
  runs them. The 463 take 3,862 s one after another, 443 of them under 30 s. Split them by
  time as the rules for single tests do (under 30 s into `tier1_part3`, about 21 minutes more
  per Linux run; the rest into a `jdk_m3_*_long` group of `tier3_part1`), give them a
  test.yml lane of their own, or leave them to be named by hand?

## One scope per LLM pass, log-driven scaffolding, local Chrome LLM (owner, 2026-12-20)
<!-- MOP-ONE-SCOPE-PER-LLM-PASS-2026-12-20-1 -->
<!-- MOP-STUB-LOG-FILL-2026-12-20-1 -->
<!-- MOP-LOCAL-CHROME-LLM-2026-12-20-1 -->

Every change that enters this repository also follows owner invariants **SYNEXIA-MOP-ONE-SCOPE-PER-LLM-PASS-1**, **SYNEXIA-MOP-STUB-LOG-FILL-1** and **SYNEXIA-MOP-LOCAL-CHROME-LLM-1**, kept in the private Synexia convergence workspace.

- **One scope per LLM pass:** a model works on one bounded scope at a time (one file, one package, one module, one project or one recipe), with that scope's contract sealed and its gate run before the work widens to the next scope. Independent scopes may be prepared in parallel; admission stays serial.
- **Log-driven scaffolding:** stubs generated from the contract log what each method receives, returns and changes. Runs of the stubs and of the reference implementation produce logs; regex rules and extractive summaries mine them into candidate invariants, which only gates or a test oracle promote. Methods are then filled one at a time, and the logs become characterization tests. Logging stays out of shipped product code.
- **Local Chrome LLM first:** because each pass is that small, it goes first to the on-device model of Chrome's built-in AI (Gemini Nano): no per-call cost, and no source leaves the machine. Its answers stay candidates (`MODEL_CANDIDATE`, never self-certified) until diff, lint, compile, tests and runtime pass. Cloud fallback stays off for private sources unless the owner allows it, and an unavailable model means the pass did not run.

Existing license, provenance, custody and repository-specific rules stay in force. This pointer is a policy record, not evidence that any code has already been transformed or verified.

<!-- BEGIN SYNEXIA-LDD-INVARIANT-1 -->
## Owner invariant — LDD: Log-Driven Scaffolding Development (2026-12-24)

LDD is mandatory for new development, repair, atomization and patternization, in addition to existing M3/MOP, recipe-first, consolidation-first and acceptance rules. It applies to human and agent work. A chat prompt, TODO, issue or accepted FAQ is a work input, not evidence of an implemented contract.

1. **Establish the truth first.** Pin the source revision, prompt/TODO identity, scope, existing tests, contracts, callers/callees and known gaps. Document the business intent, interface, inputs/outputs, exceptions, effects, state/lifetime, cost and examples; mark unknowns, conflicts and assumptions explicitly. No invented behavior or automatic promotion of model output.
2. **Drill down progressively:** repository → project → module → package → file → class → function/method → imports, dependencies and atoms. Record each scope's owner, parent, requirements and source evidence. Resolve imports, symbol bindings, call boundaries and dependencies with the compiler/AST/LST, not text guesses. Scaffold from the top down in an isolated candidate/fixture; each unresolved body remains a conspicuous failing stub, never a fake successful production implementation.
3. **Log at each boundary, down and up.** All new scaffolds and changed method boundaries require structured entry/exit/failure evidence with stable scope/call/parent IDs, source revision, phase and outcome. Use the project's logging/tracing facility, bounded diagnostics and redaction; never log raw secrets, personal data or arbitrary argument/result payloads. Instrumentation must preserve semantics, performance budgets, exceptions, ordering and lifetime; no logging-induced behavior changes. Logs establish observed facts only; missing observations are UNKNOWN, not proof of correctness or absence.
4. **Make each unit self-sufficient within its contract:** document caller/callee obligations, inputs, outputs, pre/postconditions, effects, errors, dependency ownership, concurrency and examples; atomize cohesive internal logic and patternize repeated structures through qualified, reusable recipes. Preserve external signatures, public contract and behavior unless separately approved. Tests for reusable recipes and retained counterexamples are mandatory; no unresolved stubs in delivered production paths.
5. **Drill up and reconcile:** atom/method → class/file → package → module → project → repository (and consuming repositories). Keep linked documentation synchronized in both directions. Verify caller/callee and dependency closure and run diff, lint, compile, regression tests and runtime gates as applicable. Record PASS/FAIL/NOT_RUN independently; do not report an unrun gate as pass. No widening or promotion while a required child gate fails or is unrun; retain all failures and residuals.
6. **CPU-first evidence and refinement:** use the existing MOP/M3 orchestration, build-log signals and CPULLM extractive/hierarchical/Luhn summarizers where available, pinned to input/tool revisions. Keep byte/hash-indexed sources, diagnostics, coverage/residuals and append-only receipts. Summary and LLM results are candidates, never acceptance evidence on their own. Reuse exact-input receipts, refine recipes/tools from verified failures, and require deterministic replay/idempotence where applicable.
7. **Delivery:** keep scoped, additive changes and preserve existing instruction files and contracts. No force-push, rebase or squash of protected append-only development history. Reconcile with the canonical owner before publishing reusable recipes/tools; product repositories receive qualified outputs, not unverified donor code. If shared tools or gates are unavailable, record the limitation and keep work unqualified.

This invariant governs implementation and documentation; it does not supersede stricter safety, privacy, licensing, repository-specific constraints or required approval gates.
**LDD debugging and regression loop (2026-12-25).** Apply the same FLLDCIM/MOP/M3 traversal to bugs, enhancements, documentation, proposals, SDK glue and the development tools themselves. Begin with a pinned reproducible observation or a typed unresolved requirement. Record the expected outcome, actual outcome and failure fingerprint. Use the existing logger, debugger, test harness or build-log owner to place bounded, redacted diagnostic probes at the project, module, file, method and relevant atom boundaries. Follow actual callers, callees and dependencies and refine the smallest scope that distinguishes the same failure from success. Keep working behavior intact; stubs are only for missing behavior or isolated test doubles, and a reached unfinished stub fails explicitly. Retain the original failure and trace, compare the recipe-emitted candidate against the same stimulus and acceptance oracle, then re-run affected behavior, caller closure and parent gates bottom-up. Use existing MOP/M3 deterministic tools and extractive or hierarchical CPULLM summaries before sending typed residuals to a model. Debug text, assertions and summaries are observations, not independent verification. Preserve append-only receipts and counterexamples, record unobserved paths and unrun gates, and deposit authorized evidence in canonical Synexia, GitHub and Drive. Every nested agent instruction inherits this rule; repository-local stricter rules still apply.

**FAQ-Driven Development (M3-FAQDD).** Carry each work question as a stable, source-bound FAQ requirement with its answer or explicit unknown, observable acceptance and counterexamples, owning scope, dependencies, current test and evidence references. Reconcile the FAQ and documentation with execution facts from the same LDD traversal. Independent acceptance evidence is required at every affected boundary.


<!-- SYNEXIA-LDD-DEBUG-CONSOLIDATION-20261225 -->
**Consolidation-first debug and repair (2026-12-25; SYNEXIA-LDD-1).** Applies to every project and module, including bugs, docs, requirements, proposals, tests and process changes. Before new work, reconcile the local source, history, tests, recipes and catalogues; reuse/configure/bridge the qualified owner first. Fork or build only for a documented gap with compatibility and license checks. Scaffold only missing behavior; a reached stub stays unimplemented and blocks the affected callers and ancestor scopes, not unrelated passing scopes. Use the project's existing tracing/test facilities to capture a bounded, redacted, source-pinned observation at the first failing boundary. A log localizes the problem; an independent red/green test verifies the fix. Preserve local gates and contracts, replan if source or relevant dependency edges drift, and remove debug-only instrumentation before admission. Prefer an existing small Maven goal where applicable. Use deterministic M3/MOP CPU extraction/summarization first; use bounded CpuLLM only for typed residue. Deposit only permitted evidence; a policy update does not establish execution or release qualification.
<!-- END SYNEXIA-LDD-INVARIANT-1 -->

<!-- SYNEXIA-LDD-1:begin -->
## Account-wide engineering invariant — LDD (Log-Driven Scaffolding Development)
Canonical policy: https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/invariants/SYNEXIA-LDD-1.md
Event contract: https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/invariants/SYNEXIA-LDD-EVENT-1.schema.json
Executable orchestrator: `synexia-ldd` in the canonical Synexia Maven reactor.

This invariant applies to every repository, project, agent, source tree, build, test, documentation set, example, diagram and research artifact owned or maintained in this account. Treat chat, prompt, issue, TODO, FAQ and document requests as typed, source-linked intent. Pin the source revision, allowed scope, contract and acceptance gates before changing anything.

Drill down ACCOUNT → REPOSITORY → PROJECT → MODULE → PACKAGE → FILE → CLASS → METHOD → BEHAVIORAL ATOM. Imports are file-level dependency nodes; callers/callees, dependencies, implementations, tests and documentation are cross-cutting graph edges. Apply the same drill-down to documentation and requirements. Inventory existing implementations and seal contracts before scaffolding. Stub only missing behavior; delegate to an authorized reference when appropriate, otherwise fail explicitly as UNIMPLEMENTED. Never replace working behavior with fake-success stubs.

At every drill-down and drill-up boundary, capture bounded, redacted, source-bound JSONL events: run/scope/parent/atom IDs, sequence, event kind, revision and content hashes, contract ID, caller/callee/dependency/doc/test edges, input/output digests, observed effects and exceptions, tool/recipe, gate disposition, evidence refs, coverage and unresolved TODOs. Do not log secrets, credentials, tokens or unredacted personal data. Logs describe exercised observations; they do not prove unobserved behavior. Hashes, summaries and model outputs are candidates, not equivalence proofs.

Use existing M3/MOP/OpenRewrite recipes, FLLDCIM/BLLSE, CPULLM CPU/local tools, M3 text/Unix pipeline, regex/AST/compiler attribution, indexes and Luhn/Sumy summarizers first. Send only the smallest typed residue to a model. Atomize and patternize one source-bound scope per pass, preserve API/ABI and observable behavior, keep one writer, and improve reusable owning recipes. Drill back up atom → file → package → module → project → repository; reopen reverse caller/callee/dependency/test/document closure.

Only current, executed, source-bound diff/lint/compile/test/contract/integration/runtime/fixed-point evidence can PASS. FAIL, HOLD, NOT_RUN and NOT_COVERED remain distinct. Diagnostic instrumentation is candidate/test-only and must not ship in product postimages without separate approval and verification. Emit a checkpoint and next bounded TODO after each pass. This rule is additive: stricter local contracts, license/provenance, security, branch protection and workspace lease rules remain controlling. Policy installation is not implementation or execution proof.
<!-- SYNEXIA-LDD-1:end -->

<!-- M3-DCD-LDD-1:2026-12-26 -->
## M3-DCD-LDD-1 donor-first, debug/log-driven development (all modules)
For bugs, docs, enhancements, proposals, requirements, refactoring, tests and process changes: search and reconcile pinned existing implementations, donor forks, Maven artifacts, APIs, licenses and regression oracles first. Prefer reuse -> composition -> bridge -> adaptation -> fork -> new implementation only for typed gaps. Preserve contracts, licenses, provenance and stricter nested AGENTS rules. M3/MOP, FAQDD, SYNEXIA-LDD, deterministic CPU knowledge compilation, Luhn/Sumy navigation, optional bounded untrusted CpuLLM residuals; Maven-first and established-HTTP OpenAPI-first. Drill down Project->Module->Package->Class->Method->imports/callers/callees. Scaffold typed WHAT/HOW/WHY/IN/OUT/EFFECTS/COST/EXAMPLES stubs; log correlation IDs, span/parent, revision, contract hash, redacted input shape, branch, outcome, elapsed time and next independent gate. Reproduce bugs with minimal safe debugging statements and good/bad trace comparison to identify the earliest violated contract; logs are evidence, never proof. Run independent diff/lint/compile/test/runtime/security/license/privacy gates bottom-up; NOT_RUN and missing logs are never PASS. Independently qualify process improvements, record SHA-256 receipts and deposit permitted artifacts to GitHub and Drive. No archives; no secrets in logs. This additive policy does not certify execution.
<!-- /M3-DCD-LDD-1:2026-12-26 -->

<!-- SYNEXIA-LDD-2026-12-24:BEGIN -->
## Mandatory LDD — Log-Driven Scaffolding Development

Applies to every task, repository, project and agent, including a natural-language chat prompt or TODO. Reconcile existing work and pin the contract, source, task and applicable rules first. LDD extends the existing M3/MOP stub-log-fill invariant (SYNEXIA-MOP-STUB-LOG-FILL-1); it does not replace existing laws.

- **Drill down:** repository → project → module → package → file → class → function/method → resolved imports, symbols and caller/callee contracts. Scaffold progressively and add structured entry/exit/error/effect evidence and documentation at each level, without changing existing signatures or behavior. Atomize and patternize through tested recipes. A new unimplemented stub must fail explicitly; never return fabricated success.
- **Drill up:** verify the leaf and its real callers/callees, then reconcile file → package → module → project → repository and cross-repository consumers. Update documentation and traceable summaries at every boundary. Never widen or promote over failed, missing, stale or untested required evidence.
- Each method packet is self-sufficient: identity, WHAT/HOW/WHY/IN/OUT/EFFECTS/COST/EXAMPLES, contract, resolved dependencies, caller assumptions, behavioral evidence, gate requirements and unknowns; one bounded unit per pass. Reuse MOP/M3 CPU-first tools (BLLSE, CAESAR, lexical/AST signals, regex and CPULLM/Luhn summarizers); local model for typed residue only.
- Logs are observations, not proof. Preserve original evidence and source hashes; use digests/redaction, bounded capture and test-only scaffolding; never ship instrumentation or stubs in product postimages. Model outputs remain candidates; promote through tested recipe fixed point and independent diff → lint → compile → tests → runtime gates, with NOT_RUN distinct from PASS and FAIL.
- Retain append-only source-pinned receipts, counterexamples and reviewed improvements to the process. Preserve repository-specific rules, licensing, ownership, single-writer leases, NRD and product/convergence boundaries. No history rewrite. Policy presence does not certify execution.

Canonical owner: Synexia, SYNEXIA-MOP-STUB-LOG-FILL-1, LDD extension dated 2026-12-24. This portable rule is binding even when private canonical files are inaccessible.
<!-- SYNEXIA-LDD-2026-12-24:END -->
## MOP/M3 design-role review (full rule)

<!-- MOP-M3-ROLES-AS-NEEDED-20261227 -->
**MOP/M3 design roles, as needed.** For every code change, identify what contract
callers depend on, what shared invariant or lifecycle needs enforcement, and
what concrete behavior must run. Reuse an interface, an abstract base or a
language-native equivalent only when it has that job. Record the roles reused,
added or not needed. Do not generate empty layers, force inheritance onto
helpers or data, or break existing contracts. Verify the selected roles and
behavior with the existing recipe and gates. This also applies when reviewing
existing code: inventory first without writing, keep justified shapes, and use
a source-pinned recipe only for an evidenced gap.
<!-- /MOP-M3-ROLES-AS-NEEDED-20261227 -->

<!-- M3-IAC-1:2026-12-27 -->
## Owner invariant — Interface–Abstract–Concrete (M3-IAC-1)

For every cohesive software capability in new or existing code, identify the interface/contract (WHAT), abstract/shared behavior (common HOW), and concrete specialization (residual HOW); materialize meaningful interfaces, abstract classes and concrete classes whenever necessary and compatible. Apply across all source kinds, modules and projects. Record the role and disposition of each capability in M3/MOP/LDD/FLLDCIM packets. Preserve existing API/ABI, dispatch, single-superclass constraints, final/record/enum/native rules, reflection, serialization, and observable behavior. Use composition or language-idiomatic equivalents and justify non-applicability; do not manufacture empty abstractions. CPU-first inventory and existing canonical recipes first; one bounded file per pass, independent contract tests, fixed-point and required gates. Retain existing stricter local and upstream constraints. Canonical policy proposal: https://github.com/hsoliwal/com.synexia/pull/21624. Policy presence is not source or execution verification.
<!-- /M3-IAC-1:2026-12-27 -->
## Root reference and convergence

<!-- SYNEXIA-ROOT-REFERENCE-1 -->
Apply this to fixes, features, proposals, documentation and fork maintenance.

1. Record the question, observable contract, source revision, counterexample and an
   independent acceptance check. Search existing implementations and their licences.
2. Construct the plan serially. Drill from the project to the specific method, imports
   and callers. Log input, branch and output at the first divergence in an isolated test.
   An unfinished stub must report HOLD. Keep debug probes out of release code.
3. Run independent checks in parallel. Summarize with deterministic CPU tools first.
   Preserve source identities, derivations, weights, timing, disagreement and unknowns.
   Treat suggestions from a model as candidates. Replays add no independent evidence.
4. Join serially. Recheck the exact source and the opposing case. Verify from file to
   package, module, project and repository. Keep unresolved or unrun checks visible.
   Preserve behaviour, upstream history, licence notices and the local test contracts.
   Record the reusable pattern, the evidence that could reverse it and a regression test.
