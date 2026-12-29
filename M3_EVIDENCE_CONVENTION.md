# M3 Repository Evidence Convention

<!-- M3-REPOSITORY-EVIDENCE-CONVENTION-2026-12-23-1 -->

This is a repository-local process pointer, not a certification that the repository has been inventoried, atomized, tested, licensed, built or validated.

## Custody and scope
- Preserve this repository's own source, documentation, images, diagrams, generated artifacts, fixtures, logs, reports and history.
- Keep project-specific evidence here; do not copy unrelated project data from another repository.
- Preserve public APIs, observable behavior, provenance, license/NOTICE obligations and accepted fork-specific functionality.
- Use additive changes. Never rebase or force-push the default branch, erase evidence, silently overwrite artifacts or infer deletion from absence.
- Register generated/imported images and artifacts with stable IDs, paths, media types, origins, rights/licences, purpose and SHA-256. Preserve editable diagram sources.

## Stable evidence
For each bounded task, record as applicable:
1. Task/requirement IDs, scope, exclusions, acceptance criteria, owner, dependencies and decisions.
2. Source repository/ref/commit, path and blob hash, upstream origin, licence/SPDX/NOTICE, derivation and transformation.
3. Current and target architecture, visuals, editable diagrams and artifact catalogue.
4. Traceability: requirement -> source/atom -> recipe/change -> test -> result -> claim/artifact.
5. Exact verification command, environment, input revision, logs/artifacts, exit status and timestamp. Use PASS, FAIL, BLOCKED or NOT_RUN; unexecuted gates are NOT_RUN.
6. Recovery checkpoint with baseline/working refs, changed files, hashes, unresolved obligations and next safe step.
7. A pitch-claim ledger that separates observed facts, implemented behavior and proposals; unsupported claims stay on hold.

## M3 / MOP gates
Work downward by bounded unit and promote upward only after child proofs pass. Use canonical recipe-first transformations; prefer Maven/OpenRewrite where appropriate. Fix recipe defects in the recipe, add regression tests, replay on affected copies and demonstrate second-pass fixed point. Do not hand-edit generated output or treat hashes/model explanations as equivalence proofs.

Order gates: inventory/provenance -> contract/task packet -> diff -> lint/static analysis -> compile -> tests -> runtime/native/integration -> replay/fixed point -> independent review -> serial admission. An unavailable runner or log is BLOCKED/NOT_RUN, never inferred PASS.

## Suggested deposit contents
README/index; requirements; source/provenance registry; architecture and editable visual assets; traceability; test plan/results and CI receipts; artifact manifest; claim/decision log; recovery checkpoint.

Use existing canonical registries rather than creating duplicates. Reusable transformation recipes remain in the designated Synexia owner workspace; each target repository owns its own qualified postimages and evidence. Existing repo instructions, security policies, rights constraints and owner decisions take precedence. This convention alone does not authorize source changes or certify repository contents.
