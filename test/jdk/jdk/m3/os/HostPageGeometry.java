// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Compare installed native M3 page geometry with the VM, NIO and a real mapped file
 * @requires (os.family == "linux" | os.family == "mac" | os.family == "windows")
 * @modules jdk.m3.io/jdk.m3.os
 *          java.base/jdk.internal.misc
 *          java.base/sun.nio.ch:+open
 * @run main/othervm HostPageGeometry
 * @run main/othervm -Dm3.os.disableNative=true HostPageGeometry disabled
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

import jdk.internal.misc.Unsafe;
import jdk.m3.os.OSCapabilities;
import jdk.m3.os.OSCapabilities.Platform;
import jdk.m3.os.PageGeometry;

public class HostPageGeometry {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void checkPlatformRecheck(OSCapabilities.Snapshot original) {
        String osName = System.getProperty("os.name");
        try {
            for (Platform target : List.of(Platform.LINUX, Platform.MACOS, Platform.WINDOWS)) {
                if (target == original.platform()) continue;
                String name = target == Platform.MACOS ? "Mac OS X" : target.name();
                System.setProperty("os.name", name);
                var other = OSCapabilities.recheck();
                check(other.platform() == target && !other.nativeLoaded(),
                        "loaded probe admitted for " + target);
                check(other.pageSizeBytes() == 0 && other.mappingOffsetGranularityBytes() == 0
                                && PageGeometry.measured(other).isEmpty(),
                        "mismatched platform supplied geometry");
                for (var feature : OSCapabilities.Feature.values()) {
                    var state = other.status(feature);
                    check(state == OSCapabilities.Status.UNPROBED
                                    || state == OSCapabilities.Status.NOT_APPLICABLE,
                            "mismatched platform supplied native status for " + feature);
                }
                check("JDK_NIO".equals(other.defaultIoBackend()), "I/O backend changed");
                check(OSCapabilities.current() == original, "cached snapshot was replaced");
            }
        } finally {
            if (osName == null) System.clearProperty("os.name");
            else System.setProperty("os.name", osName);
        }
        var restored = OSCapabilities.recheck();
        check(OSCapabilities.current() == original && restored.platform() == original.platform()
                        && restored.nativeLoaded()
                        && restored.pageSizeBytes() == original.pageSizeBytes()
                        && restored.mappingOffsetGranularityBytes()
                                == original.mappingOffsetGranularityBytes(),
                "restored platform did not recover its native geometry");
    }

    public static void main(String[] args) throws Exception {
        var snapshot = OSCapabilities.current();
        var fresh = OSCapabilities.recheck();
        check(snapshot == OSCapabilities.current(), "cached snapshot changed");
        check(fresh.pageSizeBytes() == snapshot.pageSizeBytes(), "page size changed");
        check(fresh.mappingOffsetGranularityBytes() == snapshot.mappingOffsetGranularityBytes(),
                "mapping offset granularity changed");
        check("JDK_NIO".equals(snapshot.defaultIoBackend()), "unexpected default I/O backend");
        for (var feature : OSCapabilities.Feature.values()) {
            if (snapshot.platform() != OSCapabilities.Platform.LINUX) {
                check(!snapshot.supports(feature), "geometry admitted " + feature);
            }
        }
        if (args.length != 0) {
            check(!snapshot.nativeLoaded() && snapshot.pageSizeBytes() == 0
                    && snapshot.mappingOffsetGranularityBytes() == 0
                    && PageGeometry.measured(snapshot).isEmpty(),
                    "disabled probe supplied geometry");
            return;
        }
        check(snapshot.nativeLoaded(),
                "installed native probe could not load on " + snapshot.platform());
        var geometry = PageGeometry.measured(snapshot).orElseThrow();
        int granularity = snapshot.mappingOffsetGranularityBytes();
        check(geometry.pageBytes() == Unsafe.getUnsafe().pageSize(), "different VM page size");
        // The product's existing FileChannel dispatcher owns the offset alignment used by map().
        Field field = Class.forName("sun.nio.ch.FileChannelImpl").getDeclaredField("nd");
        field.setAccessible(true);
        Method getAlignment = field.getType().getDeclaredMethod("allocationGranularity");
        getAlignment.setAccessible(true);
        long nioGranularity = (long) getAlignment.invoke(field.get(null));
        check(granularity == nioGranularity, "different NIO mapping alignment: "
                + granularity + " versus " + nioGranularity);

        Path file = Files.createTempFile("m3-geometry-", ".bin");
        try (FileChannel channel = FileChannel.open(file,
                StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            long position = 2L * granularity - 1;
            byte[] markers = { 17, 29 };
            ByteBuffer data = ByteBuffer.wrap(markers);
            while (data.hasRemaining()) channel.write(data, position + data.position());
            var window = geometry.planWindow(position, markers.length, granularity);
            check(window.alignedFileOffset() == granularity
                            && window.viewOffsetBytes() == granularity - 1,
                    "misaligned mapping plan");
            MappedByteBuffer view = channel.map(FileChannel.MapMode.READ_ONLY,
                    window.alignedFileOffset(), window.mapBytes());
            try {
                for (int i = 0; i < markers.length; i++) {
                    check(view.get(window.viewOffsetBytes() + i) == markers[i],
                            "wrong mapped bytes");
                }
            } finally {
                Unsafe.getUnsafe().invokeCleaner(view);
            }
        } finally {
            Files.delete(file);
        }
        checkPlatformRecheck(snapshot);
    }
}
