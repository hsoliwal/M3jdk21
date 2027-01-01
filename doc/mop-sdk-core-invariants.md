<!-- SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project -->
<!-- SPDX-License-Identifier: Apache-2.0 -->
# MOP SDK core invariant: top-down atoms, bottom-up patterns

**Status:** normative design and coding-agent rule; qualification is required per actual source change. This document does not claim every source file has been transformed or verified.

M3JDK21 is the integrated Java/HotSpot/JNI **product receiver** of Synexia Machine-Oriented Programming (MOP). The canonical recipe implementation, reusable transformation logic, correction memory, source seals, and qualification evidence remain in **hsoliwal/com.synexia**. This product contains only executed and independently tested postimages, original JDK product source, applicable product documentation and product-native tests; no recipe mirrors.

**MOP = Atomize -> Patternize -> Annotate -> Document, with evidence.** Every file must be understood as an inventory of semantically meaningful atoms, higher-level compositions, external contracts, visible effects, known patterns and documented proof obligations. A source file with no safely extractable private atom remains valid and requires a documented NO_SAFE_EXTRACTION result, not a forced rewrite.

**Top-down inventory:** repository -> project -> module -> package -> file -> class/interface -> fields, constructors, methods and initializers -> semantic atoms.

**Bottom-up qualification:** semantic atom -> file -> package/interface contract -> module -> project/reactor -> repository/system/API. Interfaces are cross-cutting contracts rather than a strict containment level; follow resolved callers, effects and native/module/reflection boundaries. Widen the affected set only where verified dependencies demand it.

Independent file-local inventory and candidate evaluation may run **in parallel** once shared contracts are sealed. Each mutable file has a single writer; each successive atom replacement is **serial** and verified. Cross-file, cross-package and cross-module promotion is dependency-closed and proof-gated. Do not silently combine competing branches, remove prior functionality or assume an isolated test proves the whole JDK.

Where appropriate, internal implementation atoms should be **private, static or instance-local** helpers with clear contracts and descriptive Javadoc, and higher methods should compose these atoms. Preserve the actual existing JDK class and method owners, public/protected API/ABI, identity, ordering, exceptions, null semantics, side effects, synchronization, native lifecycle, reflection and serialization. Never force extraction that changes these properties or adds parallel M3 public types.

A coding agent must first retrieve the governing contracts and source/recipe history, identify exact file and atom owners, compare the best *proven* compatible alternatives, and submit its transformation to canonical Synexia Maven/OpenRewrite recipes. The agent must use actual compiler, differential, jtreg/JNI/native and compatibility evidence, when relevant, before any receiving claim. It must fix the recipe and rerun it rather than silently hand-patch a generated postimage. Exact SHA-256, structure/logic hashes and SimHash are discovery and custody signals, not proof of semantic equality.

MOP guides agents toward **the best qualified implementation under declared constraints**, not a universal guarantee of optimal code. A pattern description or generated documentation alone is not proof. Unsupported or unrun gates remain PENDING/NOT_RUN. Reapply a versioned transformation until its bounded deterministic fixed point is demonstrated.

Preserve upstream licenses, notices, donor lineage, full-history best-of-best additive superset rules and the never-rebase-develop directive. Eligible newly authored first-party code may use Apache-2.0; original OpenJDK license obligations remain intact.

**Canonical detailed policy and execution owner:** [SYNEXIA-MOP-SDK-BIDIRECTIONAL-LATTICE-1](https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/invariants/SYNEXIA-MOP-SDK-BIDIRECTIONAL-LATTICE-1.md) (merged into Synexia). Existing M3JDK21 AGENTS.md and Synexia source-sealed admission rules remain authoritative if a particular receiving gate is stricter. No new product-side recipe execution or correction-memory store is authorized by this documentation.

## Receiving boundary for executable closure preflight

The first Java 21 `MopDependencyClosureGate` source and its test fixtures
are owned by `hsoliwal/com.synexia` in the canonical `synexia-m3-recipe`
module. See
[SYNEXIA-MOP-SDK-CLOSURE-PREFLIGHT-1](https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/invariants/SYNEXIA-MOP-SDK-CLOSURE-PREFLIGHT-1.md).
Do not copy this gate, its runner, semantic manifests, or recipe correction
memory into the product.

