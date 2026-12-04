/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * GPLv2 with the Classpath exception.
 */

/*
 * @test
 * @summary JNI concatenation of OS-mapped interned M3String views preserves backing ownership and UTF-16
 * @modules java.base/java.lang:+open java.base/sun.nio.ch
 * @run main/othervm M3StringOsMappedNativeConcatTest
 */

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.lang.ref.Reference;
import java.util.Arrays;
import java.util.Random;
import sun.nio.ch.DirectBuffer;

public final class M3StringOsMappedNativeConcatTest {
    private static final String[] PIECES = {
        "ABC", "\u0000", "\u0141", "-", "123", "\ud83d", "\ude00", "xyz", "", "A", "\ud83d", "x", "\ude00"
    };
    // Independent input and output oracle: never derived through product String operations.
    private static final char[] EXPECTED_UNITS = {
        'A', 'B', 'C', 0, '\u0141', '-', '1', '2', '3', '\ud83d', '\ude00',
        'x', 'y', 'z', 'A', '\ud83d', 'x', '\ude00'
    };
    private static long checks;
    private static Class<?> valueClass, ownerClass, atomClass, tupleClass;
    private static MethodHandle mappedAtom, whole, range, concatNative, charShadow, hash, sameCoordinate;
    private static MethodHandle ordinaryStringConstructor, retainedValueProjection, materialize;
    private static Field valueOwner, atomPayloadOwner, tupleLeft, tupleRight;
    private static Field stringValueField, stringCoderField, stringM3Field;

