<!-- SPDX-License-Identifier: Apache-2.0 -->
# M3JDK specification source supply (offline-first data recipe)

**Purpose:** approved upstream source acquisition **only**; the authoritative runtime remains
`src/java.base/share/classes/jdk/m3/regexcursor/{GrammarSpecification,GrammarImageTool}`.
This recipe does **not** implement a second regex interpreter, parser, String store, or grammar
registry. It does not download at startup or while matching an input string.

Supported acquisition providers: pinned GitHub Git commits (raw text), Hugging Face dataset and
model snapshots (official `hf` CLI), Kaggle exact numbered dataset versions (official `kaggle`
CLI), and a deliberately limited allowlist of official HTTPS standards hosts. Repo revisions must
be full 40-hex commit IDs. Every byte is checked against a separately reviewed SHA-256; the
source ID also carries language, grammar version, format, license, attribution, and an HTTPS
rights-evidence URL. Kaggle ZIP entries are selected exactly and individually, not unzipped
wholesale. Provider credentials belong to the provider CLI environment, never the manifest.

## Review, acquire, compile

Make a 15-column UTF-8 TSV manifest with **one approved row per source** and header:

```text
source_id\tprovider\trepository\trevision\tfile\tformat\tlanguage\tlanguage_version\tsha256\tmax_bytes\tlicense\tattribution\trights_url\tsource_url\tapproval
```

(The header above uses literal tabs in the actual TSV; `\t` is used here for readability.)
`approval=APPROVED` means an operator reviewed the exact artifact and its redistribution terms;
Hub/Kaggle metadata is not itself permission. Unapproved discoveries remain in the existing
M3Lexicon `REFERENCE_ONLY` catalogue, not this admission manifest.

```bash
# Completely offline: the operator supplies approved snapshot files named by source_id.
python3 -I make/m3/spec-supply/spec_supply.py verify approved.tsv incoming/ cache/
# Optional network acquisition of the exact same reviewed snapshots:
python3 -I make/m3/spec-supply/spec_supply.py fetch approved.tsv cache/
# Only exact M3_EBNF + M3_LEXICON_TSV of one language/version may proceed:
python3 -I make/m3/spec-supply/spec_supply.py stage approved.tsv cache/ build/some-language/
# Run an M3JDK image containing the existing java.base compiler, not a second parser:
python3 -I make/m3/spec-supply/spec_supply.py compile build/some-language/ value --java /path/to/m3jdk/bin/java
# Hermetic recipe proof:
python3 -I -m unittest discover -s make/m3/spec-supply/tests -v
# Same hermetic proof through the Maven data-recipe module:
mvn -B -ntp -f make/m3/spec-supply/pom.xml verify
# An independently approved ANTLR4_G4 source produces a review candidate ONLY:
python3 -I make/m3/spec-supply/spec_supply.py adapt-antlr approved-antlr.tsv cache/ lexer-candidates.json
```

The content-addressed `cache/blobs/<sha256>` contains only approved bytes. The matching
`cache/receipts/<source_id>.tsv` is create-only, carrying exact provenance. Downloads and
verification are bounded to 64 MiB per approved source, at most 256 source rows,
and an aggregate approved-source budget of 256 MiB. The implementation never
imports or executes downloaded grammar code. Case-fold-equivalent source IDs
are rejected so receipts retain their identities on case-insensitive filesystems.
Staging verifies both receipts and source bytes and publishes a fresh, non-overwritten pair of
`grammar.ebnf`, `lexicon.tsv`, and `SOURCES.tsv`. `compile` calls the existing
`GrammarImageTool` to produce `syntax.m3grammar` and `complete.m3image`.
Before calling the compiler it re-hashes the staged sources against `SOURCES.tsv`, refusing
any mutation or unrecognized dialect. The compiler runs from a private, second hash-checked
source copy and writes temporary output; admission checks the M3 image magic/version, raw
SHA-256 trailer and matching internal grammar fingerprints before create-only publishing the
two images and `COMPILED_IMAGES.tsv`. Existing output names (including symlinks) are refused.
This image-transport verification does not replace runtime `GrammarSpecification.fromImage`.
The build emits a `m3.image.receipt.v2` with a **start_rule** identity, the
original source-manifest hash, both image hashes, and their common grammar
fingerprint. This prevents replaying the same image as if it had been compiled
from another start nonterminal. After compilation, the caller-owned staging
inputs are compared byte-for-byte to the private compiler snapshot. If they
changed during execution, no images or receipt are published.

