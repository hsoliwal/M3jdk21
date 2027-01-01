// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Turns the files of one shard into method atoms. Implementations are pure functions of the file bytes: the same
 * files always give the same atoms in the same order, so shard results can be fanned in serially. Persistent cache reuse
 * is enabled only when a scanner supplies a stable {@link #cacheIdentity()}.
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
     * A stable, explicit identity for cached scanner output, separate from the display name.
     *
     * <p>The identity must change whenever scanner behavior or output-affecting configuration changes. Returning an
     * empty optional disables persistent cache reads and writes for this scanner.
     *
     * @return the cache identity, or empty when this implementation cannot provide a stable identity
     */
    default Optional<String> cacheIdentity() {
        return Optional.empty();
    }

    /**
     * Scans files. Files the scanner does not understand are skipped.
     *
     * @param root  the repository root
     * @param files root-relative paths with {@code /} separators
     * @return the atoms in {@link MethodAtom#ORDER}
     */
    List<MethodAtom> scan(Path root, List<String> files);
}
