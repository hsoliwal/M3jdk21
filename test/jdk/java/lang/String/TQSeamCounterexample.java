/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Joined trigram facts contain the trigram that only the seam of the two texts has
 * @modules java.base/jdk.internal.mindex
 * @run main TQSeamCounterexample
 */

import jdk.internal.mindex.M3TQ;
public final class TQSeamCounterexample {
    private TQSeamCounterexample() { }
    public static void main(String[] args) {
        var aa = M3TQ.precompute("aa", 2);
        if (!aa.concat(aa, 4).test(M3TQ.trigram('a', 'a', 'a'))) {
            throw new AssertionError("DUPLICATE_SET_IS_NOT_SEAM_COMPLETENESS");
        }
        System.out.println("TQ_SEAM_WITNESS_PASS");
    }
}
