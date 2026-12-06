/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 *
 * @test
 * @summary M3 String concat/join overflow must throw OutOfMemoryError, not ArithmeticException
 * @run main/othervm --add-opens=java.base/java.lang=ALL-UNNAMED -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage -Xmx512m M3StringConcatLengthOverflowTest
 * @run main/othervm --add-opens=java.base/java.lang=ALL-UNNAMED -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage -XX:-CompactStrings -Xmx512m M3StringConcatLengthOverflowTest
 */
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.StringJoiner;

public class M3StringConcatLengthOverflowTest {
    private static final Field M3;
    private static int checks;

    static {
        try {
            M3 = String.class.getDeclaredField("m3");
            M3.setAccessible(true);
        } catch (ReflectiveOperationException problem) {
            throw new ExceptionInInitializerError(problem);
        }
    }

    public static void main(String[] args) throws Exception {
        String seed = new String(new char[] {'Q'});
        check(M3.get(seed) != null, "seed must use canonical M3 storage");
        check(seed.repeat(1) == seed && seed.repeat(0).isEmpty(), "repeat identity and zero");
        String piece = seed.repeat(256);
        check(piece.length() == 256 && M3.get(piece) != null, "bounded M3 repetition");
        check(piece.concat(piece).equals(piece.repeat(2)), "public concat content");
        check(String.join(":", piece, seed).equals(piece + ":Q"), "public join content");
        String trimmed = " ".concat(piece).concat(" ");
        check(trimmed.trim().equals(piece) && trimmed.strip().equals(piece), "public edges");

        // The same small element may occur many times without allocating a huge public String.
        String block = seed.repeat(1 << 19);
        String[] many = new String[1 << 12];
        Arrays.fill(many, block);
        expectLogicalLengthLimit(() -> String.join("", many), "String.join no delimiter");
        expectLogicalLengthLimit(() -> String.join(",", many), "String.join with delimiter");
        StringJoiner joiner = new StringJoiner(":", "[", "]");
        for (int i = 0; i < many.length - 1; i++) joiner.add(block);
        check(joiner.length() == (long) (many.length - 1) * (block.length() + 1) + 1,
                "legal StringJoiner length includes prefix and suffix");
        expectOutOfMemory(() -> joiner.add(block), "StringJoiner.add",
                "Requested array size exceeds VM limit");

        CharSequence half = repeatBody(body(seed), 1 << 29);
        CharSequence billion = concatBody(half, half);
        check(billion.length() == (1 << 30) && billion.charAt(0) == 'Q'
                && billion.charAt(billion.length() - 1) == 'Q', "internal concat geometry");
        expectLogicalLengthLimit(() -> concatBody(billion, billion), "M3StringPool.concat");
        verifyFlatRepeatLimit();
        verifyUtf8FactRepresentability();
        System.out.println("M3_STRING_CONCAT_LENGTH_OVERFLOW_PASS|checks=" + checks);
    }

    private static void expectLogicalLengthLimit(Runnable operation, String label) {
        expectOutOfMemory(operation, label, "Required length exceeds implementation limit");
    }

    private static void expectOutOfMemory(
            Runnable operation, String label, String expectedMessage) {
        checks++;
        try {
            operation.run();
        } catch (OutOfMemoryError expected) {
            if (!expectedMessage.equals(expected.getMessage())) {
                throw new AssertionError("unrelated OOME instead of logical length guard: " + label,
                        expected);
            }
            return;
        }
        throw new AssertionError("missing OutOfMemoryError for " + label);
    }

    private static void check(boolean okay, String explanation) {
        checks++;
        if (!okay) throw new AssertionError(explanation);
    }

