// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.os;

import java.util.Objects;

/**
 * Read-only native OS admission for optional M3 I/O backends.
 *
 * <p>A kernel version or OS name never makes a feature available. A feature is
 * AVAILABLE only following an ABI-matched, successful runtime native probe.
 * Policy denial, resource exhaustion and missing native libraries are separate
 * outcomes. This class does not replace NIO, enable an accelerated backend,
 * allocate persistent kernel rings or change any Java 21 contract.</p>
 */
public final class OSCapabilities {
    private OSCapabilities() { }
    private static final Status[] STATUS_LUT = Status.values();

    public enum Platform {
        LINUX, ANDROID, WINDOWS, MACOS, IOS, FREEBSD, NETBSD, OPENBSD,
        AIX, SOLARIS, ILLUMOS, OTHER;

        // Preserve the original Linux ABI. Geometry-only ports carry distinct identities so a
        // mismatched library cannot admit another platform's geometry or Linux feature probes.
        int nativeProbeAbi() {
            return switch (this) {
                case LINUX -> 1;
                case WINDOWS -> 0x0201;
                case MACOS -> 0x0301;
                default -> 0;
            };
        }
    }

    /** Append-only native feature IDs; never interpret the enum ordinal as an ABI. */
    public enum Feature {
        LINUX_IO_URING(0), LINUX_PIDFD(1), LINUX_OPENAT2(2), LINUX_STATX(3),
        WINDOWS_IO_RING(-1), WINDOWS_IOCP(-1), BSD_KQUEUE(-1), FREEBSD_INOTIFY(-1);
        private final int nativeId;
        Feature(int nativeId) { this.nativeId = nativeId; }
        int nativeId() { return nativeId; }

        boolean appliesTo(Platform platform) {
            return switch (this) {
                case LINUX_IO_URING, LINUX_PIDFD, LINUX_OPENAT2, LINUX_STATX ->
                        platform == Platform.LINUX || platform == Platform.ANDROID;
                case WINDOWS_IO_RING, WINDOWS_IOCP -> platform == Platform.WINDOWS;
                case BSD_KQUEUE -> platform == Platform.MACOS || platform == Platform.IOS
                        || platform == Platform.FREEBSD || platform == Platform.OPENBSD
                        || platform == Platform.NETBSD;
                case FREEBSD_INOTIFY -> platform == Platform.FREEBSD;
            };
        }
    }

    public enum Status {
        /** An actual native probe succeeded in the current process. */
        AVAILABLE,
        /** Native syscall/API was reported absent or unsupported. */
        UNSUPPORTED,
        /** Kernel, OS policy or sandbox denied the actual probe. */
        POLICY_DENIED,
        /** Transient resource condition; do not cache as permanently absent. */
        RESOURCE_LIMIT,
        /** Probe failed with a different OS error. */
        PROBE_ERROR,
        /** No qualified, ABI-matched native probe has been executed. */
        UNPROBED,
        /** The feature is for a different OS family. */
        NOT_APPLICABLE
    }

    /**
     * Immutable, array-backed process snapshot. Each lookup is O(1) without
     * a per-feature entry object. Do not persist it across process launches.
     */
    public static final class Snapshot {
        private final Platform platform;
        private final boolean nativeLoaded;
        private final int pageSizeBytes;
        private final int mappingOffsetGranularityBytes;
        private final byte[] statuses;
        private final int[] errors;

        private Snapshot(Platform platform, boolean nativeLoaded, int pageSizeBytes,
                         int mappingOffsetGranularityBytes, byte[] statuses, int[] errors) {
            this.platform = platform;
            this.nativeLoaded = nativeLoaded;
            this.pageSizeBytes = pageSizeBytes;
            this.mappingOffsetGranularityBytes = mappingOffsetGranularityBytes;
            this.statuses = statuses.clone();
            this.errors = errors.clone();
        }

        public Platform platform() { return platform; }
        public boolean nativeLoaded() { return nativeLoaded; }
        /** Zero means unknown; never assume 4096-byte pages. */
        public int pageSizeBytes() { return pageSizeBytes; }
        /**
         * Required alignment of an ordinary file mapping offset, in bytes, or zero if unknown.
         * Windows reports its allocation granularity separately from the memory page size.
         */
        public int mappingOffsetGranularityBytes() { return mappingOffsetGranularityBytes; }
        public Status status(Feature feature) {
            return STATUS_LUT[Byte.toUnsignedInt(statuses[Objects.requireNonNull(feature).ordinal()])];
        }
        public int osError(Feature feature) {
            return errors[Objects.requireNonNull(feature).ordinal()];
        }
        public boolean supports(Feature feature) { return status(feature) == Status.AVAILABLE; }
        /** No accelerated I/O path is enabled merely by detecting a syscall. */
        public String defaultIoBackend() { return "JDK_NIO"; }
    }

    /** Actual native driver; the package-private seam is only for deterministic tests. */
    interface KernelProbe {
        boolean ready();
        default boolean ready(Platform platform) { return ready(); }
        int pageSize();
        default int windowsAllocationGranularity() { return 0; }
        /** result = (positive errno << 8) | status; 0 means AVAILABLE. */
        int probe(int nativeFeatureId);
    }

