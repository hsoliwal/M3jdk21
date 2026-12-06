<!-- SPDX-License-Identifier: Apache-2.0 -->
# M3JDK21 CpuLLM text tools (Java port, lane P3)

Parentless Java 21 Maven project, JDK-only, package `jdk.m3.tooling.cpullm.text`. It ports three of the
owner's deterministic CpuLLM tools (`tools-cpullm`) with byte-exact output parity against the Python originals:

| Python | Java |
|--------|------|
| `cpu_text_engine.py` (`TextEngine`, MCP adapters, CLI) | `TextEngine`, `FacetSql` (+ `SqlLexer`, `SqlParser`), `TextEngineCli` |
| `cpu_hybrid_rerank.py` (`CpuHybridReranker`, serialization) | `HybridReranker`, `ConceptAliases`, `Bm25`, `PyDecimal` |
| `cpu_web_search_summarize.py`, offline parts | `WebSearchSummarizer`, `WebSearchBackends`, `VisualEvidence`, `WebSearchCli`, `WebSelfTest` |
| CPython stdlib used by them | `PyHtmlParser` (`html.parser`), `HtmlUnescape` (`html.unescape`), `PyUrl` (`urllib.parse`), `PyJsonLoads`, `PyUnicode`, `PyValues`, `PyDict`, `PyStrings`, `PySlice` |

`PyText`, `PyRegex`, `PyJson`, `PyFloat`, `PyIO`, `FractalChunker`, `FractalFacets`, `FractalSummarizer`,
`SummaryTree` and `TextUnits` are copied, with attribution, from the `cpu_summarize_fractal` /
`cpu_summary_boundaries` port on branch `mop/cpu-summary-java-20261206` (`edbbd81d0b4`); each file says what
changed. No class needs the FFM `NativeLibm` (these tools do no `log/sin/cos` in binary floating point).

## Build and run

```sh
mvn -B -o -f m3/tooling/mop-cpullm-text/pom.xml verify
J="java -jar m3/tooling/mop-cpullm-text/target/m3-cpullm-text-0.1.0-SNAPSHOT.jar"
$J text-engine A.md B.md                      # python cpu_text_engine.py A.md B.md
$J text-engine --self-test
$J web-search-summarize --from-file a.md --json --facets
$J web-search-summarize --self-test
$J hybrid-rerank --aliases concept_aliases.tsv --alias-sha256 <hex> --query "build failure" --chunks chunks.json
```

## Semantics and boundaries

* No network access. `WebSearchBackends.HttpGet` / `HttpGetJson` are the only effect leaves; the defaults
  refuse with an `OSError`. Pages, JSON payloads, caches and supplied sources are processed exactly as Python
  does; the CLI without `--from-file` therefore reports failed or skipped lanes instead of searching.
* `FacetSql` evaluates in memory the SQLite subset documented in its Javadoc (single-table `SELECT`, `WHERE`
  with affinity rules, `ORDER BY` incl. positions, `LIMIT/OFFSET`, `COUNT(*)`), with SQLite's error texts for
  missing tables/columns, out-of-range positions and multiple statements. Anything else throws
  `UnsupportedSqlException` (held, never approximated).
* Hybrid rerank arithmetic is 50-digit `ROUND_HALF_EVEN` decimal; `PyDecimal.ln` is correctly rounded (Ziv
  loop), matching `Decimal.ln()`. The default `concept_aliases.tsv` (SHA-256 `6db7d381...`) was not available;
  pass an explicit registry and SHA-256, as Python requires for a custom path. The default location is the
  system property `jdk.m3.tooling.cpullm.text.concept_aliases` (else `./concept_aliases.tsv`).
* Python 3.15 uses Unicode 17.0, Java 21 Unicode 15.0. `PyUnicode` loads CPython-generated tables for
  `casefold`, `isalnum` and the NFKC code points Java 21 does not know (`py-*.txt`, `Unicode-3.0` data).
  Reordering/composition of marks added after Unicode 15.0 still follows Java 21.
* HTML5 named entities: `py-html5-entities.txt` (WHATWG list as shipped in CPython, `CC-BY-4.0` data).
* argparse is emulated for exact option names; unique-prefix abbreviations are not.

Files translated from the owner's Python carry `SPDX-License-Identifier: Apache-2.0` (the three sources carry
no SPDX header); copied files keep their original identifier.
