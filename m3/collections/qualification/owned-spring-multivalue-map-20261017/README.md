# Owned M3 Spring map-of-lists implementation

`com.m3.collections.spring.M3MultiValueMap` directly implements Spring6.2.0 `MultiValueMap`. M3LinkedHashMap owns the indexed directory; M3ArrayList owns every mutable list created internally. Caller-supplied lists remain aliased. The independently owned `M3SingleValueMapView` implements the live scalar view and creates its own serializable immutable one-element array lists. No Spring implementation superclass, delegate or helper instance supplies collection behavior.

Includes default/expected-size/Map-copy construction, insertion order, null/empty-list distinctions, full multi-value operations, selective Map dispatch, live Map views, shallow clone, independent deep copies and own object-graph serialization. Existing provider-backed public factories remain unchanged until a separately qualified compatible migration; this PR does not relabel those adapters as owned bodies.

Root executed strictJava21 compilation and real-provider comparisons:142077checks,5234paired operations,5000fixed-seed random operations; alias/callback/view/singleton/copy/serialization cases. Six concrete provider boundaries are recorded: main/scalar structural-forEach traces, created-list empty-addAll and replaceAll iterator epochs, exceptional sublist removeIf state and structural predicate callback timing. The selected M3-backed real provider protocol is compared strictly for Map structural-forEach. ArrayList differences remain explicit M3-owned-list behavior; this is not concrete LinkedMultiValueMap parity. Independent source review also exposed singleton flags/hash-callback and iterator-removal gaps; a real narrow discriminator failed before refinement and now passes. Own serialized wire/class identity and capacity behavior are not promised. Performance has not been benchmarked.

The unchanged canonical Synexia Java snapshot engine receives exact tested source bytes. Two real OpenRewrite tests pass with16subset/order states, fresh marker-free replay, fixed points and6refusals. PlainText receiving mode provides custody; actual strictcompile/runtime evidence is separate. `verify.py` checks source/template custody before and after qualification.

Workflow compiles the current core plus the owned sources and executes the same oracle against the real pinned provider. Changes to shared core owners trigger it. Hosted CI and independent source review remain pending. This is one Spring capability toward the full five-library M3 superset, which remains unfinished.

## Exact scalar-view successor (current merged implementation)

The original source-receipt, recipe manifest, template, provider oracle and
OpenRewrite tests remain unmodified. The separate receiving verifier now
replays the two exact accepted source changes from the historical template:

| Stage | Source commit / attribution | SHA-256 |
|---|---|---|
| Original template | original recipe | `9b5fca3e124034c6e1994cc3f97339e0c98159a77db2706298024b526e434211` |
| Widened Map target | `55da0724705766ba41304a1b11d38ea7a43c16a0`; named postimage at `fe35ea98841157594d9aeac71c734b2476d07da4` | `81b405b382a65ab16edeca1742463f8a74b2d96dbd0c6320da802f02af0b2a71` |
| Published constructor ABI restored | `ed13ccd2c4d14341b7e4f72f01efc69a3fd43140`, merge-loss leaf 59 | `18a3033d9ca1b89a279349837e83ec64a2bf16c8ba3e0d922f27c444312306e5` |

The corresponding Git blobs are `079aa032ead204e828a684ad896bfaed825ba726`,
`ab4ffb7245687d4f837d969bd719c7a5a142fc39` and `8d018fcaa9189d790eeecd4fa6b8f218131cd5ed`. The historical template is never
changed; each exact stage and unique edit anchor are verified, then the live
owner must equal the complete result. The other two files still match their
original templates. The original leaf-59 proof is documented in
`m3/collections/qualification/mergeloss2-20261107/GATES.tsv` (strict javac and
142,077 provider checks; actual restored constructor ABI probe). These are
historical results, not a new run. The existing hosted gate still must
qualify the original recipe and the current runtime owners.
