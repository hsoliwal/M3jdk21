# M3 Category-first Recipe Admission — 2026-12-04

This is an additive tooling crate: canonical authoring in the private Synexia convergence
workspace, reviewed byte-identical receiving data/tooling in public M3JDK21.
It does not modify java.base, JNI/HotSpot symbols, the installed JDK image or an Eclipse API.

## Mechanical workflow

Inventory file and owner, freeze source Git blob and public/JNI contract, review problem
category and alternatives, choose the existing owner where possible, create/improve a
reusable Maven recipe, then run deterministic compiler/JUnit and required native/runtime
gates. One file may be mutated at a time; independent discovery may fan out and evidence
must fan in by stable source identity. New algorithms need proven equivalence and
benchmark economics; no source-copy or promotion is authorized by a catalogue row.

The machine catalogue is catalogue/CATEGORY_REVIEW.tsv, 11 categories with observed Git
blob identities and explicit UNKNOWN_UNMEASURED cost states. They are source-identity
observations or HOLD/reference rows, not performance or product qualification claims.

The Java 21 M3CategoryDecisionRecipe validates exact TSV header/order, source owners,
Git blob pins, gate vocabulary and donor refusal; it exposes a sealed create-only
single-file receiver operation with dry-run, apply, fixed-point and drift refusal.

## Qualification

Run Maven JUnit: mvn -B -ntp -f pom.xml verify

Or strict standalone: javac --release 21 -Xlint:all -Werror, then run
com.m3.tooling.category.M3CategoryDecisionSelfTest.

Inspect: java com.m3.tooling.category.M3CategoryDecisionRecipe --verify catalogue/CATEGORY_REVIEW.tsv

Receive: --receive TSV RECEIVER_ROOT REVIEWED_SHA256 --dry-run (or --apply).
Never hand-repair generated receiver bytes: correct the recipe and rerun it.

## Canonical owners, not duplicate frameworks

Existing compiler/AST: M3AtomizeRecipe, M3PatternizeRecipe, M3RecipeMasteryLab, M3AST/JDT.
Existing collections: FilteredViews, FilteredMaps, CollectionViews, LongSortedViews,
PrimitiveSortedMultiMap, primitive index/mask owners. Existing job/resource/UI lanes:
Eclipse Jobs / ExecutorService, M3FS / EFS / IResource, Swing/SWT/Nebula/JNI viewport.
Challenge sites are used only as problem taxonomies. GitHub donor source requires a
separate immutable commit/file pin, license decision, contract diff and execution receipts.

## Evidence boundary

Source Git object readbacks are observed; Java 21 local compile, Maven JUnit, native parity
and installed-image qualification are separate receipts. A merged PR is not a test pass.
Existing catalogues and jobs must be reused; the new tool only validates their crosswalk.

OpenRewrite recipe model: https://docs.openrewrite.org/concepts-and-explanations/recipes
OpenRewrite recipe test guidance: https://docs.openrewrite.org/authoring-recipes/recipe-testing
Illustrative GitHub donor: https://github.com/TheAlgorithms/Java (MIT; still requires a pinned
commit and case-by-case adaptation; no algorithm source is copied here).
