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
```

The content-addressed `cache/blobs/<sha256>` contains only approved bytes. The matching
`cache/receipts/<source_id>.tsv` is create-only, carrying exact provenance. Downloads and
verification are bounded to 64 MiB per approved source and never import/execute source code.
Staging verifies both receipts and source bytes and publishes a fresh, non-overwritten pair of
`grammar.ebnf`, `lexicon.tsv`, and `SOURCES.tsv`. `compile` calls the existing
`GrammarImageTool` to produce `syntax.m3grammar` and `complete.m3image`.
Before calling the compiler it re-hashes the staged sources against `SOURCES.tsv`, refusing
any mutation or unrecognized dialect.

ANTLR `.g4`, Tree-sitter JS/JSON, Python PEG, RFC ABNF and schema sources may be fetched as
**reference-only byte artifacts** but are intentionally *not* compiled by this route. They need
versioned, differential-tested normalization adapters first. A grammar with non-LL(1) syntax
also stays with its authoritative parser; the existing M3 compiler refuses conflicts.

This is a transport/verification **data recipe**, not a source-rewrite recipe. Changes to Java
owners must still be generated and qualified through canonical Synexia Maven/OpenRewrite recipes.
No runtime network dependency, JNI ABI changes, Unicode override, or new public Java API.
