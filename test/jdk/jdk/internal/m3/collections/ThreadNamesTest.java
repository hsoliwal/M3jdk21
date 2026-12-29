/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Threads that share a factory with a name prefix get different names
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @run main/othervm ThreadNamesTest
 */

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;

import jdk.internal.m3.collections.ThreadOps;

public class ThreadNamesTest {
    private static final int CALLERS = 4;
    private static final int THREADS = 50_000;

    public static void main(String[] args) throws Exception {
        ThreadFactory factory = ThreadOps.namedFactory("part");
        for (int number = 0; number < 3; number++) {
            Thread thread = factory.newThread(() -> { });
            check(thread.getName(), "part-" + number, "name");
            check(thread.isDaemon() || thread.isVirtual(), false, "daemon or virtual");
            check(thread.getState(), Thread.State.NEW, "state");
        }
        namesOfSharedFactory();
    }

    private static void namesOfSharedFactory() throws Exception {
        ThreadFactory factory = ThreadOps.namedFactory("shared");
        Callable<List<String>> caller = () -> {
            List<String> names = new ArrayList<>();
            for (int thread = 0; thread < THREADS; thread++) {
                names.add(factory.newThread(() -> { }).getName());
            }
            return names;
        };
        Set<String> names = new HashSet<>();
        try (ExecutorService callers = Executors.newFixedThreadPool(CALLERS)) {
            List<Future<List<String>>> results = new ArrayList<>();
            for (int number = 0; number < CALLERS; number++) {
                results.add(callers.submit(caller));
            }
            for (Future<List<String>> result : results) {
                names.addAll(result.get());
            }
        }
        check(names.size(), CALLERS * THREADS, "different names");
    }

    private static void check(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}
