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
