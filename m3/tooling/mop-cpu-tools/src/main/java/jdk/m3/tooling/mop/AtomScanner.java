// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.nio.file.Path;
import java.util.List;

/**
 * Turns the files of one shard into method atoms. Implementations are pure functions of the file bytes: the same
 * files always give the same atoms in the same order, so shard results can be cached and fanned in serially.
 * {@link ShardedAtomCensus} uses {@link JavacAtomScanner} unless another scanner is supplied.
 */
public interface AtomScanner {
    /**
     * A short name for reports, for example {@code javac-tree}.
     *
     * @return the name
     */
    String name();

    /**
     * Scans files. Files the scanner does not understand are skipped.
     *
     * @param root  the repository root
     * @param files root-relative paths with {@code /} separators
     * @return the atoms in {@link MethodAtom#ORDER}
     */
    List<MethodAtom> scan(Path root, List<String> files);
}