The preflight computes a deterministic, *known* reverse-consumer closure
from independently inventoried Java files; it refuses unsealed dependency
graphs, contract fingerprint drift, missing or stale proof references,
and incomplete API/ABI or JNI gates. It cannot mutate product source,
execute compiler/jtreg/JNI tests, independently attest receipt authenticity,
or authorize a product promotion. Its review-ready status must never be
reported as M3JDK21 receiving qualification.

### Combined candidates, current context and semantic access

Receiving review covers the exact combined postimages and their affected
contracts. An edited provider can invalidate an unchanged consumer; an edited
consumer can depend on unchanged providers. Follow the reverse-consumer closure
and then the transitive provider inputs needed to check that composition.
Retain source and contract identities for support owners even when those owners
receive no edit. Separate passing file receipts do not establish that their
combination preserves the consumer's observable obligations.

The existing Synexia [combined-contract candidate][mop-composition-20261206]
binds provider guarantees, consumer assumptions, the composition context,
locality root and exact source map to a combined differential result.
Each relevant consumer/provider edge needs a source-bound requirement
declaration, including an explicit empty declaration when no named facts are
required. Consumer assumptions must follow from the provider's declared
guarantees. A passing differential receipt cannot excuse an unmet assumption.
Changes to a relevant relation, obligation, guarantee, support source or
recorded outcome invalidate the old composition evidence.

The [context and semantic-access candidate][mop-context-access-20261206]
extends those same existing owners. It compares current expectations with
observed source, contract, observation model, provider inputs, dependency
inventory, recipe/options, toolchain, environment and proof identities.
Its semantic declarations distinguish shared reads from interactions involving
a write to a source, contract, configuration or invariant resource. Interacting
steps require an explicit dependency path between them; separate file locks or
different execution waves alone do not establish that ordering. Evidence
affected by an ordered predecessor must be refreshed after that predecessor
changes its inputs.

These source pins identify draft Synexia candidates inspected on 2026-12-06:
`43223a4d8673a6c9325de94c28685ee19d27f562` for composition and
`83d2d41ddb745b93d5808d7b489704148984255f` for the additive context/access
extension. The latter preserves the former's composition blockers. Its APIs
are opt-in; this guide installs no enforcing host or automatic caller migration.
Both candidates retain full-module failures and unexecuted full-reactor and
installed-product gates. Their focused or added passing cases do not qualify
an M3JDK21 build, runtime or release.

### Receiving acceptance obligations

This table describes evidence required for review, not completed test results.
Use the existing Synexia evidence owners and the existing M3JDK21 receiving
gates; it creates no new receipt format or product-side evidence store.

| Obligation | Required evidence | Disposition when incomplete or inconsistent |
| --- | --- | --- |
| Source and recipe custody | Exact preimages, executed recipe/configuration identity, qualified postimages and donor/license provenance. | HOLD; regenerate through the existing Synexia recipe after resolving drift. |
| Dependency coverage | Affected reverse consumers, transitive provider inputs and relevant module, service, reflection, shared-state and native bindings. | HOLD; retain unresolved graph/effect coverage explicitly. |
| Combined contract | Source-bound assumptions and guarantees, plus a combined differential result for the exact composition/locality roots and source map. | HOLD; isolated passes or an unsatisfied assumption cannot qualify the combination. |
| Evidence freshness | Current source, provider, recipe/options, observation model, toolchain, environment and proof bindings. | HOLD; reacquire current inputs and rerun the affected verification. |
| Semantic ordering | Complete read/write declarations and an explicit dependency path for each interacting pair. | HOLD; do not schedule unordered conflicting candidates or reuse evidence invalidated by predecessors. |
| Actual ordered execution | Authentic verifier output with commands, environment, outcomes and the applicable diff -> static/lint -> compile -> tests -> required runtime sequence. | NOT_RUN for absent execution; FAIL for failed checks; neither permits acceptance. |
| Product-native obligations | Required JDK/API/ABI, jtreg, JNI/GC/platform, resource/performance and installed-image checks on the actual receiving source. | HOLD for missing required checks; a Synexia preflight result cannot replace them. |
| Serial admission | Independent review and fresh validation against the current parent/source identity through the existing authorized admission path. | HOLD on stale inputs, incomplete evidence or missing authority. |

