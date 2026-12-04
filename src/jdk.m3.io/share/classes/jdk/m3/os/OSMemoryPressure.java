// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.os;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

/**
 * Caller-driven, read-only Linux memory pressure evidence for existing M3 owners.
 *
 * <p>Reuses the first-party Synexia MIndex pressure-sampling semantics. A
 * cgroup-v2 {@code memory.pressure} snapshot is preferred; otherwise the
 * system-wide {@code /proc/pressure/memory} is reported explicitly as HOST.
 * Container and host pressure are never silently conflated, and a missing
 * report is UNAVAILABLE rather than a fabricated zero-pressure reading.</p>
 *
 * <p>No polling thread, timer, native library, eviction policy, JNI export or
 * NIO backend is installed. Consumers retain their own cache/pinning rules.
 * Android and every non-Linux-JDK platform remain unavailable until an
 * independently qualified platform bridge exists.</p>
 */
public final class OSMemoryPressure {
    private static final int MAX_INPUT_BYTES = 4096;

    private OSMemoryPressure() { }

    public enum Scope { CGROUP_V2, HOST, UNAVAILABLE }

    /** Kernel PSI average percentages over 10/60/300 seconds and total stall microseconds. */
    public record Stall(double avg10, double avg60, double avg300, long totalMicros) {
        public Stall {
            if (!validAverage(avg10) || !validAverage(avg60) ||
                    !validAverage(avg300) || totalMicros < 0) {
                throw new IllegalArgumentException("invalid memory pressure stall");
            }
        }
    }

    /** Immutable evidence, not a recommendation to evict correctness-owned objects. */
    public record Snapshot(Scope scope, Stall some, Stall full,
                           long currentBytes, long limitBytes) {
        public Snapshot {
            Objects.requireNonNull(scope, "scope");
            if ((scope == Scope.UNAVAILABLE) != (some == null && full == null)) {
                throw new IllegalArgumentException("pressure source must be explicit");
            }
            if (scope != Scope.UNAVAILABLE && (some == null || full == null)) {
                throw new IllegalArgumentException("PSI requires both some/full records");
            }
            if ((currentBytes == -1) != (limitBytes == -1)
                    || (limitBytes != -1 && (scope != Scope.CGROUP_V2 ||
                         currentBytes < 0 || limitBytes <= 0))) {
                throw new IllegalArgumentException("invalid scoped memory limit");
            }
        }
        /** True only if a finite cgroup v2 memory.max was actually read. */
        public boolean hasFiniteLimit() { return limitBytes > 0; }
        /** May exceed 1 during kernel reclaim; NaN means unknown, not zero. */
        public double usageRatio() {
            return hasFiniteLimit() ? (double) currentBytes / limitBytes : Double.NaN;
        }
        public boolean measured() { return scope != Scope.UNAVAILABLE; }
    }

    private static final Snapshot UNAVAILABLE =
            new Snapshot(Scope.UNAVAILABLE, null, null, -1, -1);

    /** Reads at most one explicitly requested snapshot, never retaining a file descriptor. */
    public static Snapshot sample() {
        return sample(OSCapabilities.current().platform(), Path.of("/proc/self/cgroup"),
                Path.of("/sys/fs/cgroup"), Path.of("/proc/pressure/memory"));
    }

    /** Package-local injectable file paths for deterministic contract testing. */
    static Snapshot sample(OSCapabilities.Platform platform, Path membership,
                           Path cgroupRoot, Path hostPressure) {
        Objects.requireNonNull(platform, "platform");
        Objects.requireNonNull(membership, "membership");
        Objects.requireNonNull(cgroupRoot, "cgroupRoot");
        Objects.requireNonNull(hostPressure, "hostPressure");
        if (platform != OSCapabilities.Platform.LINUX) return UNAVAILABLE;
        Snapshot local = readCgroup(membership, cgroupRoot);
        if (local != null) return local;
        Stall[] system = readPsi(hostPressure);
        return system == null ? UNAVAILABLE : new Snapshot(Scope.HOST, system[0], system[1], -1, -1);
    }

