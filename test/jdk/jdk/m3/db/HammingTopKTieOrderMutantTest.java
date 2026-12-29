// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A copy of HammingTopK with the wrong tie order is noticed
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.db:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          HammingTopKTieOrderMutant.java HammingTopKTieOrderMutantTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.db.HammingTopKTieOrderMutantTest
 */

package jdk.m3.db;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Negative-assertion wrapper of the tie-order mutant {@link HammingTopKTieOrderMutant} (the owner with the tie
 * order of {@code worse()} reversed, written into the test tree by the MUTANT and SUBST rows of the recipe map).
 * The oracle {@link HammingTopKContract} is bound to the owner, so this test is how the mutant stays out of the
 * green run while the run still proves the oracle's teeth: on the oracle's first all-tie input (trial 0: n=2048,
 * every candidate equal to the query, k=2) the owner returns indexes 0,1 in (distance asc, index asc) order and the
 * mutant returns them reversed, which is exactly the "topk oracle failure k=2 n=2048" the donor crate documents;
 * on a tie-free input the mutant agrees with the owner, so the mutation is a tie-order mutation only.
 * differential.sh additionally compiles the oracle renamed onto the mutant (scratch only) and expects that failure.
 */
//FLLDCIM: TOP - negative control of the oracle; recipe m3/indexdb/recipe/hamming-topk-20261106 (MUTANT + SUBST rows)
final class HammingTopKTieOrderMutantTest {
    private static final long ORACLE_SEED = 0x4d33544845415053L;
    private static final int ORACLE_FIRST_N = 2048;

    @Test
    void mutantReversesTheTieOrderOnTheOraclesFirstAllTieInput() {
        long query = new Random(ORACLE_SEED).nextLong();
        long[] candidates = new long[ORACLE_FIRST_N];
        Arrays.fill(candidates, query);
        HammingTopK.Match[] owner = HammingTopK.nearest(query, candidates, 2);
        HammingTopKTieOrderMutant.Match[] mutant = HammingTopKTieOrderMutant.nearest(query, candidates, 2);
        int[] ownerIndexes = Arrays.stream(owner).mapToInt(HammingTopK.Match::index).toArray();
        int[] mutantIndexes = Arrays.stream(mutant).mapToInt(HammingTopKTieOrderMutant.Match::index).toArray();
        assertArrayEquals(new int[] {0, 1}, ownerIndexes, "owner: distance asc, index asc");
        assertArrayEquals(new int[] {1, 0}, mutantIndexes, "mutant: tie order reversed (oracle failure k=2 n=2048)");
        assertFalse(Arrays.equals(ownerIndexes, mutantIndexes));
        assertEquals(0, owner[0].distance());
        assertEquals(0, mutant[0].distance());
        assertArrayEquals(ownerIndexes, Arrays.stream(HammingTopK.fromDistances(new int[ORACLE_FIRST_N], candidates, 2))
                .mapToInt(HammingTopK.Match::index).toArray(), "owner prepared path agrees with its streaming path");
    }

    @Test
    void mutantAgreesWithTheOwnerWithoutTies() {
        long[] candidates = new long[64];
        for (int i = 0; i < candidates.length; i++) candidates[i] = (1L << i) - 1;
        for (int k : new int[] {0, 1, 7, 63, 64, 70}) {
            HammingTopK.Match[] owner = HammingTopK.nearest(0L, candidates, k);
            HammingTopKTieOrderMutant.Match[] mutant = HammingTopKTieOrderMutant.nearest(0L, candidates, k);
            assertArrayEquals(Arrays.stream(owner).mapToInt(HammingTopK.Match::index).toArray(),
                    Arrays.stream(mutant).mapToInt(HammingTopKTieOrderMutant.Match::index).toArray(), "k=" + k);
            assertArrayEquals(Arrays.stream(owner).mapToInt(HammingTopK.Match::distance).toArray(),
                    Arrays.stream(mutant).mapToInt(HammingTopKTieOrderMutant.Match::distance).toArray(), "k=" + k);
            for (int i = 0; i < owner.length; i++) assertEquals(i, owner[i].distance(), "distinct distances 0..63");
        }
    }
}
