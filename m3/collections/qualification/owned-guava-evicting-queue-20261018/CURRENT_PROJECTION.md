# Current JDK receiving successor: queue + index-mask projection

The immutable original queue packet is at `64bff99374862f0231b08e397f49fe76440b3c0c`.
Its original manifest binds 180 sources; the original verifier checks that
checkout and the exact Guava 33.4.8-jre JAR before and after this successor.
No historical source-binding or expected protocol result is rewritten.

The current owner differs from the original by exactly five naming edits:
one package declaration and the four occurrences of the private
`copyInto(` helper, now `copyRingInto(`. The current public mask owner
is `jdk.m3.collections.IndexMaskCompactor` and the current native C file
exports that owner. The receiver materializes the original four proof
sources in a temporary directory, with one surface class-name substitution
and nine mask-owner substitutions in the projection fixture. All other
proof bytes are retained.

Strict Java 21 / GCC compilation and all seven runtime profiles run against
the current queue owner and current JDK mask owner, including required real
JNI, original complete protocol/surface/projection comparisons and the
serialization regression. Independent compiler and runtime tasks run in a
bounded pool of up to four workers; every task must return success. The
current source (including the public mask owner's `PrimitiveKind` dependency)
and native blob IDs and current commit are printed in the log.
The original provider comparison, regression counts, and all 180 source
bindings remain unchanged.

**Scope:** additive current queue/mask qualification only. This does not
replace, mark green, or weaken the existing whole-source, standalone Maven
module, or recipe receiving jobs. Those jobs still require their own
relocation convergence. It does not claim the entire collections module or
full M3JDK21 build has passed. Hosted execution is required before claiming
this successor passes.

## Hosted follow-up

The first successor job verified the historical packet (`source_custody: PASS`,
180 rows, exact provider), the five owner naming edits and the relocated current
mask-owner blobs before failing strict `javac`: `IndexMaskCompactor` now exposes
`firstEqualBits(PrimitiveKind, ...)`. Include and bind the real same-package
`PrimitiveKind.java` source in the selected compile, not a stub or a relaxed lint
rule. Runtime qualification remains pending the next hosted run.

The bitmap receiver's actual hosted `javac` diagnostic subsequently established
the next same-package dependency: `PrimitiveKind.java:347/348` calls
`DenseHash.mix(int/long)`. The real `DenseHash.java` has no non-JDK dependencies.
This receiver now binds all three current mask-related source files and compiles
them together with strict lint; no replacement class or stub is introduced.
