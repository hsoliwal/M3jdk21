/*
 * @test
 * @summary M3LEX001 legacy mapped reader rejects checksum-valid overflowing dimensions
 * @modules java.base/java.lang:+open
 * @run main/othervm M3LexiconLegacyDimensionTest
 * @run main/othervm -Xint M3LexiconLegacyDimensionTest
 * @run main/othervm -XX:-CompactStrings M3LexiconLegacyDimensionTest
 */
// SPDX-License-Identifier: Apache-2.0

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class M3LexiconLegacyDimensionTest {
    private static final long MAGIC = 0x4d334c4558303031L;
    private static final int HEADER = 64;
    private record Fixture(String name, byte[] bytes, boolean valid, List<String> words) {
        Fixture(String name, byte[] bytes, boolean valid) {
            this(name, bytes, valid, List.of());
        }
    }

    public static void main(String[] args) throws Exception {
        List<Fixture> fixtures = new ArrayList<>();
        for (int version : new int[] {1, 2}) {
            int directory = version == 1 ? 8 : 12;
            fixtures.add(new Fixture("empty-v" + version,
                    image(version, 0, HEADER, 0, HEADER), true));
            byte[] one = image(version, 1, HEADER + directory, 1, HEADER + directory + 2);
            ByteBuffer b = ByteBuffer.wrap(one).order(ByteOrder.BIG_ENDIAN);
            b.putInt(HEADER, 0).putInt(HEADER + 4, 1);
            if (version == 2) b.putInt(HEADER + 8, 'a');
            b.put(HEADER + directory, (byte) 'a');
            seal(one);
            fixtures.add(new Fixture("one-v" + version, one, true, List.of("a")));
            for (int count : new int[] {1, 2, 7, 32}) {
                long payload = HEADER + (long) directory * count;
                for (int size : new int[] {HEADER, Math.toIntExact(payload - 2)}) {
                    long units = Long.MAX_VALUE - (payload - size) / 2 + 1;
                    fixtures.add(new Fixture("wrap-v" + version + "-" + count + "-" + size,
                            image(version, count, payload, units, size), false));
                }
            }
        }
        // The v1 format explicitly permits unreferenced UTF-16 units. V2 requires
        // contiguous rows. Both encode the directory big-endian and text little-endian.
        fixtures.add(mixedWords(1));
        fixtures.add(mixedWords(2));
        for (Fixture f : fixtures) verifyFixture(f);
        if (args.length == 1 && args[0].equals("--fixture-only")) {
            System.out.println("FIXTURES_PASS " + fixtures.size() + " (VM reader NOT_RUN)");
            return;
        }
        if (args.length != 0) throw new IllegalArgumentException("usage: [--fixture-only]");
        Class<?> type = Class.forName("java.lang.M3StringPool$Lexicon");
        Method open = type.getDeclaredMethod("open", Path.class);
        open.setAccessible(true);
        Method find = type.getDeclaredMethod("find", char[].class, int.class, int.class);
        find.setAccessible(true);
        for (Fixture f : fixtures) {
            Path path = Files.createTempFile("m3lex-legacy-", ".m3lex");
            path.toFile().deleteOnExit();
            try {
                Files.write(path, f.bytes());
                try {
                    Object result = open.invoke(null, path);
                    if (!f.valid() || result == null) throw new AssertionError(f.name());
                    verifyLookups(find, result, f);
                } catch (InvocationTargetException failed) {
                    Throwable cause = failed.getCause();
                    if (f.valid() || !(cause instanceof IOException)
                            || !cause.getMessage().contains("dimensions")) {
                        throw new AssertionError(f.name(), cause);
                    }
                }
            } finally {
                try { Files.deleteIfExists(path); }
                catch (IOException mappingStillAlive) { /* Windows mapped file: delete on exit. */ }
            }
        }
        System.out.println("VM_READER_PASS " + fixtures.size());
    }

    private static Fixture mixedWords(int version) throws Exception {
        List<String> words = List.of("a", "\u0100\ud83d\ude00");
        int directory = version == 1 ? 8 : 12;
        int payload = HEADER + directory * words.size();
        int offset = version == 1 ? 1 : 0;
        int units = offset + words.stream().mapToInt(String::length).sum();
        byte[] bytes = image(version, words.size(), payload, units, payload + 2 * units);
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        ByteBuffer text = b.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        if (version == 1) text.putChar(payload, 'z'); // Unreferenced v1 unit.
        for (int row = 0; row < words.size(); row++) {
            String word = words.get(row);
            int entry = HEADER + directory * row;
            b.putInt(entry, offset).putInt(entry + 4, word.length());
            if (version == 2) b.putInt(entry + 8, word.hashCode());
            for (int i = 0; i < word.length(); i++) {
                text.putChar(payload + 2 * (offset + i), word.charAt(i));
            }
            offset += word.length();
        }
        seal(bytes);
        return new Fixture("mixed-v" + version, bytes, true, words);
    }

    private static void verifyLookups(Method find, Object lexicon, Fixture f) throws Exception {
        for (int row = 0; row < f.words().size(); row++) {
            String word = f.words().get(row);
            // Include a non-zero logical offset, and poison both adjacent units.
            char[] probe = ("!" + word + "?").toCharArray();
            int actual = (int) find.invoke(lexicon, probe, 1, word.length());
            if (actual != row) throw new AssertionError(f.name() + " row " + row + ": " + actual);
        }
        for (String absent : List.of("", "z", "aa", "\u0100")) {
            int actual = (int) find.invoke(lexicon, absent.toCharArray(), 0, absent.length());
            if (actual != -1) throw new AssertionError(f.name() + " unexpected row " + actual);
        }
    }

    private static byte[] image(int version, int count, long payload, long units, int size)
            throws Exception {
        byte[] bytes = new byte[size];
        ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                .putLong(MAGIC).putInt(version).putInt(count).putLong(payload).putLong(units);
        seal(bytes);
        return bytes;
    }

    private static byte[] digest(byte[] bytes) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(bytes, 0, 32);
        md.update(bytes, HEADER, bytes.length - HEADER);
        return md.digest();
    }

    private static void seal(byte[] bytes) throws Exception {
        System.arraycopy(digest(bytes), 0, bytes, 32, 32);
    }

    private static void verifyFixture(Fixture f) throws Exception {
        byte[] bytes = f.bytes();
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        long payload = b.getLong(16), units = b.getLong(24);
        BigInteger exactEnd = BigInteger.valueOf(payload)
                .add(BigInteger.valueOf(units).shiftLeft(1));
        if (!Arrays.equals(digest(bytes), Arrays.copyOfRange(bytes, 32, HEADER))
                || (exactEnd.equals(BigInteger.valueOf(bytes.length)) != f.valid())
                || payload + 2L * units != bytes.length) {
            throw new AssertionError("bad fixture: " + f.name());
        }
        if (f.valid()) verifyRows(f, b, Math.toIntExact(payload), Math.toIntExact(units));
    }

    // Independent fixture oracle: verify directory records, contiguity, encoding,
    // Java hashes and explicit expected spellings before invoking the real VM.
    private static void verifyRows(Fixture f, ByteBuffer b, int payload, int units) {
        int version = b.getInt(8);
        int directory = version == 1 ? 8 : 12;
        int count = b.getInt(12);
        if (count != f.words().size() || payload != HEADER + directory * count) {
            throw new AssertionError(f.name() + " directory");
        }
        ByteBuffer text = b.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int consumed = 0;
        for (int row = 0; row < count; row++) {
            int entry = HEADER + directory * row;
            int offset = b.getInt(entry), length = b.getInt(entry + 4);
            String expected = f.words().get(row);
            if (offset < 0 || length != expected.length() || offset > units - length
                    || (version == 2 && offset != consumed)
                    || (row > 0 && f.words().get(row - 1).compareTo(expected) >= 0)) {
                throw new AssertionError(f.name() + " record " + row);
            }
            StringBuilder decoded = new StringBuilder(length);
            for (int i = 0; i < length; i++) {
                decoded.append(text.getChar(payload + 2 * (offset + i)));
            }
            if (!decoded.toString().equals(expected)
                    || (version == 2 && b.getInt(entry + 8) != expected.hashCode())) {
                throw new AssertionError(f.name() + " spelling/hash " + row);
            }
            consumed = offset + length;
        }
        if (version == 2 && consumed != units) throw new AssertionError(f.name() + " tail");
    }
}
