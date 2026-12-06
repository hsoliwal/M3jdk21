<!-- SPDX-License-Identifier: Apache-2.0 -->
# M3 MOP TmOP Spp template tools

This parentless Java 21 Maven project ports the 2026-12-06 TmOP lane 5 / 5b Python prototypes to Java, in package
`jdk.m3.tooling.spp`. The tools find per-primitive copies of one logic, derive one JDK Spp template from them,
prove that the template regenerates every copy byte for byte, and write the `Gensrc.gmk` proposal as a
`git apply`-able patch. The runtime part uses only the JDK. JUnit is test-scoped. The code is original and
Apache-2.0. Spp itself (`make/jdk/src/classes/build/tools/spp/Spp.java`) is not copied. It is loaded from a
classpath you provide.

| Class | Port of | Purpose |
|---|---|---|
| `FamilyDiscovery` | `families.py`, `explore_subsets.py`, lane 5b `sweep_l5_modules.py` | Spec files, name-family discovery, subset metrics |
| `AntiUnifier` (+ `LineUnifier`, `FamilyState`) | `antiunify.py` | N per-type files to one Spp template |
| `AdoptionPolicy`, `DerivedTemplate` | `run_all.select`, `run_all_metrics.py` | `#if`-line share bound (lane 5: 0.20), greedy subset choice |
| `SppRunner`, `RegenProof`, `TemplatePipeline` | `run_all.py`, `write_reports.py` | Spp per member (process or in-process), sha256 identity, `REGEN_PROOF.tsv` |
| `GensrcPatchWriter`, `GensrcReplay` | `gen_gmk_patch.py`, `gmk_crosscheck.py` | Proposal patch (full or incremental), `git apply` plus recipe replay |
| `NestedFamilyAnalyzer` (+ `MethodScanner`, `JavaSourceMask`) | `nested.py` | Member-set diffs inside one file, `NESTED_PROPOSALS`-style rows |
| `SequenceMatcher`, `UnifiedDiff`, `PyText` | CPython `difflib`, `str`, `'%.Nf'` | The exact alignment, diff and text semantics the templates depend on |

## Build and run

```sh
mvn -B -ntp -f m3/tooling/mop-spp-templates/pom.xml verify -Dspp.classpath=/path/to/spp-classes
J=m3/tooling/mop-spp-templates/target/m3-mop-spp-templates-0.1.0-SNAPSHOT.jar
SPP=--spp-cp=/path/to/spp-classes          # holds build/tools/spp/Spp.class
java -jar $J run /work/M3JDK21/src specs.tsv lab/ $SPP --git-dir=/work/M3JDK21/.git --ref=HEAD
java -jar $J incremental /work/M3JDK21/src more.tsv lab2/ $SPP --git-dir=... --base-ref=<branch> --out=inc.patch
java -jar $J replay <applied-tree> /work/M3JDK21/src out/ $SPP --modules=jdk.m3.collections
java -jar $J discover /work/M3JDK21/src families.tsv --modules=jdk.m3.collections,jdk.m3.paradigm \
     --covered-specs=specs.tsv --specs-out=more.tsv
java -jar $J explore /work/M3JDK21/src specs.tsv [family ...]
java -jar $J nested /work/M3JDK21 TYPE_SPECIALIZATION_FAMILIES.tsv out/ --whole-file=KeyA,KeyB
```

A spec file is a TSV with columns `name family_key module src_root path_pattern types label`. The
`path_pattern` holds `{T}` for the capitalised type, for example
`X-ObjectHashMap  TTHashMap  jdk.m3.collections  jdk.m3.collections/share/classes/  jdk/m3/collections/{T}ObjectHashMap.java  int,long  fingerprint family`.
Options use the form `--name=value`. `run` and `incremental` also take `--max-cond-share=0.20`,
`--threads=48`, `--mode=process|in-process`, `--java=<java>`, `--lane=<id>`, `--generator=<text>` and
`--inventory=<text>`. The last three set the provenance text written into the patch.

Without `-Dspp.classpath`, the Spp-backed tests are skipped (JUnit assumptions). The pure tests still run.

## Determinism and proof claims

- Templates depend on line alignment. `SequenceMatcher` reproduces CPython's
  `difflib.SequenceMatcher` exactly, with `autojunk=False` for alignment and `True` inside `unified_diff`.
  Tokenisation, `split`/`splitlines`, `str.isupper`/`islower` and `'%.2f'` (round-half-even on the binary
  value) follow Python 3. Anti-unification side effects, such as a data variable created on a line that
  later fails, are kept in the same order as the prototype.
- No template is trusted until it is proven. `RegenProof` runs the real Spp per member (`-nel`, output deleted
  first because Spp appends). It runs once as an LF host (`-Dline.separator=\n`) and, for adopted members,
  once with the JVM's native separator. The verdict is the byte identity of the LF-host output with the
  checked-in file. `IN_PROCESS` mode loads Spp in a fresh class loader and is faster, but Spp calls
  `System.exit(-1)` on an undefined variable, so use it only for templates that are already proven.
- `GensrcReplay` does not run GNU make. It parses `M3SppTypeTable` and the `TOOL_SPP` recipe, rebuilds the
  argument list of each `SetupM3SppGen` call, and runs Spp the way the recipe would: on an LF host, and on a
  Windows host as a native CRLF run followed by `tr -d '\r'`.
- The patch writer only returns text. It never writes to a repository tree.