    private static final KernelProbe HOST_PROBE = new KernelProbe() {
        public boolean ready() { return NativeProbe.AVAILABLE; }
        public boolean ready(Platform platform) { return NativeProbe.matches(platform); }
        public int pageSize() { return NativeProbe.pageSize(); }
        public int windowsAllocationGranularity() {
            return NativeProbe.windowsAllocationGranularity();
        }
        public int probe(int id) { return NativeProbe.query(id); }
    };

    private static final class HostHolder {
        static final Snapshot CURRENT = recheck();
    }

    public static Snapshot current() { return HostHolder.CURRENT; }

    /** Explicit fresh query after resource-policy changes; does not alter the cached snapshot. */
    public static Snapshot recheck() {
        return inspect(safeProperty("os.name"), safeProperty("java.vm.name"),
                safeProperty("java.runtime.name"), HOST_PROBE);
    }

    static Platform platformFor(String osName, String vmName, String runtimeName) {
        String os = osName == null ? "" : osName.toLowerCase(java.util.Locale.ROOT);
        String vm = vmName == null ? "" : vmName.toLowerCase(java.util.Locale.ROOT);
        String runtime = runtimeName == null ? "" : runtimeName.toLowerCase(java.util.Locale.ROOT);
        if (os.contains("android") || vm.contains("dalvik") || vm.contains("android")
                || runtime.contains("android"))
            return Platform.ANDROID;
        if (os.equals("ios") || os.contains("iphone") || os.contains("ipad"))
            return Platform.IOS;
        if (os.contains("linux")) return Platform.LINUX;
        if (os.contains("windows")) return Platform.WINDOWS;
        if (os.contains("mac") || os.contains("darwin")) return Platform.MACOS;
        if (os.contains("freebsd")) return Platform.FREEBSD;
        if (os.contains("netbsd")) return Platform.NETBSD;
        if (os.contains("openbsd")) return Platform.OPENBSD;
        if (os.contains("aix")) return Platform.AIX;
        if (os.contains("illumos")) return Platform.ILLUMOS;
        if (os.contains("sunos") || os.contains("solaris")) return Platform.SOLARIS;
        return Platform.OTHER;
    }

    private static String safeProperty(String key) {
        try { return System.getProperty(key, ""); }
        catch (SecurityException denied) { return ""; }
    }

    static Snapshot inspect(String osName, String vmName, String runtimeName, KernelProbe probe) {
        Objects.requireNonNull(probe, "probe");
        Platform platform = platformFor(osName, vmName, runtimeName);
        boolean admitted = platform.nativeProbeAbi() != 0 && probe.ready(platform);
        int pageSize = 0;
        int granularity = 0;
        if (admitted) {
            try {
                pageSize = checkedPowerOfTwo(probe.pageSize(), 512, 1 << 20);
            } catch (UnsatisfiedLinkError | SecurityException unavailable) {
                // A partially installed library can still answer independent feature probes.
            }
            if (platform == Platform.WINDOWS) {
                try {
                    granularity = checkedPowerOfTwo(probe.windowsAllocationGranularity(),
                            Math.max(512, pageSize), 1 << 30);
                } catch (UnsatisfiedLinkError | SecurityException unavailable) {
                    // Never substitute the usually smaller Windows page size.
                }
            } else {
                // Ordinary mmap offsets on Linux and macOS are multiples of the base page size.
                granularity = pageSize;
            }
        }
        Feature[] features = Feature.values();
        byte[] status = new byte[features.length];
        int[] osErrors = new int[features.length];
        for (Feature feature : features) {
            Status state;
            int osError = 0;
            if (!feature.appliesTo(platform)) {
                state = Status.NOT_APPLICABLE;
            } else if (!admitted || feature.nativeId() < 0) {
                state = Status.UNPROBED;
            } else {
                int result;
                try { result = probe.probe(feature.nativeId()); }
                catch (UnsatisfiedLinkError | SecurityException failure) { result = -1; }
                int kind = result & 0xff;
                osError = result < 0 ? 0 : result >>> 8;
                state = switch (kind) {
                    case 0 -> osError == 0 ? Status.AVAILABLE : Status.PROBE_ERROR;
                    case 1 -> Status.UNSUPPORTED;
                    case 2 -> Status.POLICY_DENIED;
                    case 3 -> Status.RESOURCE_LIMIT;
                    case 4 -> Status.PROBE_ERROR;
                    default -> Status.PROBE_ERROR;
                };
                if (result < 0 || osError > 4095) {
                    state = Status.PROBE_ERROR;
                    osError = 0;
                }
            }
            status[feature.ordinal()] = (byte) state.ordinal();
            osErrors[feature.ordinal()] = osError;
        }
        return new Snapshot(platform, admitted, pageSize, granularity, status, osErrors);
    }

    private static int checkedPowerOfTwo(int value, int min, int max) {
        return value >= min && value <= max && Integer.bitCount(value) <= 1 ? value : 0;
    }
}