The external host must obtain truthful declarations, establish dependency
coverage, authenticate evidence origin and capture the actual execution
environment. It must execute the required verification in order and bind
serialized admission to the current source and parent identities. Matching
hashes and a set of gate names do not attest execution, establish gate order
or eliminate changes after verification. A read-only preflight can identify
missing or inconsistent inputs; it cannot supply those host guarantees or
authorize a mutation or promotion.

[mop-composition-20261206]: https://github.com/hsoliwal/com.synexia/blob/43223a4d8673a6c9325de94c28685ee19d27f562/docs/M3-SCALE/invariants/SYNEXIA-MOP-SDK-CLOSURE-PREFLIGHT-1.md#combined-candidates-and-consumer-assumptions
[mop-context-access-20261206]: https://github.com/hsoliwal/com.synexia/blob/83d2d41ddb745b93d5808d7b489704148984255f/docs/M3-SCALE/invariants/mop-scaffolding-20261206-v2/IMPLEMENTATION.md

Every target change still requires a Synexia-executed source-pinned recipe,
the exact qualified postimage, and independent M3JDK21 product-native
compile, API/ABI, jtreg, JNI/GC/platform and resource/performance tests
where relevant. Maintain upstream license notices, full-history additive
superset custody and precise NOT_RUN/HOLD dispositions.

## FLLDCIM agent handoff and context projection (non-executable scaffold)

