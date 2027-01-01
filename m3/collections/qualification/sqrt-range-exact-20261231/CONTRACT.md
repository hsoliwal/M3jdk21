# Original public-fork LongSqrtDecomposition exact range sums — 2026-12-31

Authority: hsoliwal/M3jdk21, existing draft PR #3708, branch `claude/m3jdk21-exact-updates-20261226`, source owner `src/jdk.m3.collections/share/classes/jdk/internal/m3/collections/range/LongSqrtDecomposition.java`. Original source Git blob `88885dee31d90d4fc89af201a65e475e3f922117`; root candidate head `6966b748dc1a4885a2e0becbc21ad7370dd24bd8`. No duplicate sqrt-decomposition implementation or parallel summarizer.

## Semantic skeleton and source-contract freeze

- Preserve constructors, package, exported methods, public `javap` descriptors, `values()`, `payloadBytes()`, `set`, `add`, `replaceExact`, and exact failure-atomic update semantics.
- `rangeSum(fromInclusive,toExclusive)` is the exact mathematical sum over a half-open interval **if representable in a signed long**. An unrepresentable intermediate partial accumulation is not a sufficient reason for refusal when the requested interval fits. Preserve invalid-range exception behavior and original empty-range result.
- Preserve the original no-extra-allocation fast path, decomposition into O(sqrt n) full blocks and boundary elements, and asymptotic complexity. Any rare overflow fallback may execute a second O(sqrt n) traversal with O(1) temporary primitive memory; use no `BigInteger` in production.
- The source's dual SPDX choice (`Apache-2.0 OR EPL-2.0`) and its donor lineage are preserved. `BigInteger` is permitted only in the test oracle.

## Independently reproducible RED

For a nine-element array `[Long.MAX_VALUE,0,0,1,0,0,-1,0,0]`, the constructor produces individually representable block sums `[MAX,1,-1]`, and `rangeSum(0,9)` mathematically equals MAX. The original implementation adds MAX then 1 with `Math.addExact` before consuming -1, resulting in a false `ArithmeticException`. A corresponding signed-MIN counterexample is a negative-path control. Execute a standalone original-class test first and preserve the failing log.

## Candidate and observer invariants

The ordinary original checked-addition loop remains untouched. On its `ArithmeticException`, compute the exact same block/point decomposition using 128-bit two's-complement signed high/low primitive lanes. Final result is accepted only when the high lane matches sign extension of the low lane; otherwise rethrow the captured original exception. No mutation or callbacks occur in either path. Other method behavior and public descriptors must remain identical. Overflow fallback is exception-path only.

## Ordered gates and admission

Documentation → independent RED → reversible patch/diff → whitespace + strict javac 21 lint → normal tests → `-Xint` tests → original receiving regression → public descriptors → fixed-point/replay → source-preimage guarded, single-writer GitHub draft admission → individual Google Drive byte-exact custody and remote readback. Preserve other PRs' `TEST.groups` edits and source-ledger HOLDs; do not merge. Full JDK/jtreg, JNI, Tycho/Maven/OpenRewrite, native runtime, CI, CPULLM/model inference remain NOT_RUN until executed. No altered installed-source digest ledgers.

SPSJ: SERIAL CONSTRUCTION → independent source-sealed PARALLEL ORCHESTRATION → deterministic SERIAL JOIN. First divergence and counterexample are recorded; tree path and reverse-consumer proof are required before release.
