// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.next;

import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import jdk.m3.tooling.cpullm.next.core.JsonOut;

/**
 * JMX process metrics for scale runs: enabled by {@code -Djdk.m3.tooling.cpullm.next.metrics=FILE}; written as
 * canonical JSON when the command finishes (elapsed, heap pool peaks, committed heap, GC counts and time).
 */
final class Metrics {
    static final String PROPERTY = "jdk.m3.tooling.cpullm.next.metrics";
    private final long started = System.nanoTime();

    private Metrics() {
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            pool.resetPeakUsage();
        }
    }

    static Metrics start() {
        return System.getProperty(PROPERTY) == null ? null : new Metrics();
    }

    void finish(String command, int rc) throws IOException {
        long peakUsed = 0;
        long peakCommitted = 0;
        Map<String, Object> pools = new LinkedHashMap<>();
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() == MemoryType.HEAP && pool.getPeakUsage() != null) {
                peakUsed += pool.getPeakUsage().getUsed();
                peakCommitted += pool.getPeakUsage().getCommitted();
                pools.put(pool.getName(), pool.getPeakUsage().getUsed());
            }
        }
        long gcCount = 0;
        long gcMillis = 0;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            gcCount += Math.max(0, gc.getCollectionCount());
            gcMillis += Math.max(0, gc.getCollectionTime());
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("command", command);
        m.put("rc", rc);
        m.put("elapsed_ns", System.nanoTime() - started);
        m.put("heap_peak_used_bytes_sum_of_pools", peakUsed);
        m.put("heap_peak_committed_bytes_sum_of_pools", peakCommitted);
        m.put("heap_pool_peaks", pools);
        m.put("heap_max_bytes", Runtime.getRuntime().maxMemory());
        m.put("gc_count", gcCount);
        m.put("gc_time_ms", gcMillis);
        m.put("available_processors", Runtime.getRuntime().availableProcessors());
        m.put("libm", jdk.m3.tooling.cpullm.next.summary.Libm.platform().profile());
        Files.writeString(Path.of(System.getProperty(PROPERTY)), JsonOut.canonical(m) + "\n", StandardCharsets.UTF_8);
    }
}
