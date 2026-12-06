// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.function.LongUnaryOperator;

/**
 * A pluggable differential subject: a hand-rolled idiom and its canonical candidate, each as an {@link Outcomes outcome}
 * function over the inputs of one {@link Domain}. The pair diverges at an input when the two outcomes differ.
 *
 * @param name      the report name, for example {@code B01_IS_POW2_MANUAL_vs_bitCount==1}
 * @param domain    the inputs to evaluate exhaustively
 * @param manual    the idiom's outcome per input
 * @param canonical the candidate's outcome per input
 */
public record CandidatePair(String name, Domain domain, LongUnaryOperator manual, LongUnaryOperator canonical) {
    /**
     * Tells whether the two implementations differ at an input.
     *
     * @param input an input of the domain
     * @return true when the outcomes differ
     */
    public boolean diverges(long input) {
        return manual.applyAsLong(input) != canonical.applyAsLong(input);
    }
}
