/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The HPPC copy in jdk.m3.collections takes its random seed from the system property of
 *          its relocated package, not from the tests.seed of an application's randomized tests
 * @modules jdk.m3.collections
 * @run main/othervm -Dtests.seed=DEADBEEF HppcSeedPropertyTest original
 * @run main/othervm -Djdk.m3.collections.hppc.tests.seed=DEADBEEF HppcSeedPropertyTest relocated
 */

import jdk.m3.collections.hppc.BitMixer;
import jdk.m3.collections.hppc.Containers;

/**
 * Draws two seeds. With the property of the relocated package set, both are the seed derived from
 * its value; with only tests.seed set, neither is, and they differ from each other.
 */
public class HppcSeedPropertyTest {
    public static void main(String[] args) {
        long fixed = BitMixer.mix64("DEADBEEF".hashCode());
        long first = Containers.randomSeed64();
        long second = Containers.randomSeed64();
        System.out.println("fixed " + fixed + ", first " + first + ", second " + second);
        if (args[0].equals("original")) {
            if (first == fixed || second == fixed || first == second) {
                throw new AssertionError("the seed follows tests.seed");
            }
        } else if (first != fixed || second != fixed) {
            throw new AssertionError("the seed does not follow jdk.m3.collections.hppc.tests.seed");
        }
    }
}
