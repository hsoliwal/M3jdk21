// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.Arrays;
import java.util.List;
import java.util.stream.LongStream;

/**
 * Exhaustive differential engine. A {@link CandidatePair}'s domain is cut into fixed-size contiguous chunks that are
 * scanned in parallel; each chunk is scanned in ascending order and reports its exact divergence count and its first
 * divergent inputs; chunks are then merged in domain order. The result is therefore exact and independent of thread
 * count and scheduling: the count is the size of the full divergence set and the first inputs are its smallest
 * members in domain order.
 */
public final class DifferentialEngine {
    /** The default chunk size: 2^20 inputs. */
    public static final long DEFAULT_CHUNK = 1L << 20;

    private final int firstK;
    private final long chunk;

    /**
     * An engine.
     *
     * @param firstK the number of first divergent inputs to report
     * @param chunk  the inputs per parallel chunk
     */
    public DifferentialEngine(int firstK, long chunk) {
        this.firstK = firstK;
        this.chunk = chunk;
    }

    /**
     * Evaluates a pair over every input of its domain.
     *
     * @param pair the pair
     * @return the exact divergence summary
     */
    public Divergence evaluate(CandidatePair pair) {
        Domain domain = pair.domain();
        long chunks = Math.ceilDiv(domain.size(), chunk);
        List<Tally> tallies = LongStream.range(0, chunks).parallel().mapToObj(c -> scan(pair, c)).toList();
        long count = tallies.stream().mapToLong(t -> t.count).sum();
        long[] first = tallies.stream().flatMapToLong(t -> Arrays.stream(t.first, 0, t.filled)).limit(firstK)
                .toArray();
        return new Divergence(pair.name(), domain.label(), domain.size(), count, first);
    }

    private Tally scan(CandidatePair pair, long index) {
        Domain domain = pair.domain();
        long from = index * chunk;
        Tally tally = new Tally(firstK);
        LongStream.range(from, Math.min(domain.size(), from + chunk)).map(domain::input).filter(pair::diverges)
                .forEach(tally::add);
        return tally;
    }

    /** One chunk's divergence count and first divergent inputs; confined to the scanning thread. */
    private static final class Tally {
        private final long[] first;
        private int filled;
        private long count;

        Tally(int firstK) {
            this.first = new long[firstK];
        }

        void add(long input) {
            if (filled < first.length) {
                first[filled++] = input;
            }
            count++;
        }
    }
}