    private static Snapshot readCgroup(Path membership, Path root) {
        try {
            Path actual = resolveCgroupDirectory(membership, root);
            if (actual == null) return null;
            Stall[] stalls = readPsi(actual.resolve("memory.pressure"));
            if (stalls == null) return null;
            long current = -1, limit = -1;
            String usageText = boundedRead(actual.resolve("memory.current"));
            String maxText = boundedRead(actual.resolve("memory.max"));
            if (usageText != null && maxText != null && !maxText.strip().equals("max")) {
                try {
                    long parsedUsage = Long.parseLong(usageText.strip());
                    long parsedMax = Long.parseLong(maxText.strip());
                    if (parsedUsage >= 0 && parsedMax > 0) {
                        current = parsedUsage;
                        limit = parsedMax;
                    }
                } catch (NumberFormatException ignored) {
                    // A missing, unbounded or malformed limit is unknown, never zero.
                }
            }
            return new Snapshot(Scope.CGROUP_V2, stalls[0], stalls[1], current, limit);
        } catch (IOException | SecurityException | IllegalArgumentException ignored) {
            // Missing, denied or malformed scoped evidence uses explicit HOST scope.
            return null;
        }
    }

    /** Canonical cgroup-v2 membership, constrained to the declared root. */
    private static Path resolveCgroupDirectory(Path membership, Path root) throws IOException {
        Path canonicalRoot = root.toRealPath();
        String text = boundedRead(membership);
        if (text == null) return null;
        for (String line : text.split("\\R")) {
            if (!line.startsWith("0::")) continue;
            String directory = line.substring(3);
            if (!directory.startsWith("/")) return null;
            Path candidate = canonicalRoot.resolve(directory.substring(1)).normalize();
            if (!candidate.startsWith(canonicalRoot)) return null;
            Path actual = candidate.toRealPath();
            return actual.startsWith(canonicalRoot) ? actual : null;
        }
        return null;
    }

    private static final int MAX_HIERARCHY_LEVELS = 64;

    /**
     * Optional, caller-driven information about inherited cgroup-v2 hard limits.
     * The leaf PSI and finite-limit contract remain exactly those of {@link Snapshot}.
     * An ancestor's {@code memory.current} includes descendants and siblings; it
     * is never presented as the leaf's own usage. Headroom and utilization may
     * identify different limiting ancestors. A false complete flag means that
     * a required counter was missing, invalid, inaccessible or depth-capped.
     * This is sequential read-only telemetry, not an atomic kernel snapshot,
     * eviction authority, memory reservation or permission to enable native I/O.
     * Complete refers only to levels visible below the supplied cgroup mount:
     * a cgroup namespace may hide constraints above that mount.
     */
    public record HierarchyBudget(Snapshot leaf, int levelsChecked, boolean complete,
                                  long minimumHeadroomBytes, double maxUsageRatio) {
        public HierarchyBudget {
            Objects.requireNonNull(leaf, "leaf");
            if (levelsChecked < 0 || levelsChecked > MAX_HIERARCHY_LEVELS
                    || minimumHeadroomBytes < -1
                    || ((minimumHeadroomBytes == -1) != Double.isNaN(maxUsageRatio))
                    || (!Double.isNaN(maxUsageRatio)
                        && (!Double.isFinite(maxUsageRatio) || maxUsageRatio < 0))) {
                throw new IllegalArgumentException("invalid hierarchical memory evidence");
            }
            if (leaf.scope() != Scope.CGROUP_V2 &&
                    (complete || levelsChecked != 0 || minimumHeadroomBytes != -1)) {
                throw new IllegalArgumentException("non-cgroup hierarchy cannot be measured");
            }
        }
        /** Unknown is -1; zero means a measured limit has no remaining room. */
        public boolean hasFiniteConstraint() { return minimumHeadroomBytes >= 0; }
    }

    /** Actual host evidence; Android and other unqualified platforms stay unprobed. */
    public static HierarchyBudget sampleHierarchy() {
        return sampleHierarchy(OSCapabilities.current().platform(), Path.of("/proc/self/cgroup"),
                Path.of("/sys/fs/cgroup"), Path.of("/proc/pressure/memory"));
    }