    public static void main(String[] args) throws Throwable {
        bind();
        String expected = String.join("", PIECES);
        check(Arrays.equals(expected.toCharArray(), EXPECTED_UNITS),
                "joined String agrees with primitive mapped-input oracle");
        int expectedHash = 0;
        for (char unit : EXPECTED_UNITS) expectedHash = 31 * expectedHash + unit;
        check(expected.hashCode() == expectedHash, "ordinary String independent Java hash");
        byte[] data = utf16be(EXPECTED_UNITS);
        Path file = Files.createTempFile("m3-os-mapped-concat-", ".bin");
        file.toFile().deleteOnExit();
        Files.write(file, data);
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            MappedByteBuffer mapped = channel.map(FileChannel.MapMode.READ_ONLY, 0, data.length);
            long base = ((DirectBuffer) mapped).address();
            check(base != 0L, "read-only OS mapping address");

            Object[] values = new Object[PIECES.length];
            Object parent = mappedValue(mapped, base, expected);
            Object empty = range.invoke(parent, 0, 0);
            int start = 0;
            for (int i = 0; i < PIECES.length; i++) {
                String piece = PIECES[i];
                values[i] = piece.isEmpty() ? empty
                    : mappedValue(mapped, base + 2L * start, piece);
                start += piece.length();
            }
            check(start == expected.length(), "mapped record offsets");
            Object joined = join(values);
            check(expected.equals(text(joined)), "native multi-owner spelling");
            check(Arrays.equals((char[]) charShadow.invoke(joined), EXPECTED_UNITS),
                    "native mapped composition agrees with primitive UTF-16 oracle");
            check(expectedHash == (int) hash.invoke(joined), "independent Java hash parity");
            checkAllLeavesMapped(joined, mapped);
            checkOrdinaryStringDualView(joined, expected, EXPECTED_UNITS);
            checkAllLeavesMapped(joined, mapped);

            for (int trial = 0; trial < 300; trial++) {
                Random random = new Random(0x4d3L + trial);
                Object[] slices = new Object[1 + random.nextInt(64)];
                int at = 0;
                for (int i = 0; i < slices.length; i++) {
                    int remaining = expected.length() - at;
                    int count = i == slices.length - 1 ? remaining : random.nextInt(remaining + 1);
                    slices[i] = range.invoke(parent, at, at + count);
                    at += count;
                }
                check(at == expected.length(), "complete fixed-map slice coverage");
                Object rejoined = join(slices);
                check(expected.equals(text(rejoined)), "native substring seam parity");
                check(Arrays.equals((char[]) charShadow.invoke(rejoined), EXPECTED_UNITS),
                        "recombined mapped range agrees with primitive UTF-16 oracle");
                check((boolean) sameCoordinate.invoke(parent, rejoined),
                    "adjacent ranges should recombine their original owner");
            }

            check(text(join(new Object[0])).isEmpty(), "empty array");
            check(text(join(new Object[]{empty, empty})).isEmpty(), "empty values");
            check(text(join(new Object[]{parent})).equals(expected), "one value");
            expectNullArray();
            Object[] invalid = Arrays.copyOf(values, values.length);
            invalid[2] = null;
            expectNullPart(invalid);
            Reference.reachabilityFence(mapped);
        }
        System.out.println("M3StringOsMappedNativeConcatTest PASS checks=" + checks);
    }

    /**
     * The standard java.lang.String object remains the public receiver and keeps its byte[]
     * field, coder and hash fields. Its canonical M3 view owns the actual shared spelling.
     * String.value retains real bytes for the VM; its private value() accessor exposes that
     * same trusted array. M3String.materialize(), toCharArray() and public getBytes() return
     * fresh mutable exports without replacing that array or aliasing the read-only mapping.
     */
    private static void checkOrdinaryStringDualView(Object mappedView, String expected, char[] expectedUnits)
            throws Throwable {
        String first = (String) ordinaryStringConstructor.invoke(mappedView);
        String second = (String) ordinaryStringConstructor.invoke(mappedView);
        byte[] retained = (byte[]) stringValueField.get(first);
        byte[] secondRetained = (byte[]) stringValueField.get(second);
        byte coder = stringCoderField.getByte(first);
        verifyBytes(retained, coder, expectedUnits, "first retained byte shadow");
        verifyBytes(secondRetained, stringCoderField.getByte(second), expectedUnits,
                "second retained byte shadow");
        check(retained != secondRetained, "String(M3String) wrappers receive independent real bytes");
        check(retainedValueProjection.invoke(first) == retained,
                "private String.value() exposes its retained bytes without a fresh-export promise");
        check(stringM3Field.get(first) == mappedView, "first String retains canonical M3 view");
        check(stringM3Field.get(second) == mappedView, "second String retains same M3 view");

        check(first.length() == expected.length(), "ordinary String.length over M3");
        check(first.equals(expected) && expected.equals(first), "ordinary String.equals");
        check(first.hashCode() == expected.hashCode(), "ordinary String.hashCode");
        check(first.charAt(0) == expected.charAt(0), "ordinary String.charAt");

        char[] charsA = first.toCharArray();
        char[] charsB = first.toCharArray();
        check(charsA != charsB, "toCharArray must return a fresh Java array");
        check(Arrays.equals(charsA, expectedUnits), "ordinary char[] primitive contents");
        check(Arrays.equals(charsB, expectedUnits), "repeat char[] primitive contents");
        charsA[0] ^= 1;
        check(first.charAt(0) == expected.charAt(0), "mutable char[] cannot mutate interned text");

        byte[] bytesA = (byte[]) materialize.invoke(mappedView);
        byte[] bytesB = (byte[]) materialize.invoke(mappedView);
        check(bytesA != bytesB && bytesA != retained && bytesB != retained
                        && bytesA != secondRetained && bytesB != secondRetained,
                "M3 materialize returns independent Compact-String byte[] snapshots");
        verifyBytes(bytesA, coder, expectedUnits, "first materialized export");
        verifyBytes(bytesB, coder, expectedUnits, "second materialized export");
        bytesA[0] ^= 1;
        verifyBytes(bytesB, coder, expectedUnits, "sibling export survives mutation");
        verifyBytes(retained, coder, expectedUnits, "retained bytes survive export mutation");
        check(first.equals(expected) && second.equals(expected),
                "mutating byte[] export leaves both String wrappers unchanged");

        byte[] utf8A = first.getBytes(StandardCharsets.UTF_8);
        byte[] utf8B = first.getBytes(StandardCharsets.UTF_8);
        check(utf8A != utf8B && utf8A != retained && utf8B != retained,
                "public UTF-8 exports are fresh caller-owned arrays");
        utf8A[0] ^= 1;
        check(Arrays.equals(utf8B, expected.getBytes(StandardCharsets.UTF_8)),
                "sibling public UTF-8 export survives mutation");
        check(first.equals(expected), "public UTF-8 export mutation leaves String unchanged");

        check(Arrays.equals(first.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8)), "ordinary String UTF-8 export");
        check(Arrays.equals(first.codePoints().toArray(), expected.codePoints().toArray()),
                "ordinary String code points across mapped leaves");
        check(first.substring(1, first.length() - 1)
                .equals(expected.substring(1, expected.length() - 1)), "ordinary substring view");
        check(stringValueField.get(first) == retained, "exports never replace retained String bytes");
        check(stringValueField.get(second) == secondRetained, "second retained bytes stay installed");
        verifyBytes(retained, coder, expectedUnits, "retained bytes after all exports");
        check(stringM3Field.get(first) == mappedView, "canonical M3 owner remains authoritative");
    }

    private static void verifyBytes(byte[] bytes, byte coder, char[] expected, String label) {
        check(coder == 0 || coder == 1, label + " valid coder");
        check(bytes != null && bytes.length == (expected.length << coder), label + " byte count");
        boolean littleEndian = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;
        for (int i = 0; i < expected.length; i++) {
            int unit = bytes[i << coder] & 0xff;
            if (coder == 1) {
                int other = bytes[2 * i + 1] & 0xff;
                unit = littleEndian ? unit | (other << 8) : (unit << 8) | other;
            }
            checks++;
            if (unit != expected[i]) throw new AssertionError(label + " UTF-16 unit " + i);
        }
    }

    private static Object mappedValue(MappedByteBuffer mapping, long address, String text) throws Throwable {
        int units = text.length();
        Object atom = mappedAtom.invoke(mapping, address, (byte) 2, true, units,
            (byte) 1, text.hashCode(), address + units, 0x4d330000L + units);
        return whole.invoke(atom);
    }

    private static byte[] utf16be(char[] units) {
        ByteBuffer data = ByteBuffer.allocate(units.length * 2).order(ByteOrder.BIG_ENDIAN);
        for (char unit : units) data.putChar(unit);
        return data.array();
    }

    private static Object join(Object[] parts) throws Throwable {
        Object typed = Array.newInstance(valueClass, parts.length);
        for (int i = 0; i < parts.length; i++) Array.set(typed, i, parts[i]);
        return concatNative.invoke(typed);
    }

    private static String text(Object view) throws Throwable {
        return new String((char[]) charShadow.invoke(view));
    }

    private static void checkAllLeavesMapped(Object view, MappedByteBuffer mapping) throws Exception {
        Object owner = valueOwner.get(view);
        if (atomClass.isInstance(owner)) {
            check(atomPayloadOwner.get(owner) == mapping, "shares original OS mapping");
        } else if (tupleClass.isInstance(owner)) {
            checkAllLeavesMapped(tupleLeft.get(owner), mapping);
            checkAllLeavesMapped(tupleRight.get(owner), mapping);
        } else {
            throw new AssertionError("unexpected non-mapped owner " + owner.getClass());
        }
    }

    private static void expectNullArray() throws Throwable {
        try {
            concatNative.invoke((Object) null);
            throw new AssertionError("expected null-array exception");
        } catch (NullPointerException expected) {
            checks++;
        }
    }

    private static void expectNullPart(Object[] parts) throws Throwable {
        try {
            join(parts);
            throw new AssertionError("expected null-part exception");
        } catch (NullPointerException expected) {
            checks++;
        }
    }

    private static void bind() throws Exception {
        valueClass = Class.forName("java.lang.M3String");
        ownerClass = Class.forName("java.lang.M3StringOwner");
        atomClass = Class.forName("java.lang.M3StringAtom");
        tupleClass = Class.forName("java.lang.M3StringTuple");
        Class<?> poolClass = Class.forName("java.lang.M3StringPool");
        MethodHandles.Lookup base = MethodHandles.lookup();
        MethodHandles.Lookup atomLookup = MethodHandles.privateLookupIn(atomClass, base);
        MethodHandles.Lookup valueLookup = MethodHandles.privateLookupIn(valueClass, base);
        MethodHandles.Lookup poolLookup = MethodHandles.privateLookupIn(poolClass, base);
        MethodHandles.Lookup stringLookup = MethodHandles.privateLookupIn(String.class, base);
        ordinaryStringConstructor = stringLookup.findConstructor(String.class,
                MethodType.methodType(void.class, valueClass));
        retainedValueProjection = stringLookup.findVirtual(String.class, "value",
                MethodType.methodType(byte[].class));
        materialize = valueLookup.findVirtual(valueClass, "materialize",
                MethodType.methodType(byte[].class));
        mappedAtom = atomLookup.findStatic(atomClass, "mapped", MethodType.methodType(atomClass,
            Object.class, long.class, byte.class, boolean.class, int.class,
            byte.class, int.class, long.class, long.class));
        whole = valueLookup.findStatic(valueClass, "whole",
            MethodType.methodType(valueClass, ownerClass));
        range = valueLookup.findVirtual(valueClass, "slice",
            MethodType.methodType(valueClass, int.class, int.class));
        charShadow = valueLookup.findVirtual(valueClass, "charShadow",
            MethodType.methodType(char[].class));
        hash = valueLookup.findVirtual(valueClass, "hashCodeValue",
            MethodType.methodType(int.class));
        sameCoordinate = valueLookup.findVirtual(valueClass, "sameCoordinate",
            MethodType.methodType(boolean.class, valueClass));
        concatNative = poolLookup.findStatic(poolClass, "concatViewsNative0",
            MethodType.methodType(valueClass, Array.newInstance(valueClass, 0).getClass()));
        valueOwner = valueClass.getDeclaredField("owner");
        atomPayloadOwner = atomClass.getDeclaredField("payloadOwner");
        tupleLeft = tupleClass.getDeclaredField("left");
        tupleRight = tupleClass.getDeclaredField("right");
        stringValueField = String.class.getDeclaredField("value");
        stringCoderField = String.class.getDeclaredField("coder");
        stringCoderField.setAccessible(true);
        stringM3Field = String.class.getDeclaredField("m3");
        stringValueField.setAccessible(true);
        stringM3Field.setAccessible(true);
        valueOwner.setAccessible(true);
        atomPayloadOwner.setAccessible(true);
        tupleLeft.setAccessible(true);
        tupleRight.setAccessible(true);
    }

    private static void check(boolean success, String why) {
        checks++;
        if (!success) throw new AssertionError(why);
    }
}