`verify-images STAGE START_RULE` is an offline, read-only re-admission gate:
it recomputes source/normalization hashes, checks both image seals and
fingerprints, and requires exactly the v2 receipt. Historical v1 receipts
can be checked for **transport integrity only** with the explicit
`--legacy-transport` option. Version 1 never records its start rule and
therefore cannot pass the default start-rule-bound admission gate. The
legacy opt-in does not certify grammar semantics or the original start rule.
A source file might still change after this check on a filesystem that
permits concurrent mutation; consumers must use a retained immutable build
artifact rather than re-reading mutable staging paths in the hot path.

ANTLR `.g4`, Tree-sitter JS/JSON, Python PEG, RFC ABNF and schema sources may be fetched as
**reference-only byte artifacts** but are intentionally *not* compiled by the raw
`stage` route. ANTLR4 has a candidate-only literal report. A strictly bounded
RFC 5234 / RFC 7405 literal-only ABNF subset has a **separate, complete-source,
fail-closed normalization** route; all other ABNF dialect features remain held.
Tree-sitter, PEG and general ANTLR still need independent semantic adapters.

### Conservative ANTLR4 literal candidates

`adapt-antlr` takes **one independently approved, version-pinned `ANTLR4_G4` source** that is
already in the content-addressed cache with its immutable receipt. It does not fetch anything
or execute any source grammar code. The adapter scans bounded UTF-8 ANTLR4 `grammar` or
`lexer grammar` statements, recognizes isolated uppercase lexer rules consisting only of
adjacent quoted, case-sensitive UTF-16 literals, and records a deterministic JSON report with
source SHA-256, named tokens and source declaration ordinals. It records ignored parser,
fragment, alternatives, lexer-command and character-class rules. Import directives, grammar
options/actions, lexical modes, missing/duplicate identifiers, duplicate UTF-16 literal
spellings and malformed source are refused.

Every output is **`REFERENCE_ONLY`**, even when every declared lexer rule is a standalone
literal. No source token IDs are assigned, no language-scoped canonical lexemes are interned,
and no `M3_LEXICON_TSV` is generated. Source declaration order is evidence, *not* a qualified
ANTLR lexing-priority or keyword-boundary proof. Full ANTLR parity requires a separately
compiled grammar/parser differential oracle, versioned Unicode/case-folding rules, lexer
modes and action/fragment semantics, and a canonical Synexia recipe before M3JDK admission.
 A grammar with non-LL(1) syntax
also stays with its authoritative parser; the existing M3 compiler refuses conflicts.

This is a transport/verification **data recipe**, not a source-rewrite recipe. Changes to Java
owners must still be generated and qualified through canonical Synexia Maven/OpenRewrite recipes.
No runtime network dependency, JNI ABI changes, Unicode override, or new public Java API.

### Security and build limitations

Only approved SHA-pinned bytes can enter the cache. Symlinked source files, symlinked cache
blobs/receipts, modified staged bytes, partial image seals, mismatching grammar fingerprints
and already published targets are refused. The `verify` command preflights the entire source
batch before writing any of its rows. Kaggle ZIP members are matched by exact path, must be
unique and have bounded decompressed size; archive failures are refusals, never source code
execution. Providers' CLIs are separate build-time tools, not dependencies of `java.base`.

**Transport bounds do not sandbox the external provider CLIs.** A Kaggle/Hugging Face command
may download a larger temporary archive/cache before the post-download size gate, so run it
with a disk quota, network policy and credentials scoped for the source. Neither `APPROVED`
nor SHA-256 automatically grants redistribution rights. Source licences, upstream component
notices, and terms must be reviewed by a responsible operator.