    /** Package-local injected seam for deterministic, source-built verification. */
    static HierarchyBudget sampleHierarchy(OSCapabilities.Platform platform, Path membership,
                                           Path cgroupRoot, Path hostPressure) {
        Snapshot leaf = sample(platform, membership, cgroupRoot, hostPressure);
        if (leaf.scope() != Scope.CGROUP_V2) {
            return new HierarchyBudget(leaf, 0, false, -1, Double.NaN);
        }
        long minHeadroom = -1;
        double worstRatio = Double.NaN;
        int levels = 0;
        boolean complete = false;
        try {
            Path root = cgroupRoot.toRealPath();
            Path current = resolveCgroupDirectory(membership, cgroupRoot);
            if (current != null && !current.equals(root)) {
                // The hierarchy root has special controller file semantics and
                // does not expose all counters; inspect non-root cgroups only.
                while (levels < MAX_HIERARCHY_LEVELS && !current.equals(root)) {
                    if (!current.startsWith(root)) break;
                    levels++;
                    String maxText = boundedRead(current.resolve("memory.max"));
                    String usedText = boundedRead(current.resolve("memory.current"));
                    if (maxText == null || usedText == null) break;
                    long used = Long.parseLong(usedText.strip());
                    if (used < 0) break;
                    if (!maxText.strip().equals("max")) {
                        long max = Long.parseLong(maxText.strip());
                        if (max <= 0) break;
                        long remaining = Math.max(0L, max - used);
                        double ratio = (double) used / max;
                        minHeadroom = minHeadroom < 0 ? remaining
                                : Math.min(minHeadroom, remaining);
                        worstRatio = Double.isNaN(worstRatio) ? ratio
                                : Math.max(worstRatio, ratio);
                    }
                    current = current.getParent();
                    if (current == null) break;
                }
                complete = current != null && current.equals(root);
            }
        } catch (IOException | SecurityException | IllegalArgumentException ignored) {
            // Preserve independently measured partial evidence but never
            // silently claim that every ancestor was inspected.
        }
        return new HierarchyBudget(leaf, levels, complete, minHeadroom, worstRatio);
    }

    /**
     * Local kernel reclaim evidence; unlike {@code memory.events},
     * {@code memory.events.local} does not include descendant events.
     * Counters are cumulative for this cgroup and are not a rate, an
     * eviction signal or a monotonic process identifier. A counter
     * reset/recreated cgroup must not be subtracted from another sample.
     * The {@code oomGroupKill} field can be unknown (-1) on older kernels.
     */
    public record LocalEvents(long low, long high, long max, long oom,
                              long oomKill, long oomGroupKill) {
        public LocalEvents {
            if (low < 0 || high < 0 || max < 0 || oom < 0 || oomKill < 0
                    || oomGroupKill < -1) {
                throw new IllegalArgumentException("invalid local memory events");
            }
        }
    }

    /**
     * One caller-driven cgroup-local reclaim reading. A missing, denied,
     * malformed or non-Linux source is UNAVAILABLE rather than a fabricated
     * zero-throttling reading. The soft memory.high boundary is distinct
     * from the hard memory.max limit exposed by hierarchy sampling.
     */
    public record ReclaimSnapshot(Scope scope, long currentBytes,
                                  long highBytes, LocalEvents events) {
        public ReclaimSnapshot {
            Objects.requireNonNull(scope, "scope");
            if (scope == Scope.HOST || (scope == Scope.UNAVAILABLE) != (events == null)
                    || (scope == Scope.UNAVAILABLE && (currentBytes != -1 || highBytes != -1))
                    || (scope == Scope.CGROUP_V2 && (currentBytes < 0 || highBytes < -1))) {
                throw new IllegalArgumentException("invalid reclaim scope or counters");
            }
        }
        /** High=-1 means unlimited, not a measured zero budget. */
        public boolean hasFiniteHigh() { return highBytes >= 0; }
        /** -1 means unknown, while zero is a measured exhausted soft limit. */
        public long highHeadroomBytes() {
            return hasFiniteHigh() ? Math.max(0, highBytes - currentBytes) : -1;
        }
    }

    private static final ReclaimSnapshot UNAVAILABLE_RECLAIM =
            new ReclaimSnapshot(Scope.UNAVAILABLE, -1, -1, null);

    /** Read-only cgroup v2 local reclaim evidence; no native/JNI dependencies. */
    public static ReclaimSnapshot sampleLocalReclaim() {
        return sampleLocalReclaim(OSCapabilities.current().platform(), Path.of("/proc/self/cgroup"),
                Path.of("/sys/fs/cgroup"));
    }

    /** Injected cgroup paths for deterministic kernel-protocol testing. */
    static ReclaimSnapshot sampleLocalReclaim(OSCapabilities.Platform platform, Path membership,
                                              Path cgroupRoot) {
        Objects.requireNonNull(platform, "platform");
        Objects.requireNonNull(membership, "membership");
        Objects.requireNonNull(cgroupRoot, "cgroupRoot");
        if (platform != OSCapabilities.Platform.LINUX) return UNAVAILABLE_RECLAIM;
        try {
            Path directory = resolveCgroupDirectory(membership, cgroupRoot);
            if (directory == null || directory.equals(cgroupRoot.toRealPath())) {
                return UNAVAILABLE_RECLAIM;
            }
            String eventText = boundedRead(directory.resolve("memory.events.local"));
            String highText = boundedRead(directory.resolve("memory.high"));
            String usedText = boundedRead(directory.resolve("memory.current"));
            if (eventText == null || highText == null || usedText == null) {
                return UNAVAILABLE_RECLAIM;
            }
            LocalEvents events = parseLocalEvents(eventText);
            if (events == null) return UNAVAILABLE_RECLAIM;
            String boundary = highText.strip();
            long high = boundary.equals("max") ? -1 : Long.parseLong(boundary);
            long current = Long.parseLong(usedText.strip());
            if (high < -1 || current < 0) return UNAVAILABLE_RECLAIM;
            return new ReclaimSnapshot(Scope.CGROUP_V2, current, high, events);
        } catch (IOException | SecurityException | IllegalArgumentException failure) {
            return UNAVAILABLE_RECLAIM;
        }
    }

