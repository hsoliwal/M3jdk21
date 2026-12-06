// SPDX-License-Identifier: Apache-2.0
/**
 * Java 21 port of the CpuLLM QA "hallucination firewall": {@link jdk.m3.tooling.cpullm.qa.ClaimLedger}
 * ({@code cpu_claim_ledger.py}), {@link jdk.m3.tooling.cpullm.qa.AnswerabilityGate}
 * ({@code cpu_answerability_gate.py}) and {@link jdk.m3.tooling.cpullm.qa.MultidocSynthesizer}
 * ({@code cpu_rag_multidoc_synthesize.py}), byte-exact against CPython 3.15.2.
 *
 * <p>The {@code Py*} classes reproduce the CPython semantics the tools depend on: Unicode tables
 * dumped from the interpreter ({@code PyUnicode}, {@code PyNormalizer}), hand-compiled {@code re}
 * patterns ({@code PyRegexScan}), {@code json} ({@code PyJsonDecoder}, {@code PyJson}), objects and
 * {@code sum()} ({@code PyObjects}), floats ({@code PyFloat}), text I/O ({@code PyIO}) and the platform
 * libm ({@code Libm}, {@code NativeLibm}).
 */
package jdk.m3.tooling.cpullm.qa;
