# Source-bound Fenwick range-sum qualification — M3JDK21 public fork

**Authority:** hsoliwal/M3jdk21, existing draft PR #3708, head `0377567c4cbf2c58963480cfdd35a073895f4685`. This is a leaf repair to the original `jdk.m3.collections.range.LongFenwickTree`, not a replacement implementation or separate summarizer.

## Exact identities and original contract

- Source blob: `b8bec74ad4c7244ec93c51eea8fcfa04b0143089` for `src/jdk.m3.collections/share/classes/jdk/m3/collections/range/LongFenwickTree.java`.
- Qualified exact dependency blob: `88885dee31d90d4fc89af201a65e475e3f922117` for `src/jdk.m3.collections/share/classes/jdk/internal/m3/collections/range/LongSqrtDecomposition.java`.
- The existing Fenwick public API documents exact arithmetic and half-open range sums, with O(log n) prefix/range/add/set. Any correction must preserve public descriptors, point state, constructor behavior, `add`/`set` overflow refusal, and fast-path O(log n) behavior.
- Existing #3708 fixes atomic overflow in several collection update methods. Converge in that branch, not a parallel implementation. Do not edit historical installed-source SHA256 receipts or change default/master.

## Independently falsifiable defect

For `values = [Long.MAX_VALUE, 0, 1, -1]`, construction succeeds. The exact mathematical interval `[1,3)` equals `1`. Existing `rangeSum` evaluates `prefixSum(3)` and `prefixSum(1)` before subtracting; `prefixSum(3)` attempts `Long.MAX_VALUE + 1` and throws, although the requested interval is representable. That is a false overflow refusal.

## Candidate residual and acceptance

Retain the original fast path for representable prefix expressions. On `ArithmeticException`, recompute the **same O(log n) Fenwick prefix difference** using a signed two-lane 128-bit accumulator with 64-bit carry/borrow. Convert to signed long only if upper lane equals sign-extension of the lower lane; otherwise rethrow the original overflow. No BigInteger in production, no point scanning, no persistent allocation, and no source/API changes outside the owning method. A documented failure-only fallback is an explicit performance tradeoff; ordinary inputs remain the original O(log n) path.

Independent jtreg-shaped regression compares all subranges on hundreds of source-constructible deterministic arrays to an arbitrary-precision `BigInteger` oracle, including exact representable intervals with unrepresentable prefixes, truly unrepresentable intervals, negative values, boundary and invalid ranges. The unchanged source must RED, the candidate must GREEN; strict Java21 lint/compile then tests normal and `-Xint`, repeat proof byte-identical and public `javap` descriptors unchanged.

**Gates:** docs → patch/diff → lint → javac → tests → runtime. Native jtreg/JDK image/JNI/Maven installed-source audit/hosted CI/CPULLM remain NOT_RUN until genuinely executed. No source write or PR amendment before RED/GREEN and source hash readback.
