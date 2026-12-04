// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.os;

/** Optional target-specific JNI support, loaded on the first snapshot request. */
final class NativeProbe {
    private static final int LOADED_ABI = load();
    static final boolean AVAILABLE = LOADED_ABI != 0;
    private NativeProbe() { }

    private static int load() {
        try {
            if (Boolean.getBoolean("m3.os.disableNative")) return 0;
            String os = System.getProperty("os.name", "");
            String vm = System.getProperty("java.vm.name", "");
            String runtime = System.getProperty("java.runtime.name", "");
            int expected = OSCapabilities.platformFor(os, vm, runtime).nativeProbeAbi();
            if (expected == 0) return 0;
            System.loadLibrary("m3osprobe");
            return abiVersion0() == expected ? expected : 0;
        } catch (UnsatisfiedLinkError | SecurityException failure) {
            return 0;
        }
    }

    static boolean matches(OSCapabilities.Platform platform) {
        return AVAILABLE && LOADED_ABI == platform.nativeProbeAbi();
    }

    static int query(int id) {
        return LOADED_ABI == OSCapabilities.Platform.LINUX.nativeProbeAbi() ? probe0(id) : -1;
    }
    static int pageSize() { return AVAILABLE ? pageSize0() : 0; }
    static int windowsAllocationGranularity() {
        return LOADED_ABI == OSCapabilities.Platform.WINDOWS.nativeProbeAbi()
                ? windowsAllocationGranularity0() : 0;
    }
    private static native int windowsAllocationGranularity0();
    private static native int abiVersion0();
    private static native int pageSize0();
    private static native int probe0(int featureId);
}
