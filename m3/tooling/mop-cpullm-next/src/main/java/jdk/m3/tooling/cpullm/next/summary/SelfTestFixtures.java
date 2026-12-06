// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Fixture texts copied byte-exactly (via ast.literal_eval) from the Python self-tests; Copyright (c) 2026
// Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

/** Self-test fixture texts of the Python reference tools, byte-identical to their literals. */
public final class SelfTestFixtures {
    /** {@code cpu_summarizer_final._self_test} sample. */
    public static final String FINAL_SAMPLE =
            "# Deployment Contract\n"
            + "\n"
            + "The service processes records in deterministic order. This background sentence is repeated for context.\n"
            + "\n"
            + "## Requirements\n"
            + "- The worker MUST verify every SHA-256 receipt before publication.\n"
            + "- The worker MUST NOT publish when verification fails.\n"
            + "- Example: a demo record may use a placeholder identifier.\n"
            + "\n"
            + "## Incident\n"
            + "Build FAILED at 14:32 because disk E was full. The build did not fail at 14:32 because disk E had free space.\n"
            + "However, an operator may retry after the disk is repaired.\n"
            + "\n"
            + "## Result\n"
            + "Therefore the manifest is published only after all checks pass.\n";

    /** {@code cpu_summarizer_final._self_test} structural parse sample. */
    public static final String FINAL_STRUCTURAL =
            "0) ROLE\n"
            + "====\n"
            + "Role prose.\n"
            + "\n"
            + "1. First list item.\n"
            + "2. Second list item.\n"
            + "\n"
            + "0.1 Detail\n"
            + "Detail prose.\n";

    /** {@code cpu_summary_mix._self_test} text. */
    public static final String MIX_SAMPLE =
            "Maven failed to compile.\n"
            + "The compiler reported cannot find symbol Strng in App.java line 12.\n"
            + "Strng is a typo of String.\n"
            + "Rename Strng to String and rebuild.\n"
            + "The build uses Java 21.\n";

    /** {@code test_cpu_summary_mix.TEXT}. */
    public static final String MIX_TEST_TEXT =
            "Maven failed to compile.\n"
            + "The compiler reported cannot find symbol Strng in App.java line 12.\n"
            + "Strng is a typo of String.\n"
            + "Rename Strng to String and rebuild.\n"
            + "The build uses Java 21.\n"
            + "Tests were skipped because compilation failed.\n"
            + "The fix is a one-word rename in App.java.\n";

    /** {@code cpu_summarize_fractal.run_self_test} sample (indentation is part of the fixture). */
    public static final String FRACTAL_SAMPLE =
            "\n"
            + "    # Context\n"
            + "    CPU-first summarization can be exact and deterministic.\n"
            + "    This gives reproducible outputs because it does extraction only.\n"
            + "\n"
            + "    ## Chunk control\n"
            + "    When chunk boundaries are driven by headings, leaf count becomes predictable.\n"
            + "    Reusing boundaries with numbers and bullets can reduce drift.\n"
            + "\n"
            + "    1. first principle: no hallucination.\n"
            + "    2. second principle: fixed chunk math.\n"
            + "    3. third principle: recursive fan-in.\n"
            + "\n"
            + "    - bullet point one\n"
            + "    - bullet point two\n"
            + "    ";

    /** {@code cpu_summary_boundaries._self_test} tag line. */
    public static final String BOUNDARY_LINE =
            "[Alpha] - first definition[Beta] - second definition[Gamma]";

    private SelfTestFixtures() { }
}
