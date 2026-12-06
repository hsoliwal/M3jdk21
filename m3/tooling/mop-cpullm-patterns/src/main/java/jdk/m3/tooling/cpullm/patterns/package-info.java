// SPDX-License-Identifier: Apache-2.0
/**
 * Java 21 port (JDK only) of the owner's CpuLLM pattern compilers from {@code tools-cpullm}:
 * {@link jdk.m3.tooling.cpullm.patterns.PatternSynthesisCompiler} ({@code cpu_pattern_synthesis_compile.py}:
 * intent to the minimum cover of known patterns, canonical pattern DAG, {@code MISSING_LEAF} contracts) and
 * {@link jdk.m3.tooling.cpullm.patterns.PatternTemplateCompiler} ({@code cpu_pattern_template_compile.py}:
 * versioned PatternTemplate IR, Strategy binding, content-addressed build graph).
 *
 * <p>Output is byte-identical to CPython 3.15.2 running the unmodified Python, errors included
 * ({@link jdk.m3.tooling.cpullm.patterns.PyError}: type and message). CPython semantics come from
 * {@code PyJson}, {@code PyFloat}, {@code PyText} (copied from {@code jdk.m3.tooling.summary}, Lane J3),
 * {@code PyJsonLoads} (adapted from its {@code MiniJson}) and {@code PyValue} (new).
 *
 * <pre>
 * mvn -B -o -f m3/tooling/mop-cpullm-patterns/pom.xml verify
 * java -jar target/m3-cpullm-patterns-0.1.0-SNAPSHOT.jar run job.json     # one job, oracle format
 * java -jar target/m3-cpullm-patterns-0.1.0-SNAPSHOT.jar self-test        # the template __main__ line
 * java -jar target/m3-cpullm-patterns-0.1.0-SNAPSHOT.jar parity jobs.tsv py-out java-out PARITY.tsv 80
 * </pre>
 *
 * <p>Neither Python file carries an SPDX header, so every file here is {@code Apache-2.0}. Not part of the
 * JDK module graph and not added to {@code m3/pom.xml}.
 */
package jdk.m3.tooling.cpullm.patterns;
