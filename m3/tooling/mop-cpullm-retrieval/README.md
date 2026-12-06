<!-- SPDX-License-Identifier: Apache-2.0 -->
# CpuLLM retrieval (Java port)

Parentless Java 21 Maven project, JDK-only, package `jdk.m3.tooling.cpullm.retrieval`. A port of the owner's
deterministic structure-aware BM25 retrieval `cpu_bm25_retrieve.py` (CpuLLM suite of 2026-11-17, sha256
`f58016d25ff682c4adf2386190b971906e9af4293baf600547011b22ee0fc88d`; the file carries no SPDX header).
Zero model or network calls. Not part of the JDK module graph and not added to `m3/pom.xml`.

Placement: under the M3JDK21 clean-output rule this tool engine belongs in `hsoliwal/com.synexia`
(`synexia-cpullm`); it is built here only for parity work and is to be relocated by the relocation lane.

| Python (`cpu_bm25_retrieve.py`) | Java |
|---------------------------------|------|
| `tokenize` | `Bm25Tokenizer` (`PyUnicode`: NFKC, casefold, category, Unicode 17.0 deltas) |
| `build_bm25_index`, `search_bm25`, `expand_retrieval_context`, `canonical_index_bytes`, `bm25_index_sha256` | `Bm25Retrieve` |
| `json.dumps(..., sort_keys=True, separators=(",", ":"))`, `json.loads` | `PyJson` |
| `repr(float)`, `round(x, n)` | `PyFloat` |
| `math.log` | `Libm` / `NativeLibm` |
| `TypeError` / `ValueError` text | `PyError` |

## Build and run

```sh
mvn -B -o -f m3/tooling/mop-cpullm-retrieval/pom.xml verify
J="java --enable-preview --enable-native-access=ALL-UNNAMED -jar m3/tooling/mop-cpullm-retrieval/target/m3-cpullm-retrieval-0.1.0-SNAPSHOT.jar"
$J bm25-index chunks.json; $J bm25-search chunks.json "quick brown fox" 5; $J --self-test; $J libm
$J bm25-parity cases.json java.jsonl     # same lines as: cd <tools-cpullm> && python -B tools/bm25_oracle.py cases.json py.jsonl
```

Every class except `NativeLibm` compiles with `-Xlint:all -Werror` and no preview; `NativeLibm` alone uses the
JDK 21 preview FFM API (second compiler execution, `-Xlint:all,-preview -Werror`).

## CPython parity

* Index bytes, result rows and error text equal the Python module's (`tools/bm25_oracle.py` driver; fixtures
  from `tools/gen_bm25_cases.py`; `src/test/resources` keeps 49 cases and the SHA-256 of each oracle line).
* `math.log`: CPython calls the platform C libm. On the idf domain (N <= 3000, 0 <= df <= N; 4,504,500 values)
  the Windows UCRT result differs from `StrictMath.log` 333,843 times and from `Math.log` 8,150 times, so
  `NativeLibm` binds the C `log` (run with `--enable-preview`); without it `StrictMath` is used and
  `Libm.exact()` is false. Property `jdk.m3.tooling.cpullm.libm=auto|native|java`.
* Unicode: CPython 3.15.2 uses Unicode 17.0.0, JDK 21 Unicode 15.0. `PyUnicode` applies tables generated from
  the oracle (`tools/dump_unicode.py`, `tools/GenUnicodeTables.java`, `tools/gen_compose.py`,
  `tools/ComposeFilter.java`): full casefold (1,585 code points), category major class for code points the JDK
  does not know (74 ranges), 37 single-code-point NFKC mappings and 20 new canonical compositions. The tokenizer
  matches CPython on every code point `c`, `c + "a"` and `c + c` (3,336,192 inputs; `tools/tok_oracle.py`,
  `tools/TokCheck.java`). Longer sequences mixing post-15.0 combining marks with reordering remain a caveat.
* Strings are compared and measured in code points; ints beyond 2^63 are `BigInteger`; sorts keep CPython's
  stable tie order.
