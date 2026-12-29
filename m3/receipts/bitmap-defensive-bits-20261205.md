# M3JDK21 original-owner bitmap anti-alias receiving receipt

Scope: `jdk.m3.collections.LongBitmapFilterPlan.fromBits`.
M3JDK21 base `master@6bf94c8f50e17185e01e5709f9739855b8ac78a7`.
Canonical Synexia recipe `com.synexia.m3.LongBitmapDefensiveBits20261205`;
review PR https://github.com/hsoliwal/com.synexia/pull/20316.

Source preimage Git blob:
`1c43face133903af66e6d7c217f2c6d7847f09f8`
Source postimage Git blob:
`49796f9c33f48552d1fe27b538a9c06e59052788`
New original-owner jtreg Git blob:
`e2d9fdbe7efb68dda4c531ab5396babeeb1f57aa`

Problem: virtual `BitSet.clone()` can return the caller's same mutable object.
Virtual `BitSet.length()` can hide out-of-domain bit ordinals. The
existing filter plan claimed immutable selection. This was a reproducible
contract violation even with no race or concurrency.

Fix: allocate a fresh plain JDK `BitSet`, use `owned.or(accepted)` to
copy underlying words without virtual caller clone/get/length/iterator
calls, validate `owned.previousSetBit(Integer.MAX_VALUE)` against the original logical domain
before publication. No per-entry nodes, second value payload, public API
change, JNI callback, new backend or method renaming.

The source and new jtreg are exact canonical recipe postimages, not
unreviewed manual rewrites. Independently verify their Git blobs after
receiving. The jtreg contains hostile clone/length/nextSetBit/toLongArray
subclasses, a bounds bypass negative control and 600 seeded differential
projection/sorting rounds.

A self-contained Java 21 reproducer was executed locally with
`javac --release 21 -Xlint:all -Werror`; legacy virtual clone leaked
caller alias, fresh `BitSet.or` detached bits in both JIT and `-Xint`.
This does **not** establish whole-class or module correctness by itself.

Required exact-head gates: Synexia Maven/OpenRewrite recipe fixed point,
real source/module RED/GREEN, javap ABI parity, actual target jtreg,
retained `LongBitmapFilterPlanTrustedSelectionTest`, C17/checked-JNI
primitive mask parity, installed image and broader jtreg/JCK. Published
code is a review candidate until execution receipts satisfy these gates.
No `develop` rebase, force-push, protected merge or release claim.

Parallel original-owner PRs retained as independent source/evidence lanes:
#3590 direct int MAX_VALUE key refusal and #3588 sparse-set MAX_VALUE
key refusal; #3586 worker quiescence; #3591 Eclipse framework CI;
#3592 String gate sharding; #3583 collections source audit; #3564
String delimiter ownership. No existing PR is silently superseded or merged.

Algorithm category: logical-occurrence bitmap source ownership, primitive
slot masks, stable indexed filtering, and negative tests against hostile
virtual methods. External challenge sites are taxonomy only.

2026-12-05 correction: a real BitSet at Integer.MAX_VALUE has negative
length() due to int overflow. The highest-ordinal check refuses it.
The source and oracle seals above are revised candidates; the receiver
must not be updated until canonical SDK and real-owner verification pass.
