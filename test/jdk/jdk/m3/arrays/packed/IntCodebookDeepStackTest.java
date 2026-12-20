// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A codebook decoded near the end of the thread stack does not end the VM
 * @modules jdk.m3.collections
 * @run main/othervm IntCodebookDeepStackTest
 */

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import jdk.m3.arrays.packed.IntCodebookNative;

public class IntCodebookDeepStackTest {
    private static final int BITS = 11;
    private static final int LENGTH = 2978;
    private static final int[] DICTIONARY = new int[1 << BITS];
    private static final byte[] INDICES = new byte[(LENGTH * BITS + 7) / 8];
    private static int decoded;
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
                IntCodebookDeepStackTest.class.getName(), "child"));
        Process child = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(child.getInputStream().readAllBytes());
        int exit = child.waitFor();
        System.out.println(output);
        if (exit != 0 || !output.contains("decoded=1 ")) {
            throw new AssertionError("child ended with " + exit);
        }
    }

    private static void child() throws Exception {
        for (int i = 0; i < DICTIONARY.length; i++) {
            DICTIONARY[i] = i * 31 + 7;
        }
        for (int i = 0; i < LENGTH; i++) {
            int id = i % DICTIONARY.length;
            for (int bit = 0; bit < BITS; bit++) {
                int at = i * BITS + bit;
                INDICES[at / 8] |= (byte) (((id >>> bit) & 1) << (at % 8));
            }
        }
        int[] values = decode();
        for (int i = 0; i < LENGTH; i++) {
            if (values[i] != DICTIONARY[i % DICTIONARY.length]) {
                throw new AssertionError("value " + i);
            }
        }
        Thread deep = new Thread(null, IntCodebookDeepStackTest::down, "deep", 1 << 20);
        deep.start();
        deep.join();
        System.out.println("decoded=" + decoded + " retried=" + retried);
    }

    private static int[] decode() {
        return IntCodebookNative.decodeRequired(INDICES, DICTIONARY, LENGTH, BITS);
    }

    /** Decodes once at the deepest point where the call itself still fits. */
    private static void down() {
        try {
            down();
        } catch (StackOverflowError nearEnd) {
            try {
                if (decode().length == LENGTH) {
                    decoded++;
                }
            } catch (StackOverflowError again) {
                retried++;
                throw again;
            }
        }
    }
}
