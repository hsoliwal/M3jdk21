/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The Guava copy in jdk.m3.collections records cancellation causes when the system
 *          property of its relocated package asks for it, not when an application asks its own
 *          Guava to
 * @modules jdk.m3.collections
 * @run main/othervm -Dguava.concurrent.generate_cancellation_cause=true
 *      GuavaCancellationPropertyTest false
 * @run main/othervm -Djdk.m3.collections.guava.concurrent.generate_cancellation_cause=true
 *      GuavaCancellationPropertyTest true
 */

import java.util.concurrent.CancellationException;

import jdk.m3.collections.guava.util.concurrent.SettableFuture;

/**
 * Cancels a future and reads whether the exception that get throws has a cause, which the
 * library adds only when cancellation causes are turned on. The argument is the expected answer.
 */
public class GuavaCancellationPropertyTest {
    public static void main(String[] args) throws Exception {
        boolean expected = Boolean.parseBoolean(args[0]);
        SettableFuture<String> future = SettableFuture.create();
        future.cancel(false);
        try {
            future.get();
            throw new AssertionError("get returned after cancel");
        } catch (CancellationException cancelled) {
            boolean hasCause = cancelled.getCause() != null;
            System.out.println("cause: " + cancelled.getCause());
            if (hasCause != expected) {
                throw new AssertionError("cancellation cause recorded: " + hasCause
                        + ", expected: " + expected);
            }
        }
    }
}