The Python tests use synthetic fixtures and provider-command stubs. They prove the local
admission and denial behaviour but **not** live provider downloads, Java 21 installed-image
execution, JCK/jtreg, parser equivalence, full JVM GC/JNI correctness or runtime speedups.

## Strict RFC 5234 / RFC 7405 ABNF literal-only executable subset

An approved `RFC_ABNF` source can be translated only when **every** rule consists
of case-sensitive printable US-ASCII `%s"..."` terminals, exact numeric sequences
`%xHH.HH`, `%dDD.DD`, `%b...`, punctuation-only implicitly case-insensitive
strings, references, concatenations and simple slash alternatives. The adapter
is a complete-source compiler, not an opportunistic token harvest. It refuses
folded/incremental rules, numeric ranges, Unicode/control values, epsilon,
optionality, variable/unbounded repetition, ABNF core-rule dependencies,
quoted case-insensitive alphabetic strings, ambiguous token prefixes,
non-consuming recursion, and
FIRST/FIRST conflicts. Rule names are case-insensitive as RFC 5234 requires,
normalized to lower case, with stable sorted literal IDs. Prefix-free literal
spelling is an **extra restriction** necessary to avoid an invented lexer
precedence. A caller still supplies authoritative exact token spans.

Exact positive repetition such as `3%s"x"` or `2item` is supported up to
128 occurrences per atom and becomes repeated M3 terminals/nonterminal
references. The `%i`/unprefixed case-insensitive checks are evaluated *after*
reading a repetition prefix: `3%i"abc"` **must be refused**, not silently
lowered to three case-sensitive occurrences. Zero repetition is still held
because the admitted subset has no epsilon language.

The accepted subset outputs M3's real `grammar.ebnf` and `lexicon.tsv`, plus
`source.abnf`, the original approved `SOURCES.tsv`, and a `DERIVATION.tsv`
binding the source SHA, adapter source SHA, derived output hashes, and start rule.
The `compile` command independently re-executes this normalization on a private
snapshot and compares the derived bytes before calling the **existing**
`GrammarImageTool`; the original ABNF cannot be replaced by an unrelated grammar.
The existing image checksum, version and grammar-fingerprint gates still apply.

```bash
# First: review the original ABNF, license and exact source_sha256 in approved.tsv
python3 -I make/m3/spec-supply/spec_supply.py verify approved.tsv incoming/ cache/
python3 -I make/m3/spec-supply/spec_supply.py adapt-abnf approved.tsv cache/ derived/ start
# Compile the original language subset into the installed M3JDK image:
python3 -I make/m3/spec-supply/spec_supply.py compile derived/ start --java /path/to/m3jdk/bin/java
# Independently re-admit the already compiled source/image receipts without
# network access, a JDK compiler invocation, or the original content cache:
python3 -I make/m3/spec-supply/spec_supply.py verify-images derived/ start
# Focused hermetic Python data-recipe proof (no third-party network):
python3 -I -m unittest discover -s make/m3/spec-supply/tests -v
# Additional cross-platform Java21 source-patch gate, full M3JDK checkout required:
mvn -B -ntp -f make/m3/spec-supply/pom.xml -Pm3-real-java-base-image-proof verify
```

The optional strict Java21 gate, implemented as a portable Python script, compiles **the actual M3JDK21 `regexcursor`
Java source files**, boots the **real** `GrammarImageTool` under a patched
`java.base`, compiles a synthetic Boolean ABNF grammar into sealed image bytes,
and executes `GrammarSpecification.fromImage` with positive, negative, token
classification and corrupt-image refusal oracles. It does not claim an installed
M3JDK image, all language grammar formats, or a platform/JNI performance pass.

Specification authority: RFC 5234 ABNF and RFC 7405 case-sensitive ABNF.
RFC 7405 defines `%s"..."` as case-sensitive but bare double-quoted strings
as case-insensitive. This is why the normalizer refuses ordinary alphabetic
quoted strings rather than changing their meaning.