    /** Append-only event name selection. Unknown future kernel names are ignored. */
    private static LocalEvents parseLocalEvents(String text) {
        long[] values = {-1, -1, -1, -1, -1, -1};
        int seen = 0;
        for (String line : text.split("\\R")) {
            if (line.isBlank()) continue;
            String[] fields = line.strip().split("\\s+");
            if (fields.length != 2) return null;
            int slot = switch (fields[0]) {
                case "low" -> 0;
                case "high" -> 1;
                case "max" -> 2;
                case "oom" -> 3;
                case "oom_kill" -> 4;
                case "oom_group_kill" -> 5;
                default -> -1;
            };
            if (slot < 0) continue;
            if ((seen & (1 << slot)) != 0) return null;
            long value = Long.parseLong(fields[1]);
            if (value < 0) return null;
            seen |= 1 << slot;
            values[slot] = value;
        }
        // Newer kernels can add counters. Five old, documented fields are
        // mandatory; oom_group_kill is optional on older supported kernels.
        if ((seen & 31) != 31) return null;
        return new LocalEvents(values[0], values[1], values[2], values[3],
                values[4], values[5]);
    }

    private static Stall[] readPsi(Path path) {
        try {
            String text = boundedRead(path);
            if (text == null) return null;
            Stall some = null, full = null;
            for (String line : text.split("\\R")) {
                if (line.isBlank()) continue;
                if (line.startsWith("some ")) {
                    if (some != null) return null;
                    some = parseStall(line.substring(5));
                } else if (line.startsWith("full ")) {
                    if (full != null) return null;
                    full = parseStall(line.substring(5));
                } else {
                    return null;
                }
            }
            return some == null || full == null ? null : new Stall[]{some, full};
        } catch (IOException | SecurityException | IllegalArgumentException ignored) {
            return null;
        }
    }

    private static Stall parseStall(String line) {
        // Bounded kernel text; fields are named to avoid positional reliance.
        double avg10 = Double.NaN, avg60 = Double.NaN, avg300 = Double.NaN;
        long total = -1;
        int seen = 0;
        for (String field : line.trim().split("\\s+")) {
            int equals = field.indexOf('=');
            if (equals < 1 || equals == field.length() - 1) {
                throw new IllegalArgumentException("bad PSI token");
            }
            String name = field.substring(0, equals), value = field.substring(equals + 1);
            int bit = switch (name) {
                case "avg10" -> 1;
                case "avg60" -> 2;
                case "avg300" -> 4;
                case "total" -> 8;
                default -> throw new IllegalArgumentException("unknown PSI token");
            };
            if ((seen & bit) != 0) throw new IllegalArgumentException("duplicate PSI token");
            seen |= bit;
            switch (bit) {
                case 1 -> avg10 = Double.parseDouble(value);
                case 2 -> avg60 = Double.parseDouble(value);
                case 4 -> avg300 = Double.parseDouble(value);
                case 8 -> total = Long.parseLong(value);
                default -> throw new AssertionError();
            }
        }
        if (seen != 15) throw new IllegalArgumentException("incomplete PSI record");
        return new Stall(avg10, avg60, avg300, total);
    }

    private static boolean validAverage(double value) {
        return Double.isFinite(value) && value >= 0 && value <= 100;
    }

    private static String boundedRead(Path path) throws IOException {
        // Never follow a final-component symlink from a cgroup membership.
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return null;
        try (var channel = Files.newByteChannel(path,
                java.util.Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS));
             InputStream input = Channels.newInputStream(channel)) {
            byte[] contents = input.readNBytes(MAX_INPUT_BYTES + 1);
            if (contents.length > MAX_INPUT_BYTES) return null;
            try {
                return StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(contents)).toString();
            } catch (CharacterCodingException malformed) {
                return null;
            }
        }
    }
}