**Purpose:** make the existing M3Scale **LLDCIM/FLLDCIM** and MOP bidirectional scope law immediately usable by a limited-context agent working on the **integrated M3JDK21 JDK product**, without creating a new schema, coding agent, pipeline, source-transformer, proof store, or product-side recipe. This section is explanatory. It is subordinate to the [locked Synexia M3Scale v3.3](https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/M3Scale.txt), the [single canonical MOP SDK rule](https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/invariants/SYNEXIA-MOP-SDK-CORE-INVARIANTS-1.md), and the [existing bidirectional recipe ladder](https://github.com/hsoliwal/com.synexia/blob/develop/docs/M3-SCALE/M3-BIDIRECTIONAL-RECIPE-LADDER.md). The original M3Scale v3.0 witness already established depth-first decomposition, leaf-first verification, deterministic shard assignment, hash-bound context and ordered tool gates. No canon revision is implied by this scaffold.

### Scaffold: two directions, one evidence graph

```text
Task / actual failure / existing product feature
   |
   v   DOWN: expand ONLY as far as needed to identify bounded owners
repository (exact commit, tree, branch/history coverage)
 -> JDK build or runtime module + public/ABI/native contract
 -> package/interface and actual reverse consumers
 -> source file/class (exact Git blob, path, origin)
 -> method/member/native symbol (signatures and observable effects)
 -> behavioral atom / diagnostic / typed unresolved residue
   |
   +--- known mechanical fix? -> existing source-sealed Synexia recipe candidate
   +--- unresolved meaning?   -> typed LLM candidate, never accepted directly
   |
   v   UP: leaf-first proof, expand parent boundary when necessary
leaf diff + exact postimage identity
 -> file contracts + tests
 -> caller/callee / package/interface closure
 -> module compilation and native/JNI/GC contracts as applicable
 -> JDK source-built tests / selected runtime / installed image
 -> independent release/receiving gates, or explicit HOLD
```

**Forward** is *decomposition into source-bounded evidence*, not permission to mutate every leaf. **Backward** is *proof-bearing recomposition up the dependency graph*, not an undo operation or automatic reconstruction of missing code. Where a caller, JNI/native effect, reflection, serialization, concurrency or API overload crosses the selected parent, reopen downward inventory of that affected boundary; the hierarchy is not a substitute for a resolved dependency graph.

### Bounded context projection: compress the view, never the source of truth

An agent's working context is an **ephemeral projection** of existing evidence, not the canonical state. Its minimum handoff must identify the existing owner and addressable source, using the already-approved Synexia task-packet and output contracts rather than inventing a competing protocol. Include:

1. **Source identity:** repository, exact HEAD/tree, file/blob and applicable parent/merge-PR references. Currentness and history coverage are separate fields; a previous PASS on another commit is STALE.
2. **Contract/owner:** module, original JDK class or JNI symbol, public/protected API/ABI and observable effects, dependency closure, rejected replacements and preserved historical capabilities.
3. **Frontier:** which parent/children were inventoried, which atoms are mechanically recognized, which paths remain unexamined, which typed residue needs human or LLM reasoning.
4. **Proof state:** exact compiler/test/build/log evidence links, executed commands and results, missing external gates, refusal reasons, bounded run budget, last fully sealed checkpoint.
5. **Next smallest action:** the source-bounded leaf or newly affected parent and the single test/receipt needed to advance it. Missing pointers or stale inputs -> **HOLD**, not inferred reconstruction.

A short projection can refer back to full source, commits and receipts. That is **reopenable context**, *not* mathematically lossless compression or unlimited generation of new truths. Do not claim that an omitted branch has been inspected. An unbounded philosophical "infinite climb" is **not** an instruction to execute infinitely: all engine passes are bounded, checkpoints explicit and replay source-fresh.

### Reconcile contextual signals before promoting a result

For each M3JDK21 module, apply the same MOP and FLLDCIM rule when the original reference
is missing. Reduce a large corpus to source-linked observations on the CPU. Group copies
by underlying observation, even when they have different paths, names or summary levels.
Retain independent support, contradiction and missing evidence separately. Reopen the leaf
when its source, version, dependency or governing contract changes.

SALM keeps signal strength, context weight and verification status separate. CPULLM may
rank the next check from these summaries. A new summary of existing observations adds
no independent witness. At each parent, retain the child identities, unresolved questions
and the next independent check. Agreement, a high score or a complete distance calculation
alone cannot promote a result. Missing required checks remain NOT_RUN and block promotion.

For example, one source metric projected into 65 weighted dimensions can amplify distance.
The caller owns provenance grouping. The comparator sees all declared dimensions. In
[the progressive signal contract](../test/jdk/jdk/m3/collections/ProgressiveSignalEvidenceContract.java),
reversing the ranking preference changes the candidate order. Independent verification
preserves the same canonical order across both preferences. A failing verifier leaves the
candidate uncertified. Retain both snapshots when they disagree. Even a certified order
answers only the comparator question for the specified pair and source version.

### M3JDK21 build-failure example: CPU first, model last

For a log that says `Installed source drift: .../ExpiringMapView.java`, BLLSE first recognizes the source-drift diagnostic (not the later generic exit code). PSE/CCPS compare the **actual** implicated Git blobs, changes, PRs and merge parents and establish whether the failure is stale receipt binding, legitimate source evolution, or a product regression. LSEM then identifies the owning source and dependency closure. A prior hash must **not** simply be replaced to produce a green check.

When a known exact-source repair exists, run the **existing Synexia recipe** and its negative/refusal fixtures; when no proven recipe matches, emit **typed semantic residue**. An LLM may offer a candidate but cannot assert a passing build or rewrite the canonical baseline. Independently run the ordered **diff -> linter/static -> compile -> configured tests -> required runtime/JNI/jtreg and receiving gates** on the exact postimage. Source IDs and raw logs remain addressable in Synexia's existing custody. The product receives only independently qualified JDK source/native postimages and product-native tests.

**Concrete stopping conditions:** explicit candidate-only/HOLD if source is stale, history or caller closure incomplete, no safe atomization exists, non-equivalent observations emerge, required verification is unexecuted, a recipe fails to reach a bounded fixed point, or source-built JDK qualification is missing. Do not rename HOLD to PASS because the scaffold, a PR, a checksum or the agent's answer looks complete.

### FLLDCIM handoff checklist (not a new mandatory artifact type)

Before handing to another agent, the answer must be able to resolve **"Which exact source? Which parent contract? Which verified leaf? Which original evidence? Which next gate? Who can promote?"** If a question cannot be answered from linked, current source or executed proof, label it UNKNOWN/NOT_RUN/HOLD. Parallelize independent immutable-source analysis; **serialize canonical promotion** via the actual repository's established owner. Preserve every accepted Java 21 and M3JDK21 capability; never delete, hide or silently supersede it.

This scaffold does **not** claim any leaf, file, parent, complete history or product release has been qualified. It changes no Java classes, JNI ABI, build scripts, task packet parser, tests, locked policy, or release criteria.
