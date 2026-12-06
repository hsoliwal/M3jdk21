<!-- SPDX-License-Identifier: Apache-2.0 -->
# mop-py2java-recipes: Python -> Java transpiler recipes

Deterministic operators that replace hand-porting of the CpuLLM Python tools (MOP item 10). Parentless
Java 21 Maven project, Apache-2.0. Placement HOLD: per M3JDK21 `AGENTS.md` (clean output rule, recipe
boundary) recipe engines belong in `hsoliwal/com.synexia`; this local branch is a staging candidate
for relocation and is not to be merged into M3JDK21.

## Pipeline

```text
module.py --(src/main/python/py_ast_json.py: CPython ast, canonical JSON)--> module.pyast.json
  --(Py2Java: model -> Locals scope analysis -> fixpoint type inference -> Rule emission)--> Module.java
  --(rewrite/Py2JavaTranspileRecipe: OpenRewrite ScanningRecipe; rewrite-java parse + lossless print)
  --> javac -Xlint:all --> runtime jdk.m3.tooling.py2java.rt (CPython semantics) --> parity vs Python
```

* Front end: CPython's own `ast` (the parity oracle's parser). `org.openrewrite:rewrite-python`
  8.90.4 is Moderne Source Available License and parses Python through a Python-side RPC process; it
  is not used. Only Apache-2.0 OpenRewrite modules are used (`rewrite-core`, `rewrite-java`,
  `rewrite-java-21` 8.90.4).
* `Rule` is the catalogue (one enum constant per Python-construct -> Java-template operator);
  `Py2JavaCli rules` prints it. Unsupported constructs become typed residue: the generated code calls
  `Py.residue("<KIND> line:col ...")` and the report lists a row.
* `rt`: `PyStr` (code points, casefold table extracted from CPython: `src/main/python/gen_casefold.py`),
  `PyRe` (Python regex dialect -> java.util.regex), `PyFloat`/`PyJson`/`Libm` (adapted from
  `mop/cpu-summary-java-20261206` helpers), `PyComp` (comprehensions/generators, Neumaier `sum`),
  `PyColl`, `PyMath`, `PySys` (UTF-8 mode stdin/stdout, platform newline), `PyBool`, `Py` (dynamic ops).

## Use

```sh
python -I -B src/main/python/py_ast_json.py cpu_answerability_gate.py gate.pyast.json
java -cp target/classes jdk.m3.tooling.py2java.Py2JavaCli transpile gate.pyast.json CpuAnswerabilityGate.java --report r.tsv
java -cp "target/classes;<deps>" jdk.m3.tooling.py2java.rewrite.RewriteRunner <out> <package> <base> <rel.pyast.json>...
java --enable-preview --enable-native-access=ALL-UNNAMED -cp "target/classes;target/test-classes" \
  jdk.m3.tooling.py2java.generated.CpuAnswerabilityGate < input.json
```

`src/test/java/.../generated/CpuAnswerabilityGate.java` is generated (0 manual lines) from
`src/test/resources/.../cpu_answerability_gate.pyast.json`; `TranspileGoldenTest` fails if the CLI
or the OpenRewrite recipe output drifts from it or if the recipe's second run changes anything.
`NativeLibm` binds the platform C libm (CPython's `math.log`) through FFM, a JDK 21 preview API;
without `--enable-preview` the runtime falls back to `StrictMath`.
