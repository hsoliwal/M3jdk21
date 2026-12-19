/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The threads of a bulkhead, which has no method to close it, do not keep the program
 *          running
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main BulkheadThreadsTest
 */

import java.util.List;

import jdk.internal.m3.paradigm.context.IBulkhead;

public class BulkheadThreadsTest {
    public static void main(String[] args) {
        for (IBulkhead bulkhead : List.of(
                IBulkhead.threadPool(1, 2), IBulkhead.virtualThreads(1))) {
            Thread worker = bulkhead.execute(Thread::currentThread);
            if (worker == Thread.currentThread() || !worker.isDaemon()) {
                throw new AssertionError(bulkhead.getClass() + " runs its operations in "
                        + worker + ", daemon: " + worker.isDaemon());
            }
        }
    }
}
