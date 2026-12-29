# Runtime recipe-home closure — current M3 String supersession

Status: candidate target-specific closure on exact M3JDK21 master `df532e779056dbec203dde20030657c3d144f5b5`.

## Purpose

Close two current receiver/infrastructure failures without moving JDK runtime ownership into Synexia:

1. the historical char-array-copy recipe still requires the removed
   `src/java.base/share/classes/java/lang/MIndexString.java` owner even though current M3JDK21
   has superseded it with `M3String.java`;
2. the Synexia recipe-home workflow executes `git diff --check origin/master...HEAD` after a
   depth-1 checkout, so the merge-base history may be unavailable.

## Ownership

The char-array-copy recipe is target-specific JDK runtime custody. It remains M3JDK21-owned because
its semantics depend on exact `java.lang.String`/M3 String product state and target runtime tests.
This does not create a second canonical reusable Synexia recipe family.

Reusable recipe authorship continues to follow `m3/docs/M3_CONVERGENCE_MODEL.md` and the
pinned Synexia canonical recipe-home manifest.

## Supersession rule

A historical recipe may recognize a removed owner as `superseded` only when its manifest names one
exact replacement path and exact Git blob identity. It must not recreate the historical owner,
mutate the replacement owner, or infer equivalence from names.

For this packet the admitted replacement is:

```text
src/java.base/share/classes/java/lang/MIndexString.java
  -> src/java.base/share/classes/java/lang/M3String.java
     Git blob bcbe4d4da2903dc27ad65155aa5d632c0c57c759
```

If the replacement path/blob drifts, the historical recipe fails closed.

## CI history rule

The recipe-home workflow must fetch sufficient Git history before computing a merge base. The
workflow change does not weaken `git diff --check`; it makes the existing check executable.

## Acceptance

- historical before/after transforms remain reversible in isolated fixtures;
- current canonical tree reports `superseded` and performs zero writes;
- missing/wrong replacement owner refuses;
- unknown source drift refuses;
- recipe-home policy tests run after a valid diff-hygiene step;
- no public JDK API, native ABI, coverage threshold, existing test, or Synexia canonical owner changes.

## Subsequent merged-owner receipt — 2026-12-15

The foundation gate failed closed at `apply.py --check` on the stale exact
`8ddd767e9198f5716ebde4aada80b91591125d9d` owner seal. At examined master
`7b40492b4632bff4bceb86e6f6d115f0a4d76aa0`, the replacement source is
`d0420ab1eac42f22351c411aa9b6f1c69bffdb52` from commit `5503666a743ba36d74e8513ddce1a16f7886a88f`.

The manifest retains every earlier receipt and appends the 16 exact
M3String path-history blobs returned from that sealed predecessor through the
current owner. Each source was fetched at its recorded commit. The complete
`M3String.getChars(int, int, char[], int)` forwarding body is byte-identical
across all 17 inspected versions. The delegated `M3StringOwner.getChars`
body is also byte-identical between parent seal and examined master (owner blobs
`329c0ba4d3751a2d76d686237439a2f94831658e` and `20765665af34cb50d962da5a15df746653c5730a`).
The invariant test owner retains its existing blob `a39f876f0d3065d0754f8381e57aa097b6051e35`.

This is attribution and source-identity evidence, not behavioral proof. The
existing fail-closed check, historical reversal, unknown/missing-owner and
symlink tests are unchanged; the lineage assertion checks ordered commit/blob
pairs and the active seal. All runtime and full JDK gates remain required.

## Subsequent owner receipt — 2026-12-17

The replacement source is now
`410f1b2d147b6d1986c9e9b53fc2a826945dbabd` from commit `26187110b17f343702e06445956356d3318ca3ed`.
The manifest keeps every earlier receipt and appends this one. In `M3String.java`
the commit changes only `CharsSpliterator.forEachRemaining`: it stores the end
index before it calls the action, so the same chars are not delivered again after
an action threw an exception. The `M3String.getChars(int, int, char[], int)`
forwarding body is byte-identical to the one in
`d0420ab1eac42f22351c411aa9b6f1c69bffdb52`. `M3StringOwner.java` keeps blob
`20765665af34cb50d962da5a15df746653c5730a` and the invariant test owner keeps
`a39f876f0d3065d0754f8381e57aa097b6051e35`.

This is source-identity evidence. The full JDK gate is pending.

## Subsequent owner receipts — 2026-12-18

Further versions of the replacement source, in commit order; the last one is the active seal:

- `d0e5450979819d46ef3ba057afc7dba4263439b6`
  from commit `f10f0af1b28b885a99c86bd3239c5616d80d8b68`
- `346cfcb17b72bb8e06648004fd5e2b91183ce100`
  from commit `51fff3422124b935bd9842925adcc84562912f34`
- `7c873e121509b3b6431ab522b1dab0aa1e6907e3`
  from commit `b465ddea325ad89b7a716936e6fd7055febf9ff6`
- `1e387486e5a3629f95d11e1bbeb033bbda5ad13d`
  from commit `8362977e134151ead229e6161783bd05982cc2d3`
- `0347dd51a69c513c0f0fd3c0c7b3650cdfe899b4`
  from commit `7250c96f96c90bc2f5336c4ac1a9d85e03054e02`
- `9de5cc32ece2d76f6c9bd9a24f0aeba82834842b`
  from commit `5afe24100b067f30c870f4d73e5b7ea96586a942`
- `a34d48c8acc452cabfe371f286225f7d3faab6e5`
  from commit `9d5ff214d4648aaf5f6ced8220b7e8d31d551c34`

The manifest keeps every earlier receipt and appends these. In `M3String.java` the
commits change only the thread-local mark `ADMITTING` and its use: after an admission it
is set to false and is no longer removed, because removing it made a new entry for each
String, and the new `unadmitted(char[], int)` sets it while it makes the reversed pieces
of a builder, which are admitted when a String of the builder is asked for.
The `M3String.getChars(int, int, char[], int)` forwarding body is byte-identical to the
one in `410f1b2d147b6d1986c9e9b53fc2a826945dbabd`, and `M3StringOwner.java` keeps blob
`20765665af34cb50d962da5a15df746653c5730a`.

This is source-identity evidence. The full JDK gate is pending.
