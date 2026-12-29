/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The JCTools copy in jdk.m3.collections reads the system properties of its relocated
 *          package, not those an application sets for its own JCTools
 * @modules jdk.m3.collections
 * @run main/othervm -Djctools.mpmc.max.lookahead.step=7 -Djctools.spsc.max.lookahead.step=7
 *      -Djctools.cacheLineSize=256 JctoolsPropertyTest 4096 64
 * @run main/othervm -Djdk.m3.collections.jctools.mpmc.max.lookahead.step=7
 *      -Djdk.m3.collections.jctools.spsc.max.lookahead.step=7
 *      -Djdk.m3.collections.jctools.cacheLineSize=256 JctoolsPropertyTest 7 256
 */

import java.util.ArrayList;
import java.util.List;

import jdk.m3.collections.jctools.queues.MpmcArrayQueue;
import jdk.m3.collections.jctools.queues.atomic.MpmcAtomicArrayQueue;
import jdk.m3.collections.jctools.queues.atomic.unpadded.MpmcAtomicUnpaddedArrayQueue;
import jdk.m3.collections.jctools.queues.unpadded.MpmcUnpaddedArrayQueue;
import jdk.m3.collections.jctools.queues.varhandle.MpmcVarHandleArrayQueue;
import jdk.m3.collections.jctools.queues.varhandle.unpadded.MpmcVarHandleUnpaddedArrayQueue;
import jdk.m3.collections.jctools.util.PortableJvmInfo;
import jdk.m3.collections.jctools.util.SpscLookAheadUtil;

/**
 * Reads the look-ahead steps of the six MPMC array queues and of the SPSC queues, and the cache
 * line size, and compares them with the expected step and size given as arguments. All
 * mismatches are reported together.
 */
public class JctoolsPropertyTest {
    public static void main(String[] args) {
        int step = Integer.parseInt(args[0]);
        int lineSize = Integer.parseInt(args[1]);
        List<String> failures = new ArrayList<>();
        check(failures, "MpmcArrayQueue", step, MpmcArrayQueue.MAX_LOOK_AHEAD_STEP);
        check(failures, "MpmcAtomicArrayQueue", step, MpmcAtomicArrayQueue.MAX_LOOK_AHEAD_STEP);
        check(failures, "MpmcAtomicUnpaddedArrayQueue", step,
                MpmcAtomicUnpaddedArrayQueue.MAX_LOOK_AHEAD_STEP);
        check(failures, "MpmcUnpaddedArrayQueue", step, MpmcUnpaddedArrayQueue.MAX_LOOK_AHEAD_STEP);
        check(failures, "MpmcVarHandleArrayQueue", step,
                MpmcVarHandleArrayQueue.MAX_LOOK_AHEAD_STEP);
        check(failures, "MpmcVarHandleUnpaddedArrayQueue", step,
                MpmcVarHandleUnpaddedArrayQueue.MAX_LOOK_AHEAD_STEP);
        check(failures, "SpscLookAheadUtil", step, SpscLookAheadUtil.MAX_LOOK_AHEAD_STEP);
        check(failures, "PortableJvmInfo.CACHE_LINE_SIZE", lineSize,
                PortableJvmInfo.CACHE_LINE_SIZE);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " failed: " + failures);
        }
    }

    private static void check(List<String> failures, String name, int expected, int actual) {
        System.out.println(name + " = " + actual);
        if (actual != expected) {
            failures.add(name + " is " + actual + " instead of " + expected);
        }
    }
}
