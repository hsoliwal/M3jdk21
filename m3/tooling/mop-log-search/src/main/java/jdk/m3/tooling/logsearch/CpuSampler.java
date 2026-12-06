/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * In-JVM CPU sampler: system and process CPU load (com.sun.management.OperatingSystemMXBean) every
 * period, tagged with the current phase, appended to a TSV. Complements the external PowerShell
 * Win32_Processor LoadPercentage sampler.
 */
final class CpuSampler implements AutoCloseable {
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "cpu-sampler");
        t.setDaemon(true);
        return t;
    });
    private final com.sun.management.OperatingSystemMXBean os =
            (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
    private final Path out;
    private final String run;
    private volatile String phase = "start";

    CpuSampler(Path out, String run, long periodMs) throws IOException {
        this.out = out;
        this.run = run;
        if (!Files.exists(out)) {
            Files.writeString(out, "utc\trun\tphase\tsystem_cpu_pct\tprocess_cpu_pct\theap_used_mb\n",
                    StandardCharsets.UTF_8);
        }
        timer.scheduleAtFixedRate(this::sample, 0, periodMs, TimeUnit.MILLISECONDS);
    }

    void phase(String p) {
        phase = p;
        sample();
    }

    private synchronized void sample() {
        Runtime rt = Runtime.getRuntime();
        String row = String.format(Locale.ROOT, "%s\t%s\t%s\t%.1f\t%.1f\t%d%n", Instant.now(), run, phase,
                100 * os.getCpuLoad(), 100 * os.getProcessCpuLoad(), (rt.totalMemory() - rt.freeMemory()) >> 20);
        try {
            Files.writeString(out, row, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        timer.shutdownNow();
        phase("end");
    }
}
