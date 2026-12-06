<!-- SPDX-License-Identifier: Apache-2.0 -->
# M3JDK21 CPU summary tools (Java port)

Parentless Java 21 Maven project, JDK-only, package `jdk.m3.tooling.summary`. A port of the owner's
deterministic CPU summarizers (`tools-cpullm`): `cpu_summarizer_final.py`, `cpu_summarize_fractal.py`,
`cpu_summary_mix.py` and `cpu_summary_boundaries.py`. Extractive, source-bound, zero model or network
calls. Not part of the JDK module graph and not added to `m3/pom.xml`; no product change.

| Python | Java |
|--------|------|
| `parse_units`, tokenizer, anchors, flags | `UnitParser`, `Lexicon`, `Unit` |
| ten lanes, `_feature_bundle` | `TermStats`, `LexicalLanes`, `SpectralLanes`, `SignalLanes`, `FeatureBundle` |
| `summarize_receipt` (selection, receipt) | `CpuSummarizer`, `Ensemble`, `KlCoverage`, `ReceiptRows`, `SummaryConfig` |
| `cpu_summarize_fractal` | `FractalSummarizer`, `FractalChunker`, `SummaryTree`, `FractalFacets` |
| `cpu_summary_mix` | `RankFusionMix`, `Rational` |
| `cpu_summary_boundaries` | `TextUnits` |

`jdk.m3.llm.summary.LuhnSummary` (product module) ports `cpullm_opdag.luhn`, a different algorithm from
the Luhn lane here; it is not duplicated. `PyText.isSpace` uses its whitespace table.

## Build and run

```sh
mvn -B -o -f m3/tooling/mop-cpu-summary/pom.xml verify
J="java --enable-preview --enable-native-access=ALL-UNNAMED -jar m3/tooling/mop-cpu-summary/target/m3-cpu-summary-0.1.0-SNAPSHOT.jar"
$J final notes.md --target 9 --query "build failure" --json   # cpu_summarizer_final.py flags
$J mix notes.md --query "rename Strng" --target 3 --json       # cpu_summary_mix.py flags
$J fractal notes.md --ratio 0.28 --format json                 # cpu_summarize_fractal.py flags
$J final --self-test; $J mix --self-test; $J fractal --self-test; $J boundaries --self-test
```

Output bytes equal the Python tools' output (JSON key order, float `repr`, `round(x, 12)`, escapes,
platform newline translation of `print`).

## Determinism and CPython parity

* Iteration order follows the Python dict insertion order wherever it feeds floating-point
  accumulation; sorts carry explicit tie-breaks; string sorts use code-point order.
* `sum()` is CPython 3.12+'s Neumaier compensated sum (`PyFloat.Sum`); `\s \d \w \b` use Python's
  Unicode classes (`PyRegex`); offsets and lengths are code points.
* CPython's `math.log/sin/cos` and float `**` call the platform C libm, whose last bit differs from
  `StrictMath`. `NativeLibm` binds the same C functions (Windows `ucrtbase`, else the default C
  library) through the FFM API, a JDK 21 preview: run with `--enable-preview`. Without it the tools
  fall back to `StrictMath` (deterministic, not bit-identical to CPython). Property
  `jdk.m3.tooling.summary.libm=auto|native|java`.
* `facets_db` returns in-memory rows (`FractalFacets.FacetTables`) instead of an SQLite connection.
* Python's `--boundary none` raises `UnboundLocalError`; the Java port fails the same way (exit 1).

Files translated closely from the owner's Python carry `SPDX-License-Identifier: Apache-2.0 OR EPL-2.0`
(the license of `cpu_summary_mix.py`); new infrastructure files carry `Apache-2.0`.
