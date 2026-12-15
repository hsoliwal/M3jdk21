# Historical bitmap recipe and current receiving successor

Wave2's original fixed-point check failed because it applied the exact recipe
to a relocated path which no longer exists. The original template, recipe,
source hashes and ten temporary-receiver selftests are not changed.

The original owner and oracle were materialized at
`50e8292e4cb29f6f45c149ee8df10a2da029ff88`. The naming/reseal snapshot
`d64d47f5e063308aeaa6a8cee09d065a5dd49f92` contains the exact two current
recipe template blobs at the historical receiver paths. The receiver extracts
those Git objects into a temporary directory, runs the original check/apply/check,
and verifies both exact Git blob IDs and the absence of additional outputs.

The live owner moved through the trusted-selection restoration
`f339574be4984d45b172df8972d40487c38c55ea`, public naming
`86161fde738cafb5cbf3082ca9665f5280764d4a`, module move
`754d737f01eb89531eb2da2a7a1cb3637591e0bf`, offset state windows
`55eab7abcdc549d6f21e7b75ed3a181fc96ff252`, defensive BitSet ownership
`b6c8a1b713a26d27a99bc863de21306d932a6a36`, and maximum ordinal rejection
`5c8f1208a937cbe8175269034d137b5e74db8bac`. The last owner blob is
independently bound to the exact live owner. The historical oracle's 29
identifier substitutions (with its original PASS label restored) reproduce
the exact relocated oracle bytes. Other changes are refused; no historical
hash is replaced by the current owner hash.

Both source workflow jobs invoke historical replay. The bitmap-specific job
also compiles the actual selected Java dependencies with Java 21
`-Xlint:all -Werror` and the actual C mask owner with GCC warnings-as-errors
and UBSan; it runs the original deterministic algebra oracle in an empty
native-library directory and with verified real JNI, the existing offset
window oracle, and the new external BitSet/overflow receiver regression.
Compilation and independent runtime lanes run in parallel; each failure
is propagated. The arrays and full collections Maven gates are preserved
and run after the selected-source evidence so a later module failure cannot
hide that result.

This is a source-receiving repair, not a claim that the full M3JDK21 builds.
Hosted execution is required to qualify the new gate.

## Hosted follow-up

The Wave2 Java 21 historical fixed-point job passed. The bitmap receiver's
isolated current compile exposed two `cannot find symbol` diagnostics at
`PrimitiveKind.java:347/348`: the owner calls `DenseHash.mix(int/long)`.
The real same-package `DenseHash.java` has no non-JDK dependencies. Include
it in the selected Java 21 source closure and its PR trigger, while preserving
strict compiler and JNI/UBSan flags. Current runtime qualification remains
pending.
