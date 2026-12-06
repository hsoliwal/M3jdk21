/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import org.apache.lucene.document.Document;

/**
 * Fields of one lint diagnostic (DIAG document): key, lint category, class (SOURCE_ERROR / ENV_ERROR /
 * WARNING, with {@code source_error=y} as the density flag), first-party flag, kind, doclint key, census
 * module, message text, line and column. File, atom, pattern, cluster and family joins are added by
 * {@link CodeIndexer}.
 */
final class CodeDiag {
    private CodeDiag() {
    }

    static void fields(Document d, CodeEvidence.Diag g) {
        CodeSchema.single(d, CodeSchema.DIAG_KEY, g.key());
        CodeSchema.single(d, CodeSchema.LINT_CATEGORY, g.category());
        CodeSchema.single(d, CodeSchema.DIAG_CLASS, g.cls());
        CodeSchema.single(d, CodeSchema.FIRST_PARTY, g.firstParty());
        CodeSchema.single(d, CodeSchema.DIAG_KIND, g.kind());
        CodeSchema.single(d, CodeSchema.DOCLINT_KEY, "-".equals(g.doclintKey()) ? "" : g.doclintKey());
        CodeSchema.single(d, CodeSchema.DIAG_MODULE, g.module());
        CodeSchema.single(d, CodeSchema.SOURCE_ERROR, "SOURCE_ERROR".equals(g.cls()) ? "y" : "");
        CodeSchema.stored(d, "counted", g.counted());
        CodeSchema.text(d, CodeSchema.DIAG_MESSAGE, g.message());
        CodeSchema.number(d, CodeSchema.LINE, g.line());
        CodeSchema.number(d, CodeSchema.COLUMN, g.column());
    }
}
