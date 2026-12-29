# Historical canonical SDK and current M3String source custody

The original SDK packet and receiver snapshot are immutable at
`243f680c10c3618aadecf968b27696ff7cfdddb4`. All 24 canonical authoring-copy blobs
(including the source workflow) and eight receiver blobs match the original
source binding at that commit. Naming/reseal and workflow consolidation
subsequently changed the active working copy. The original exact-source
qualifier is deliberately executed from the immutable checkout rather than
being repinned to the changed working tree.

The historical job retains the original bounded hosted SDK compilation,
Maven tests, historical program replay, provider identity, original source
binding, storage/provenance guards and receipts. Its artifact name identifies
it as a historical replay: receipt fields describing "current" refer to that
historical checkout, not today's M3JDK21 head.

A separate current owner source custody job checks the exact PR head; it
runs the current char-array-copy recipe tests and both forward/reverse
superseding fixed points without touching the active product sources. It
verifies that both retired owner paths remain absent, that the current
owner and test blob match the current manifest and Git checkout, and that
the worktree stays clean. The current M3String source seal's lineage is
maintained by the current manifest and is not written into the historical
SDK binding.

The current job does not qualify the altered live mirror of the named SDK,
compile the entire current Java base module, qualify JNI/runtime behavior,
or advance a phase. Those require separate current SDK/runtime successor
qualification. The historical gate and live recipe gate must both pass;
neither substitutes for a product build.
