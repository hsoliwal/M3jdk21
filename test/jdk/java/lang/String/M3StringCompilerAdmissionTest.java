/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and contributors
 *
 * @test
 * @summary Observe the effective interpreter boundary for ordinary M3-backed String despite compiler requests
 * @modules java.management
 *          jdk.management
 *          java.base/java.lang:open
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -Xcomp -XX:+UseM3StringStorage M3StringCompilerAdmissionTest xcomp-before
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage -Xcomp M3StringCompilerAdmissionTest xcomp-after
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseCompiler -XX:+UseM3StringStorage M3StringCompilerAdmissionTest compiler-before
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage -XX:+UseCompiler M3StringCompilerAdmissionTest compiler-after
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage -XX:TieredStopAtLevel=1 -Xbatch M3StringCompilerAdmissionTest c1-requested
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage -XX:-TieredCompilation -Xbatch M3StringCompilerAdmissionTest c2-requested
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -Xcomp -XX:+UseM3StringStorage -XX:-CompactStrings M3StringCompilerAdmissionTest xcomp-before-wide
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage -XX:-CompactStrings -Xcomp M3StringCompilerAdmissionTest xcomp-after-wide
 */

import com.sun.management.HotSpotDiagnosticMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.ByteOrder;

/** A successful compiler request is not evidence that a method was compiled. */
public final class M3StringCompilerAdmissionTest {
    private M3StringCompilerAdmissionTest() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            throw new IllegalArgumentException("one requested-configuration label is required");
        }
        HotSpotDiagnosticMXBean vm =
                ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
        if (vm == null) {
            throw new AssertionError("HotSpot diagnostic bean is required for observed VM flags");
        }
        requireFlag(vm, "UseM3StringStorage", true);
        requireFlag(vm, "UseCompiler", false);
        requireFlag(vm, "TieredCompilation", false);
        requireFlag(vm, "UseStringDeduplication", false);
        String mode = System.getProperty("java.vm.info");
        if (mode == null || !mode.startsWith("interpreted mode")) {
            throw new AssertionError("M3 interpreter boundary changed: " + mode);
        }

        // Primitive code units are the independent oracle. Include NUL, an unpaired
        // high surrogate and an unpaired low surrogate; UTF-8 replacement is invalid.
        char[] units = {'m', '3', 0, (char) 0xd800, 'X', (char) 0xdc00, (char) 0x0100};
        String value = new String(units);
        Field storage = String.class.getDeclaredField("m3");
        Field retainedValue = String.class.getDeclaredField("value");
        Field retainedCoder = String.class.getDeclaredField("coder");
        storage.setAccessible(true);
        retainedValue.setAccessible(true);
        retainedCoder.setAccessible(true);
        boolean compactStrings = Boolean.parseBoolean(vm.getVMOption("CompactStrings").getValue());
        byte[] originalShadow = requireM3(
                value, units, storage, retainedValue, retainedCoder, compactStrings);
        checkUnits(value, units);

        String joined = value.substring(0, 4).concat(value.substring(4));
        byte[] joinedShadow = requireM3(
                joined, units, storage, retainedValue, retainedCoder, compactStrings);
        checkUnits(joined, units);
        if (value.intern() != joined.intern()) {
            throw new AssertionError("exact interning differs across M3 composition shapes");
        }
        if (originalShadow != requireM3(
                    value, units, storage, retainedValue, retainedCoder, compactStrings)
                || joinedShadow != requireM3(
                    joined, units, storage, retainedValue, retainedCoder, compactStrings)) {
            throw new AssertionError("String operations replaced retained byte shadows");
        }
        char[] latinUnits = {'L', 0, (char) 0xff};
        String latin = new String(latinUnits);
        requireM3(latin, latinUnits, storage, retainedValue, retainedCoder, compactStrings);
        checkUnits(latin, latinUnits);
        System.out.println("M3_STRING_COMPILER_BOUNDARY_PASS|requested=" + args[0]
                + "|effective=INTERPRETER_ONLY|UseCompiler=false|m3StorageObserved=true");
    }

    private static void requireFlag(
            HotSpotDiagnosticMXBean vm, String name, boolean expected) {
        String actual = vm.getVMOption(name).getValue();
        if (!Boolean.toString(expected).equals(actual)) {
            throw new AssertionError(name + " expected=" + expected + " actual=" + actual);
        }
    }

    /** Decision 50: canonical M3 ownership coexists with real, correctly coded String bytes. */
    private static byte[] requireM3(String value, char[] expected, Field storage,
            Field retainedValue, Field retainedCoder, boolean compactStrings)
            throws IllegalAccessException {
        if (storage.get(value) == null) {
            throw new AssertionError("nonempty ordinary String must use canonical M3 storage");
        }
        byte expectedCoder = (byte) (compactStrings ? 0 : 1);
        for (char unit : expected) if (unit > 0xff) expectedCoder = 1;
        byte coder = retainedCoder.getByte(value);
        byte[] bytes = (byte[]) retainedValue.get(value);
        if (coder != expectedCoder || bytes == null || bytes.length != (expected.length << coder)) {
            throw new AssertionError("retained String byte layout disagrees with primitive UTF-16 oracle");
        }
        boolean littleEndian = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;
        for (int i = 0; i < expected.length; i++) {
            int unit = bytes[i << coder] & 0xff;
            if (coder == 1) {
                int other = bytes[2 * i + 1] & 0xff;
                unit = littleEndian ? unit | (other << 8) : (unit << 8) | other;
            }
            if (unit != expected[i]) {
                throw new AssertionError("retained String bytes differ at UTF-16 unit " + i);
            }
        }
        return bytes;
    }

    private static void checkUnits(String value, char[] expected) {
        if (value.length() != expected.length) {
            throw new AssertionError("M3 UTF-16 length mismatch");
        }
        int expectedHash = 0;
        for (int index = 0; index < expected.length; index++) {
            if (value.charAt(index) != expected[index]) {
                throw new AssertionError("M3 UTF-16 content mismatch at " + index);
            }
            expectedHash = 31 * expectedHash + expected[index];
        }
        if (value.hashCode() != expectedHash) {
            throw new AssertionError("M3 Java hash mismatch");
        }
    }
}
