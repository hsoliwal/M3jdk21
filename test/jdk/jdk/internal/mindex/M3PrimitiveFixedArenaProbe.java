/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * GPLv2 with the Classpath exception.
 */
/* @test
 * @summary Optional fixed-virtual-address M3 image mapping smoke probe
 * @modules java.base/jdk.internal.mindex
 * @run main/othervm --add-exports=java.base/jdk.internal.mindex=ALL-UNNAMED M3PrimitiveFixedArenaProbe
 */
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import jdk.internal.mindex.M3PrimitiveFixedArena;
import jdk.internal.mindex.M3PrimitiveIdentity;

public class M3PrimitiveFixedArenaProbe {
    private static final long[] ADDRESSES = {
        0x6000_0000_0000L, 0x2000_0000_0000L, 0x30_0000_0000L};

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            utf8Process();
            return;
        }
        if (args.length == 1) {
            names();
            return;
        }
        M3PrimitiveFixedArena.loadForTest(Path.of(args[1]));
        try (M3PrimitiveFixedArena.Mapping mapping = M3PrimitiveFixedArena.open(
                Path.of(args[0]), 0x6000_0000_0000L)) {
            if (mapping == null) {
                System.out.println("M3_FIXED_ARENA_UNAVAILABLE");
            } else {
                if (mapping.addressOf(0) != mapping.baseAddress() + 64L)
                    throw new AssertionError("slot address mismatch");
                if (M3PrimitiveFixedArena.open(Path.of(args[0]), 0x6000_0000_0000L) != null)
                    throw new AssertionError("must not overwrite occupied virtual address");
                System.out.printf("M3_FIXED_ARENA_OK base=0x%x namespace=%s%n",
                        mapping.baseAddress(),
                        java.util.HexFormat.of().formatHex(mapping.namespace()));
            }
        }
    }

    /** File names outside ASCII need a UTF-8 locale, which the test harness does not set. */
    private static void utf8Process() throws Exception {
        ProcessBuilder builder = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--add-exports=java.base/jdk.internal.mindex=ALL-UNNAMED",
                "-cp", System.getProperty("java.class.path"),
                M3PrimitiveFixedArenaProbe.class.getName(), "names");
        builder.environment().put("LC_ALL", "C.UTF-8");
        int exit = builder.inheritIO().start().waitFor();
        if (exit != 0) throw new AssertionError("exit " + exit);
    }

    private static void names() throws Exception {
        mapImage("arena.image");
        if (System.getProperty("sun.jnu.encoding").equals("UTF-8")) {
            mapImage("arena-\u00e9\u20ac.image");
            mapImage("arena-\ud83d\ude00.image");
        } else {
            System.out.println("no UTF-8 file names in this locale");
        }
    }

    private static void mapImage(String name) throws Exception {
        Path image = Path.of(name);
        byte[] namespace = writeImage(image);
        boolean linux = System.getProperty("os.name").equals("Linux");
        for (long address : ADDRESSES) {
            M3PrimitiveFixedArena.Mapping mapping = M3PrimitiveFixedArena.open(image, address);
            if (mapping == null) continue;
            if (!linux) throw new AssertionError("mapped without a native library");
            try (mapping) {
                if (mapping.baseAddress() != address || mapping.addressOf(0) != address + 64
                        || mapping.size() != 1
                        || !Arrays.equals(mapping.namespace(), namespace)) {
                    throw new AssertionError("wrong mapping of " + name);
                }
                if (M3PrimitiveFixedArena.open(image, address) != null) {
                    throw new AssertionError("must not overwrite occupied virtual address");
                }
            }
            try (var again = M3PrimitiveFixedArena.open(image, address)) {
                if (again == null) throw new AssertionError("address still in use after close");
            }
            return;
        }
        if (linux) throw new AssertionError("no address is free for " + name);
    }

    private static byte[] writeImage(Path image) throws Exception {
        ByteBuffer bytes = ByteBuffer.allocate(80);
        bytes.putLong(0x4d335052494d3031L).putInt(1).putInt(1).putLong(80);
        bytes.put(64, (byte) M3PrimitiveIdentity.INT).putLong(72, 7);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(bytes.array(), 0, 16);
        digest.update(bytes.array(), 64, 16);
        byte[] namespace = digest.digest();
        bytes.put(24, namespace);
        Files.write(image, bytes.array());
        return namespace;
    }
}
