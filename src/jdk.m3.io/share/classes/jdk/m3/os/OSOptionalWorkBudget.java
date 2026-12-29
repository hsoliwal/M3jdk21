// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.os;

import java.util.Objects;

/**
 * Caller-driven optional-work budgets from already-qualified OS pressure evidence.
 *
 * <p>Only optional prefetch, scratch, background workers and viewport OVERSCAN
 * may be scaled. Correctness-owned storage, visible rows, pinned objects,
 * ongoing tasks and mandatory work are never cancelled or evicted here.
 * Missing OS evidence leaves the requested optional budget unchanged and is
 * marked UNMEASURED, not proof that the host is pressure-free. A sample is
 * collected only when {@link #sample(int, int, long)} is explicitly called;
 * no scheduler, JNI binding, cache or per-row object is created.</p>
 */
public final class OSOptionalWorkBudget {
    private static final double PSI_SOFT_START = 2.0;
    private static final double PSI_HARD_STOP = 20.0;
    private static final double CGROUP_SOFT = 0.70;
    private static final double CGROUP_HARD = 0.96;

    private OSOptionalWorkBudget() { }

    /**
     * Immutable optional-budget result. A zero optional-worker budget never
     * means a correctness operation can be skipped; it means stop scheduling
     * NEW discretionary background work until a later explicit sample.
     */
    public record Plan(OSMemoryPressure.Scope scope, boolean measured,
                       double availabilityRatio, int extraRows, int optionalWorkers,
                       long optionalScratchBytes) {
        public Plan {
            Objects.requireNonNull(scope, "scope");
            if (measured != (scope != OSMemoryPressure.Scope.UNAVAILABLE)
                    || !Double.isFinite(availabilityRatio)
                    || availabilityRatio < 0.0 || availabilityRatio > 1.0
                    || extraRows < 0 || optionalWorkers < 0 || optionalScratchBytes < 0) {
                throw new IllegalArgumentException("invalid optional-work plan");
            }
            if (!measured && availabilityRatio != 1.0) {
                throw new IllegalArgumentException("unmeasured budget cannot infer pressure");
            }
        }
        /** The plan never reserves, allocates, schedules or evicts anything. */
        public boolean permitsNewOptionalWork() { return optionalWorkers != 0; }
    }

    /** Explicit, potentially filesystem-reading cold-path sample. Never call per row. */
    public static Plan sample(int requestedExtraRows, int requestedOptionalWorkers,
                              long requestedOptionalScratchBytes) {
        return plan(OSMemoryPressure.sample(), requestedExtraRows,
                requestedOptionalWorkers, requestedOptionalScratchBytes);
    }

    /** Pure, deterministic conversion of one immutable OS snapshot. */
    public static Plan plan(OSMemoryPressure.Snapshot sample, int requestedExtraRows,
                            int requestedOptionalWorkers, long requestedOptionalScratchBytes) {
        Objects.requireNonNull(sample, "sample");
        if (requestedExtraRows < 0 || requestedOptionalWorkers < 0
                || requestedOptionalScratchBytes < 0) {
            throw new IllegalArgumentException("negative optional-work request");
        }
        double ratio = 1.0;
        if (sample.measured()) {
            double stall = Math.max(sample.some().avg10(), sample.full().avg10());
            ratio = Math.min(ratio, scale(stall, PSI_SOFT_START, PSI_HARD_STOP));
            if (sample.hasFiniteLimit()) {
                // Kernel memory.current can briefly exceed memory.max during
                // reclaim. Do not clamp usage to 1 and claim spare headroom.
                ratio = Math.min(ratio, scale(sample.usageRatio(),
                        CGROUP_SOFT, CGROUP_HARD));
            }
        }
        return new Plan(sample.scope(), sample.measured(), ratio,
                scaleInt(requestedExtraRows, ratio),
                scaleInt(requestedOptionalWorkers, ratio),
                scaleLong(requestedOptionalScratchBytes, ratio));
    }

    private static double scale(double pressure, double soft, double hard) {
        if (pressure <= soft) return 1.0;
        if (pressure >= hard) return 0.0;
        return Math.max(0.0, Math.min(1.0, (hard - pressure) / (hard - soft)));
    }

    private static int scaleInt(int requested, double ratio) {
        return ratio >= 1.0 ? requested : (int) Math.floor(requested * ratio);
    }

    private static long scaleLong(long requested, double ratio) {
        // Special-case unity so Long.MAX_VALUE is exact despite the 53-bit
        // mantissa of a double. A saturated cast is always <= requested.
        return ratio >= 1.0 ? requested : Math.min(requested,
                (long) Math.floor(requested * ratio));
    }
}