    private static Method method(String owner, String name, Class<?>... parameters) {
        try {
            Method method = Class.forName("java.lang." + owner).getDeclaredMethod(name, parameters);
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static Object invoke(Method method, Object receiver, Object... arguments) {
        try {
            return method.invoke(receiver, arguments);
        } catch (InvocationTargetException wrapper) {
            Throwable cause = wrapper.getCause();
            if (cause instanceof Error error) throw error;
            if (cause instanceof RuntimeException runtime) throw runtime;
            throw new AssertionError(cause);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static CharSequence body(String value) throws IllegalAccessException {
        return (CharSequence) M3.get(value);
    }

    private static CharSequence repeatBody(CharSequence seed, int count) {
        return (CharSequence) invoke(method("M3String", "repeat", int.class), seed, count);
    }

    private static CharSequence concatBody(CharSequence left, CharSequence right) {
        return (CharSequence) invoke(
                method("M3StringPool", "concat", left.getClass(), right.getClass()),
                null, left, right);
    }

    private static int fact(CharSequence storage, String name) throws ReflectiveOperationException {
        Object facts = invoke(method("M3String", "facts"), storage);
        Field field = facts.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(facts);
    }

    private static void verifyFlatRepeatLimit() {
        int limit = Integer.MAX_VALUE >>> 1;
        Method length = method("StringUTF16", "newBytesLength", int.class);
        check((int) invoke(length, null, limit - 1) == (limit - 1) * 2,
                "largest valid internal UTF-16 byte length");
        for (int units : new int[]{limit, limit + 1}) {
            expectOutOfMemory(() -> invoke(length, null, units), "StringUTF16.newBytesLength",
                    "UTF16 String size is " + units + ", should be less than " + limit);
        }
        String wide = new String(new char[] {'\u0800'});
        expectLogicalLengthLimit(() -> wide.repeat(limit + 1), "UTF-16 repeat byte overflow");
        expectLogicalLengthLimit(() -> wide.repeat(Integer.MAX_VALUE), "maximum UTF-16 repeat");
        // At exactly 2 * limit bytes, stock String.repeat takes the ordinary VM allocation path.
        String vmMessage;
        try {
            throw new AssertionError(java.nio.ByteBuffer.allocate(limit * 2));
        } catch (OutOfMemoryError expected) {
            vmMessage = expected.getMessage();
        }
        expectOutOfMemory(() -> wide.repeat(limit), "repeat at the VM array limit", vmMessage);
    }

    private static void verifyUtf8FactRepresentability() throws Exception {
        CharSequence seed = body(new String(new char[] {'\u0800'}));
        CharSequence huge = repeatBody(seed, 1 << 30);
        check(huge.length() == (1 << 30) && huge.charAt(0) == '\u0800'
                        && huge.charAt(huge.length() / 2) == '\u0800'
                        && huge.charAt(huge.length() - 1) == '\u0800',
                "internal UTF-16 length and exact units");
        check(fact(huge, "codePointCount") == huge.length(), "code-point geometry");
        check(fact(huge, "trimStart") == 0 && fact(huge, "trimEnd") == huge.length(),
                "trim facts when UTF-8 bytes exceed int");
        check(fact(huge, "stripStart") == 0 && fact(huge, "stripEnd") == huge.length(),
                "strip facts when UTF-8 bytes exceed int");
        checkStorageFacts(huge, -1, -1, 0, "huge BMP repetition");
        String tooManyBytes = "Required UTF-8 length exceeds implementation limit";
        expectOutOfMemory(() -> invoke(method("M3String", "encodeUtf8"), huge),
                "replacement UTF-8 length", tooManyBytes);
        expectOutOfMemory(() -> invoke(method("M3String", "encodeUtf8NoRepl"), huge),
                "strict well-formed UTF-8 length", tooManyBytes);

        CharSequence high = body(new String(new char[] {'\ud800'}));
        CharSequence low = body(new String(new char[] {'\udc00'}));
        CharSequence malformed = concatBody(huge, high);
        check(malformed.length() == huge.length() + 1
                && malformed.charAt(malformed.length() - 1) == '\ud800', "unpaired suffix");
        checkStorageFacts(malformed, -1, -1, 1, "huge unpaired suffix");
        expectOutOfMemory(() -> invoke(method("M3String", "encodeUtf8NoRepl"), malformed),
                "strict malformed UTF-8 length", tooManyBytes);

        CharSequence boundary = repeatBody(seed, 715_827_882);
        check(boundary.length() == 715_827_882, "UTF-8 representable boundary length");
        checkStorageFacts(boundary, 2_147_483_646, 2_147_483_646, 0, "largest fitting repeat");
        checkStorageFacts(concatBody(boundary, seed), -1, -1, 0, "one more three-byte BMP unit");
        CharSequence seam = concatBody(concatBody(repeatBody(seed, 715_827_881), high), low);
        check(seam.length() == 715_827_883 && seam.charAt(seam.length() - 2) == '\ud800'
                && seam.charAt(seam.length() - 1) == '\udc00', "boundary surrogate seam");
        check(fact(seam, "codePointCount") == 715_827_882, "seam folds one supplementary pair");
        checkStorageFacts(seam, Integer.MAX_VALUE, -1, 0, "standard and modified UTF-8 differ");
        checkStorageFacts(concatBody(seam, body(new String(new char[] {'A'}))),
                -1, -1, 0, "one ASCII byte crosses the boundary");

        // Expected bytes are literals, independent of the candidate encoding implementation.
        checkSmallUtf8("ASCII", new char[] {'A', 'z'},
                new byte[] {0x41, 0x7a}, 2, -1);
        checkSmallUtf8("NUL", new char[] {'\0'}, new byte[] {0}, 2, -1);
        checkSmallUtf8("BMP", new char[] {'\u07ff', '\u0800'},
                new byte[] {(byte) 0xdf, (byte) 0xbf, (byte) 0xe0, (byte) 0xa0, (byte) 0x80},
                5, -1);
        checkSmallUtf8("surrogate pair", new char[] {'\ud83d', '\ude00'},
                new byte[] {(byte) 0xf0, (byte) 0x9f, (byte) 0x98, (byte) 0x80}, 6, -1);
        checkSmallUtf8("unpaired high", new char[] {'\ud800'}, new byte[] {0x3f}, 3, 0);
        checkSmallUtf8("unpaired low", new char[] {'\udc00'}, new byte[] {0x3f}, 3, 0);
        checkSmallUtf8("embedded unpaired high", new char[] {'A', '\ud800', 'B'},
                new byte[] {0x41, 0x3f, 0x42}, 5, 1);
    }

    private static void checkUtf8Facts(
            String value, int expectedUtf8, int expectedModifiedUtf8, int expectedUnpaired,
            String label) throws ReflectiveOperationException {
        checkStorageFacts(body(value), expectedUtf8, expectedModifiedUtf8, expectedUnpaired, label);
    }

    private static void checkStorageFacts(
            CharSequence storage, int expectedUtf8, int expectedModifiedUtf8, int expectedUnpaired,
            String label) throws ReflectiveOperationException {
        check(storage != null, label + " must use canonical M3 storage");
        java.lang.reflect.Method prepare = storage.getClass().getDeclaredMethod("facts");
        prepare.setAccessible(true);
        Object facts = prepare.invoke(storage);
        Field utf8 = facts.getClass().getDeclaredField("utf8Length");
        Field modifiedUtf8 = facts.getClass().getDeclaredField("modifiedUtf8Length");
        Field unpaired = facts.getClass().getDeclaredField("unpairedSurrogateCount");
        check(utf8.getType() == int.class && modifiedUtf8.getType() == int.class,
                label + " UTF-8 facts retain the int ABI");
        utf8.setAccessible(true);
        modifiedUtf8.setAccessible(true);
        unpaired.setAccessible(true);
        check(utf8.getInt(facts) == expectedUtf8, label + " standard UTF-8 fact");
        check(modifiedUtf8.getInt(facts) == expectedModifiedUtf8,
                label + " modified UTF-8 fact");
        check(unpaired.getInt(facts) == expectedUnpaired, label + " unpaired surrogate fact");
    }

    private static void checkSmallUtf8(
            String label, char[] units, byte[] expected, int expectedModifiedUtf8,
            int malformedOffset) throws Exception {
        String value = new String(units);
        checkUtf8Facts(value, expected.length, expectedModifiedUtf8,
                malformedOffset < 0 ? 0 : 1, label);
        check(java.util.Arrays.equals(
                        value.getBytes(java.nio.charset.StandardCharsets.UTF_8), expected),
                label + " replacement UTF-8 bytes");
        if (malformedOffset < 0) {
            check(java.util.Arrays.equals(strictUtf8(value), expected),
                    label + " strict UTF-8 bytes");
        } else {
            expectStrictMalformed(value, malformedOffset, label);
        }
    }

    private static byte[] strictUtf8(String value) {
        try {
            java.lang.reflect.Method encode =
                    String.class.getDeclaredMethod("getBytesUTF8NoRepl", String.class);
            encode.setAccessible(true);
            return (byte[]) encode.invoke(null, value);
        } catch (java.lang.reflect.InvocationTargetException wrapper) {
            Throwable cause = wrapper.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new AssertionError("unexpected checked strict UTF-8 failure", cause);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("cannot invoke String.getBytesUTF8NoRepl", failure);
        }
    }

    private static void expectStrictMalformed(String value, int offset, String label) {
        try {
            strictUtf8(value);
        } catch (IllegalArgumentException expected) {
            check(("malformed input off : " + offset + ", length : 1")
                            .equals(expected.getMessage()),
                    label + " strict malformed offset");
            check(expected.getCause() instanceof java.nio.charset.UnmappableCharacterException,
                    label + " strict malformed cause");
            check(((java.nio.charset.UnmappableCharacterException) expected.getCause())
                            .getInputLength() == 1,
                    label + " strict malformed input length");
            return;
        }
        throw new AssertionError("missing strict malformed failure for " + label);
    }
}
