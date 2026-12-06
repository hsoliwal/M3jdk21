/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.nio.file.Path;

/**
 * One inventory entry: a file to index or a skipped file/directory with the reason.
 *
 * @param corpus source corpus label ({@code mop-lab} or {@code k-synexia-root})
 * @param lane   lane directory name (first directory below the corpus root)
 * @param path   logical path reported in the index (forward slashes)
 * @param file   physical path read by the indexer
 * @param ext    lower-case extension ({@code log}, {@code txt}, {@code tsv}, {@code md}) or empty
 * @param kind   source class (bllse, status, verify_contract, output_contract, steps, hs_err, replay,
 *               build_log, or the extension)
 * @param bytes  size at scan time
 * @param mtime  last-modified epoch milliseconds
 * @param status INDEX for candidates, otherwise the skip reason
 */
record SourceFile(String corpus, String lane, String path, Path file, String ext, String kind, long bytes,
                  long mtime, String status) {

    boolean indexable() {
        return "INDEX".equals(status);
    }

    SourceFile withStatus(String newStatus) {
        return new SourceFile(corpus, lane, path, file, ext, kind, bytes, mtime, newStatus);
    }
}
