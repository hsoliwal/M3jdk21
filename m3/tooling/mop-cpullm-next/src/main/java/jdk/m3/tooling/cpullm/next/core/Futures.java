// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.next.core;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/** Ordered fan-out/fan-in on an executor: results keep submission order, failures are rethrown. */
public final class Futures {
    private Futures() { }

    /** @return the value of {@code f}, rethrowing its failure unchecked */
    public static <T> T get(Future<T> f) {
        try {
            return f.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException r) {
                throw r;
            }
            if (cause instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException(cause);
        }
    }

    /** @return the results of {@code tasks} run on {@code pool}, in task order */
    public static <T> List<T> all(ExecutorService pool, List<Callable<T>> tasks) {
        if (tasks.size() <= 1) {
            List<T> out = new ArrayList<>(tasks.size());
            for (Callable<T> task : tasks) {
                try {
                    out.add(task.call());
                } catch (RuntimeException e) {
                    throw e;
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
            return out;
        }
        List<Future<T>> futures = new ArrayList<>(tasks.size());
        for (Callable<T> task : tasks) {
            futures.add(pool.submit(task));
        }
        List<T> out = new ArrayList<>(tasks.size());
        for (Future<T> f : futures) {
            out.add(get(f));
        }
        return out;
    }
}
