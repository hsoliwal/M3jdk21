<!-- SPDX-License-Identifier: Apache-2.0 -->
# CpuLLM QA firewall (Java port)

Parentless Java 21 Maven project, JDK-only, package `jdk.m3.tooling.cpullm.qa`. A port of three of the
owner's deterministic CPU tools (`tools-cpullm`), the QA "hallucination firewall": atomic claims and
contradiction groups, ANSWER/ABSTAIN gating, and extractive multi-document synthesis with per-clause
citations. Zero model or network calls. Not part of the JDK module graph and not added to `m3/pom.xml`.

| Python | Java |
|--------|------|
| `cpu_claim_ledger.py` (`split_sentences`, `normalize`, `tokenize`, `lemma`, `match_template`, `extract_claims`) | `ClaimLedger` |
| `cpu_answerability_gate.py` (`gate`) | `AnswerabilityGate` |
| `cpu_rag_multidoc_synthesize.py` (`synthesize`, `_UF`, `_claim_key`) | `MultidocSynthesizer` |
| CPython `str`/`unicodedata`/`re`/`json`/`sum`/`math` semantics | `PyUnicode`, `PyNormalizer`, `PyRegexScan`, `PyJsonDecoder`, `PyJson`, `PyObjects`, `PyFloat`, `PyIO`, `Libm`, `NativeLibm` |

`PyFloat`, `PyJson`, `PyIO`, `Libm` and `NativeLibm` are adapted from `m3/tooling/mop-cpu-summary` (branch
`mop/cpu-summary-java-20261206`, same owner); each file says what changed.

## Build and run

```sh
mvn -B -o -f m3/tooling/mop-cpullm-qa/pom.xml verify
J="java --enable-preview --enable-native-access=ALL-UNNAMED -jar m3/tooling/mop-cpullm-qa/target/m3-cpullm-qa-0.1.0-SNAPSHOT.jar"
$J ledger < chunks.json          # python cpu_claim_ledger.py < chunks.json
$J gate < qa.json                # python cpu_answerability_gate.py < qa.json
$J gate --threshold 0.3 --min-coverage 0.2 < qa.json
$J rag --min-score 0.1 --conflict-tol 0.2 < spans.json
$J ledger --self-test; $J gate --self-test
$J corpus --docs DOCS --out CORPUS --seed 20261206     # seeded parity corpus
$J parity --tools tools-cpullm --corpus CORPUS --out OUT --threads 80 --hashseeds 0,4242 --cli-sample 3
```

Output bytes equal the Python tools' output (sorted-key JSON, float `repr`, `round(x, n)`, escapes, the
platform newline translation of `print`). `rag` has no Python command line; its oracle is
`ParityRunner.RAG_DRIVER`, `print(json.dumps(synthesize(...), ensure_ascii=False, sort_keys=True))`.

## CPython parity

* Unicode: `src/main/resources/.../pyunicode.txt` is dumped from the interpreter by
  `gen/gen_pyunicode.py` (CPython 3.15.2, unicodedata 17.0.0; Java 21 has Unicode 15.0): `isalnum`,
  `isdecimal`, `isdigit`, `isspace`, full `lower` (plus CPython's final-sigma rule) and `casefold`,
  combining classes, decompositions and primary composites. `PyNormalizer` ports CPython's
  `nfd_nfkd`/`nfc_nfkc`. Offsets and lengths are code points.
* `re`: the patterns are hand-compiled scanners (`PyRegexScan`) over the same `\w \d \s \b` classes.
* `sum()`: CPython 3.15's integer fast path (items bounded by C `long`, 32-bit on Windows) and
  Neumaier-compensated float path (`PyObjects.sum`).
* `math.log`/`math.log2` call the platform libm (Windows UCRT); `NativeLibm` binds the same functions
  through the FFM API, a JDK 21 preview: run with `--enable-preview`. Without it `StrictMath` is used
  (deterministic, not bit-identical). Property `jdk.m3.tooling.cpullm.qa.libm=auto|native|java`.
* Stdin is read as CPython 3.15 does by default (UTF-8 mode: `surrogateescape`, universal newlines).
* The gate sums idf values over Python sets, whose order depends on `PYTHONHASHSEED`; compensated
  summation makes the result order-independent in practice, and the parity run repeats the oracle
  under fixed seeds to check it.

Out of the ported subset (Java fails where Python may not): `str()` of list/dict citation fields,
NaN scores (sort order), lone surrogates in output (Python raises on encoding).
