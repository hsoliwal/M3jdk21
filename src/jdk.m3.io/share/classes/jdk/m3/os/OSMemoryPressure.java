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
                if (!actual.startsWith(canonicalRoot)) return null;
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
            }
        } catch (IOException | SecurityException | IllegalArgumentException ignored) {
            // Any missing, denied or malformed cgroup evidence falls through to
            // an explicitly HOST-scoped sample, not an inferred cgroup result.
        }
        return null;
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
