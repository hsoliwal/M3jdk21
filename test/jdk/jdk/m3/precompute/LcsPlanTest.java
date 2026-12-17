// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The longest common subsequence of short texts
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.precompute:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          LcsPlanOracle.java LcsPlanTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.precompute.LcsPlanTest
 */

package jdk.m3.precompute;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import org.junit.jupiter.api.Test;

/** Source-owned JUnit acceptance candidate; actual Maven JUnit receipt is pending. */
//FLLDCIM: RELOCATE - donor https://github.com/hsoliwal/com.synexia/blob/64652588f0d4c23b1f6e0411090b2a796325ae0e/synexia-openrewrite-recipes/recipe-crates/m3-utf16-lcs-bitvector-20261105/src/test/java/com/synexia/m3/proof/Utf16BitVectorLcsOracleTest.java blob 2283262a7711; recipe m3/ports/precompute/recipe/utf16-atoms-20261106/relocate.py v1
final class LcsPlanTest {
    @Test void representativePlatformContracts() {
        assertEquals(3, LcsPlan.bitVectorLength("abcde".toCharArray(), "ace".toCharArray()));
        assertEquals(2, LcsPlan.bitVectorLength("HARRY".toCharArray(), "SALLY".toCharArray()));
        assertEquals(4, LcsPlan.bitVectorLength("AGGTAB".toCharArray(), "GXTXAYB".toCharArray()));
        assertEquals(0, LcsPlan.bitVectorLength("AB".toCharArray(), "CD".toCharArray()));
    }

    @Test void utf16LiteralAndZeroLengthContracts() {
        assertEquals(0, LcsPlan.bitVectorLength(new char[0], new char[]{'a'}));
        assertEquals(1, LcsPlan.bitVectorLength(new char[]{0,'\ud800'}, new char[]{'\ud800'}));
        assertEquals(0, LcsPlan.bitVectorLength(new char[]{'\udc00'}, new char[]{'\ud800'}));
        assertEquals(63, LcsPlan.bitVectorLength(new char[63], new char[4096]));
    }

    @Test void refusesNullAndOverlength() {
        assertThrows(NullPointerException.class, () -> LcsPlan.bitVectorLength(null,new char[0]));
        assertThrows(NullPointerException.class, () -> LcsPlan.bitVectorLength(new char[0],null));
        assertThrows(IllegalArgumentException.class, () -> LcsPlan.bitVectorLength(new char[64],new char[64]));
        assertThrows(IllegalArgumentException.class, () -> LcsPlan.bitVectorLength(new char[4097],new char[0]));
    }

    @Test void exhaustiveSmallAlphabetAndInputImmutability() {
        char[] alphabet = new char[]{0,'a','\ud800'};
        for (int aLen = 0; aLen <= 3; aLen++) {
            int leftCases = (int)Math.pow(alphabet.length, aLen);
            for (int ai = 0; ai < leftCases; ai++) {
                char[] a = decode(ai,aLen,alphabet);
                for (int bLen = 0; bLen <= 3; bLen++) {
                    int rightCases = (int)Math.pow(alphabet.length, bLen);
                    for (int bi = 0; bi < rightCases; bi++) {
                        char[] b = decode(bi,bLen,alphabet);
                        char[] aFrozen = a.clone();
                        char[] bFrozen = b.clone();
                        assertEquals(LcsPlanOracle.referenceLength(a,b),
                                LcsPlan.bitVectorLength(a,b));
                        assertArrayEquals(aFrozen,a);
                        assertArrayEquals(bFrozen,b);
                    }
                }
            }
        }
    }

    private static char[] decode(int rank,int length,char[] alphabet) {
        char[] out = new char[length];
        for(int i=0;i<length;i++) { out[i] = alphabet[rank%alphabet.length];rank/=alphabet.length; }
        return out;
    }
}
