<!-- SPDX-License-Identifier: Apache-2.0 -->
# mop-py2java-recipes: Python -> Java transpiler recipes

Deterministic operators that replace hand-porting of the CpuLLM Python tools (MOP item 10). Parentless
Java 21 Maven project, Apache-2.0. Placement HOLD: per M3JDK21 `AGENTS.md` (clean output rule, recipe
boundary) recipe engines belong in `hsoliwal/com.synexia`; this local branch is a staging candidate
for relocation and is not to be merged into M3JDK21.

## Pipeline

```text
module.py... --(src/main/python/py_ast_json.py: CPython ast, canonical JSON)--> module.pyast.json...
  --(Py2Java program: modules + imports between them -> Locals scope analysis (nested defs lifted)
     -> whole-program fixpoint type inference -> Rule emission)--> one Module.java per module
  --(rewrite/Py2JavaTranspileRecipe: OpenRewrite ScanningRecipe over all scanned modules as one program;
     rewrite-java parse + lossless print) --> javac -Xlint:all
  --> runtime jdk.m3.tooling.py2java.rt (CPython semantics) --> byte-exact parity vs the Python oracle
```

* Front end: CPython's own `ast` (the parity oracle's parser). `org.openrewrite:rewrite-python`
  8.90.4 is Moderne Source Available License and parses Python through a Python-side RPC process; it
  is not used. Only Apache-2.0 OpenRewrite modules are used (`rewrite-core`, `rewrite-java`,
  `rewrite-java-21` 8.90.4).
* `Rule` is the catalogue (one enum constant per Python-construct -> Java-template operator);
  `Py2JavaCli rules` prints it. Unsupported constructs become typed residue: the generated code calls
  `Py.residue("<KIND> line:col ...")` and the report lists a row.
* Programs: `from m import f` / `import m as a` between modules of one program resolve to the generated
  classes; types are inferred over the whole program (a parameter's type is the join of all call sites,
  so a module's class can differ between programs). Classes: plain classes, `@dataclass`, exception
  subclasses. Nested functions are lambda-lifted (`outer$inner`, captured locals passed per call).
* `rt`: `PyUnicode`/`PyNormalizer` (CPython 3.15.2 / unicodedata 17.0.0 tables and the CPython
  normalizer port, copied from lane P1; `src/main/python/gen_pyunicode.py` regenerates `pyunicode.txt`),
  `PyStr` (code points; all character properties and case maps from those tables), `PyRe` (Python
  regex dialect -> java.util.regex with `\w \d \s` as explicit CPython code point classes),
  `PyFloat`/`PyJson`/`Libm` (adapted from `mop/cpu-summary-java-20261206`), `Py` (dynamic operations;
  exact int/float comparison and CPython 3.15 `sum()` from lane P1), `PyComp`, `PyColl`, `PyMath`,
  `PyFormat` (format-spec mini-language, `%`, `str.format`), `PyRandom` (MT19937 with CPython seeding),
  `PyCopy`, `PyBytes`, `PyNum`, `PyError` (exception hierarchy), `PySys`, `PyBool`, `PyTuple`.

## Use

```sh
python -I -B src/main/python/py_ast_json.py cpu_answerability_gate.py gate.pyast.json
java -cp target/classes jdk.m3.tooling.py2java.Py2JavaCli transpile gate.pyast.json CpuAnswerabilityGate.java --report r.tsv
java -cp target/classes jdk.m3.tooling.py2java.Py2JavaCli program <out-dir> [--package p] a.pyast.json b.pyast.json ...
java -cp "target/classes;<deps>" jdk.m3.tooling.py2java.rewrite.RewriteRunner <out> <package> <base> <rel.pyast.json>...
java --enable-preview --enable-native-access=ALL-UNNAMED -cp "target/classes;target/test-classes" \
  jdk.m3.tooling.py2java.generated.CpuAnswerabilityGate < input.json
```

`src/test/java/.../generated/` holds generated classes only (0 manual lines): the gate module, and the
programs `ledger`, `rag`, `synthesis`, `template` (fixtures in `src/test/resources/.../programs/<name>/`,
module order in `program.txt`; the parity drivers and the absent-catalog stand-in are in
`src/test/python/drivers/`). `TranspileGoldenTest` and `ProgramGoldenTest` fail if the CLI or the
OpenRewrite recipe output drifts from them, if any residue appears, or if a second recipe run changes
anything. `NativeLibm` binds the platform C libm (CPython's `math.log`) through FFM, a JDK 21 preview
API; without `--enable-preview` the runtime falls back to `StrictMath`.
