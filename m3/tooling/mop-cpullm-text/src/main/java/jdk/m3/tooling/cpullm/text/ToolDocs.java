// SPDX-License-Identifier: Apache-2.0
// Module docstrings of cpu_text_engine.py and cpu_web_search_summarize.py (printed by their CLIs);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

/** The usage texts the Python CLIs print ({@code print(__doc__)}), byte for byte. */
final class ToolDocs {
    /** {@code cpu_text_engine.__doc__}. */
    static final String TEXT_ENGINE = "cpu_text_engine \u2014 the IN-MEMORY text engine (\"almost a CpuLLM\"). Load a text ONCE into RAM, t"
            + "hen run\nALL the deterministic text-math in memory, use-and-throw:\n\n  COMPREHENSION  facets / summ"
            + "ary / outline        (what it says, how it's organized)\n  COMPARISON     cosine(other) / setops(oth"
            + "er)      (how close; what's shared / what's MISSED)\n  RETRIEVAL      search(query) / sql(query)    "
            + "      (in-memory ranked search + SQL over facets)\n\nZero LLM tokens, deterministic, replayable. COM"
            + "POSITION of owned leaves (cpu_summarize_fractal:\nderive_all / crystal_setops / facets_db / measure "
            + "/ tokenize). HONEST BOUNDARY: this is the ANALYSIS half of\nan LLM done as math \u2014 it does NOT G"
            + "ENERATE novel text; generation stays with a real model / Ollama. It reads,\ncompares, retrieves, and"
            + " quantifies; it does not write.\n\nCLI:  python cpu_text_engine.py A.txt [B.txt]   (facets + summary"
            + "; if B given, cosine + set gaps)\n      python cpu_text_engine.py --self-test\n";

    /** {@code cpu_web_search_summarize.__doc__}. */
    static final String WEB_SEARCH_SUMMARIZE = "cpu-web-search-summarize \u2014 deterministic web-search + CPU-only summarization.\n\nInference mode"
            + ":\n  - fetches web search results (no LLM),\n  - fetches top result pages,\n  - runs extractive summ"
            + "ary with owned CPU leaves.\n\nComposable leaves used:\n  - cpu_search_synth-like ranking semantics t"
            + "hrough cpu_text_engine.TextEngine\n  - cpu_summarize_fractal.summarize / summarize_to_size / derive_"
            + "all\n\nThis stays deterministic and zero-LLM token. Determinism policy:\n  - fixed backend order (du"
            + "ckduckgo, bing, and configured API/browser lanes),\n  - fixed query encoding and fetch timeouts,\n  "
            + "- deterministic ranking and dedupe,\n  - no randomness / no model call.\n\nCLI:\n  python cpu_web_se"
            + "arch_summarize.py \"your query\" [--top-docs 3] [--top-sents 5]\n                                   "
            + "     [--target 6] [--chunk 40] [--size 2200]\n                                        [--boundaries "
            + "sentence|heading|numbered|bullet|paragraph|all]\n                                        [--preserve"
            + "-boundary-markers] [--facets]\n                                        [--cache search-cache.json] ["
            + "--refresh]\n                                        [--engines duckduckgo,bing,brave,google,serpapi,"
            + "searxng,google-ai]\n                                        [--from-file file1.txt file2.txt ...]\n "
            + " python cpu_web_search_summarize.py --self-test\n";

    private ToolDocs() { }
}
