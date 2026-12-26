# Runtime recipe-home closure — current M3 String supersession

Status: current owner-hash refresh on M3JDK21 develop, 2026-12-26. The original target-specific closure was recorded against master `df532e779056dbec203dde20030657c3d144f5b5`.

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

Reusable recipe authorship continues to follow `m3/docs/SYNEXIA_CONVERGENCE_MODEL.md` and the
pinned Synexia canonical recipe-home manifest.

## Supersession rule

A historical recipe may recognize a removed owner as `superseded` only when its manifest names one
exact replacement path and exact Git blob identity. It must not recreate the historical owner,
mutate the replacement owner, or infer equivalence from names.

For this packet the admitted replacement is:

```text
src/java.base/share/classes/java/lang/MIndexString.java
  -> src/java.base/share/classes/java/lang/M3String.java
     Git blob 8a57ca4f085e4e8f1f1d9f2ec0fdb2fc5888597e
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


## Current owner source audit — 2026-12-26

The removed historical paths `src/java.base/share/classes/java/lang/MIndexString.java` and `m3/runtime-integration/tests/MIndexStringInvariant.java` both return 404 on the current develop tree. Their exact replacement owners are present: `M3String.java` Git blob `8a57ca4f085e4e8f1f1d9f2ec0fdb2fc5888597e` and `M3StringInvariant.java` Git blob `a39f876f0d3065d0754f8381e57aa097b6051e35`. The first pointer was the only mismatch found in this two-entry supersession manifest. The manifest and its exact-source test now point to current M3String; neither product source file changed.
