/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The text pool returns a text equal to the one it is given, also when the text holds an
 *          unpaired surrogate
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main TextPoolTest
 */

import jdk.internal.m3.paradigm.context.ImmutablePools;

public class TextPoolTest {
    public record Name(String first, String last) { }

    public static void main(String[] args) {
        String[] texts = {"?", "\ud800", "\udc00", "a?", "a\ud800", "\ud800a", "\udc00\ud800",
            "😀", "ÿ", "Ø\u0000", ""};
        for (int round = 0; round < 2; round++) {
            for (String text : texts) {
                String pooled = ImmutablePools.intern(new String(text));
                check(pooled.equals(text), text);
                check(pooled == ImmutablePools.intern(new String(text)), "one object per text");
                Name name = new Name(text, text);
                check(ImmutablePools.intern(name).equals(name), "record of " + text);
            }
        }
    }

    private static void check(boolean condition, String what) {
        if (!condition) {
            StringBuilder units = new StringBuilder(what).append(':');
            what.chars().forEach(c -> units.append(' ').append(Integer.toHexString(c)));
            throw new AssertionError(units);
        }
    }
}
