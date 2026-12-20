/* Copyright 2026 Hitesh Soliwal and contributors.
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Dense suffix array ranks agree with the signed token and UTF-16 oracle
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections.text:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntSuffixArrayDenseRankSelfTest.java IntSuffixArrayDenseRankTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.text.IntSuffixArrayDenseRankTest
 */

package jdk.m3.collections.text;

import org.junit.jupiter.api.Test;

/** Actual JUnit runner for the signed-token and full UTF-16 suffix oracle. */
public final class IntSuffixArrayDenseRankTest {
    @Test
    void signedAndUtf16Oracle() {
        IntSuffixArrayDenseRankSelfTest.main(new String[0]);
    }
}
