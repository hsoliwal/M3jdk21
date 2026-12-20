// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Adaptive packed values coded near the end of the thread stack do not end the VM
 * @modules jdk.m3.collections
 * @run main/othervm AdaptivePackedDeepStackTest
 */

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import jdk.m3.arrays.packed.AdaptivePackedIntNative;

public class AdaptivePackedDeepStackTest {
    private static final int BASE = -1000;
    private static final int BITS = 8;
    private static final int[] VALUES = new int[AdaptivePackedIntNative.MAX_ITEMS];
    private static byte[] packed;
    private static int coded;
    private static int retried;

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("child")) {
            child();
            return;
        }
        var command = new ArrayList<String>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString()));
        // The smallest zone Linux allows on x64. Windows on x64 has 8 pages by default.
        if (System.getProperty("os.name").equals("Linux")
                && System.getProperty("os.arch").equals("amd64")) {
            command.add("-XX:StackShadowPages=10");
        }
        command.addAll(List.of("-XX:-CreateCoredumpOnCrash",
                "-cp", System.getProperty("test.classes"),
                AdaptivePackedDeepStackTest.class.getName(), "child"));
        Process child = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(child.getInputStream().readAllBytes());
        int exit = child.waitFor();
        System.out.println(output);
        if (exit != 0 || !output.contains("coded=1 ")) {
            throw new AssertionError("child ended with " + exit);
        }
    }

    private static void child() throws Exception {
        for (int i = 0; i < VALUES.length; i++) {
            VALUES[i] = BASE + ((i * 37) & 0xFF);
        }
        packed = AdaptivePackedIntNative.encodeRequired(VALUES, BASE, BITS);
        if (!roundTrip()) {
            throw new AssertionError("values changed");
        }
        Thread deep = new Thread(null, AdaptivePackedDeepStackTest::down, "deep", 1 << 20);
        deep.start();
        deep.join();
        System.out.println("coded=" + coded + " retried=" + retried);
    }

    private static boolean roundTrip() {
        int[] decoded = AdaptivePackedIntNative.decodeRequired(packed, VALUES.length, BASE, BITS);
        byte[] again = AdaptivePackedIntNative.encodeRequired(VALUES, BASE, BITS);
        return Arrays.equals(VALUES, decoded) && Arrays.equals(packed, again);
    }

    /** Decodes and encodes once at the deepest point where the calls still fit. */
    private static void down() {
        try {
            down();
        } catch (StackOverflowError nearEnd) {
            try {
                if (roundTrip()) {
                    coded++;
                }
            } catch (StackOverflowError again) {
                retried++;
                throw again;
            }
        }
    }
}
