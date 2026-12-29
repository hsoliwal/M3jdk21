// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import jdk.m3.lexicon.M3Lex001Image;
import jdk.m3.lexicon.M3LexiconFormatException;
import jdk.m3.lexicon.M3LexiconWordIds;

/** Source-built M3LEX receiver differential proof; no external corpora or IDs. */
public final class M3Lex001ContiguousV2Test {
    private static int assertions;

    private M3Lex001ContiguousV2Test() { }

    public static void main(String[] args) throws Exception {
        List<String> words = new ArrayList<>(List.of(
                "", "a", "Aa", "BB", "e\u0301", "\u00e9", "\u0928\u092e\u0938\u094d\u0924\u0947", "\u732b", "\ud83d\ude00"));
        words.add(new String(new char[] {(char) 0xd800}));
        words.add(new String(new char[] {(char) 0xdc00}));
        words.sort(String::compareTo);
        byte[] canonical = M3Lex001Image.write(words);
        var facts = M3Lex001Image.verify(ByteBuffer.wrap(canonical));
        check(facts.version() == 2 && facts.count() == words.size(), "exact v2 count");
        for (int row = 1; row <= words.size(); row++) {
            long id = M3LexiconWordIds.canonicalId(facts.generation64(), row);
            check(M3LexiconWordIds.wordId(id, facts.generation64()) == row,
                    "canonical dense ID roundtrip row " + row);
        }
        var prefixed = prefixHole(canonical);
        refused(prefixed, "noncontiguous", "v2 unused UTF-16 prefix");
        refused(trailingUnused(canonical), "unreferenced trailing", "v2 unused UTF-16 suffix");
        refused(prefixHole(M3Lex001Image.write(List.of("a", "b"))),
                "noncontiguous", "short v2 prefix gap");
        refused(trailingUnused(M3Lex001Image.write(List.of())),
                "unreferenced trailing", "zero-word v2 must own zero payload");
        byte[] corrupt = canonical.clone();
        corrupt[corrupt.length - 1] ^= 1;
        refused(corrupt, "checksum", "integrity and geometry remain independent gates");

        // Only v2 is tightened. v1 preexisting sparse source acceptance is not
        // silently removed by this compatibility-safe v2-only change.
        var legacyContiguous = v1Image(canonical);
        var legacySparse = v1Image(prefixed);
        check(M3Lex001Image.verify(ByteBuffer.wrap(legacyContiguous)).version() == 1,
                "legacy v1 contiguous image remains compatible");
        check(M3Lex001Image.verify(ByteBuffer.wrap(legacySparse)).version() == 1,
                "legacy v1 sparse image remains compatible");
        check(M3Lex001Image.verify(ByteBuffer.wrap(M3Lex001Image.write(List.of()))).count() == 0,
                "empty canonical v2 image still valid");
        M3Lex001DimensionBoundsTest.main(new String[0]);
        System.out.println("M3LEX_V2_CONTIGUOUS_JAVA21_PASS assertions=" + assertions
                + " words=" + words.size() + " test=version2_only");
    }

    private static byte[] prefixHole(byte[] image) throws Exception {
        ByteBuffer header = ByteBuffer.wrap(image).order(ByteOrder.BIG_ENDIAN);
        int count = header.getInt(12);
        int payload = Math.toIntExact(header.getLong(16));
        byte[] mutated = new byte[image.length + 2];
        System.arraycopy(image, 0, mutated, 0, payload);
        mutated[payload] = 0x23; // deliberately unreferenced '#' code unit
        System.arraycopy(image, payload, mutated, payload + 2, image.length - payload);
        ByteBuffer out = ByteBuffer.wrap(mutated).order(ByteOrder.BIG_ENDIAN);
        out.putLong(24, header.getLong(24) + 1);
        for (int row = 0; row < count; row++) {
            int at = 64 + 12 * row;
            out.putInt(at, out.getInt(at) + 1);
        }
        reseal(mutated);
        return mutated;
    }

    private static byte[] trailingUnused(byte[] image) throws Exception {
        byte[] mutated = java.util.Arrays.copyOf(image, image.length + 2);
        mutated[mutated.length - 2] = 0x24; // '$' outside every word
        var out = ByteBuffer.wrap(mutated).order(ByteOrder.BIG_ENDIAN);
        out.putLong(24, out.getLong(24) + 1);
        reseal(mutated);
        return mutated;
    }

    private static byte[] v1Image(byte[] version2) throws Exception {
        var src = ByteBuffer.wrap(version2).order(ByteOrder.BIG_ENDIAN);
        int count = src.getInt(12);
        int payload = Math.toIntExact(src.getLong(16));
        int v1Payload = 64 + 8 * count;
        byte[] legacy = new byte[v1Payload + version2.length - payload];
        System.arraycopy(version2, 0, legacy, 0, 64);
        var out = ByteBuffer.wrap(legacy).order(ByteOrder.BIG_ENDIAN);
        out.putInt(8, 1);
        out.putLong(16, v1Payload);
        for (int row = 0; row < count; row++) {
            out.putInt(64 + 8 * row, src.getInt(64 + 12 * row));
            out.putInt(64 + 8 * row + 4, src.getInt(64 + 12 * row + 4));
        }
        System.arraycopy(version2, payload, legacy, v1Payload, version2.length - payload);
        reseal(legacy);
        return legacy;
    }

    private static void reseal(byte[] image) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        digest.update(image, 0, 32);
        digest.update(image, 64, image.length - 64);
        System.arraycopy(digest.digest(), 0, image, 32, 32);
    }

    private static void refused(byte[] bytes, String fragment, String caseName) throws Exception {
        try {
            M3Lex001Image.verify(ByteBuffer.wrap(bytes));
            throw new AssertionError("accepted malformed image: " + caseName);
        } catch (M3LexiconFormatException expected) {
            check(expected.getMessage().contains(fragment),
                    "expected " + fragment + " for " + caseName + ", got " + expected.getMessage());
        }
    }

    private static void check(boolean pass, String caseName) {
        if (!pass) throw new AssertionError(caseName);
        assertions++;
    }
}

// M3 / Synexia contributors, 2026. Original dimension regression,
// retained in this existing test source.
/** Checks malformed header arithmetic before checksum, directory and trailer access. */
final class M3Lex001DimensionBoundsTest {
    private static int checks;
    private static final long MAGIC = 0x4d334c4558303031L;
    private M3Lex001DimensionBoundsTest() { }

    public static void main(String[] args) throws Exception {
        if (args.length == 1) {
            int version = Integer.parseInt(args[0]);
            refuse(wrapped(version), "invalid dimensions");
            System.out.println("WRAP_REFUSED v" + version);
            return;
        }
        for (int version = 1; version <= 3; version++) {
            refuse(wrapped(version), "invalid dimensions");
            for (long units : new long[] {-1, Long.MIN_VALUE, Long.MAX_VALUE, 1L << 62,
                    (Long.MAX_VALUE - 64) / 2, (Long.MAX_VALUE - 76) / 2}) {
                refuse(header(version, 0, 64, units, 64), "invalid dimensions");
            }
        }
        Random random = new Random(20261205L);
        for (int i = 0; i < 2000; i++) {
            int count = 1 + random.nextInt(31);
            int version = 1 + random.nextInt(2);
            long payload = 64 + (version == 1 ? 8L : 12L) * count;
            int size = 64 + 2 * random.nextInt((int) (payload - 64) / 2);
            long units = Long.MAX_VALUE - ((payload - size) / 2 - 1);
            refuse(header(version, count, payload, units, size), "invalid dimensions");
            long textEnd = Long.MAX_VALUE - 1 - 2L * random.nextInt(32);
            long v3Payload = 64 + 12L * count;
            refuse(header(3, count, v3Payload, (textEnd - v3Payload) / 2, 128),
                    "invalid dimensions");
        }
        List<String> words = List.of("", "Aa", "BB", "a",
                "e\u0301", "\u00e9", "\u732b", "\ud83d\ude00");
        for (int n = 0; n <= words.size(); n++) {
            List<String> subset = words.subList(0, n);
            byte[] v2 = M3Lex001Image.write(subset);
            byte[] v3 = M3Lex001Image.writeIndexed(subset);
            byte[] v1 = legacy(v2);
            for (int version = 1; version <= 3; version++) {
                byte[] bytes = switch (version) { case 1 -> v1; case 2 -> v2; default -> v3; };
                valid(ByteBuffer.wrap(bytes), version, n);
                valid(ByteBuffer.wrap(bytes).asReadOnlyBuffer(), version, n);
                ByteBuffer direct = ByteBuffer.allocateDirect(bytes.length + 7);
                direct.position(7); direct.put(bytes).flip().position(7);
                valid(direct.slice().asReadOnlyBuffer(), version, n);
                if (version < 3) {
                    refuse(Arrays.copyOf(bytes, bytes.length + 1), "invalid dimensions");
                } else {
                    refuse(Arrays.copyOf(bytes, v2.length + 63), "invalid dimensions");
                }
            }
            check(Arrays.equals(v2, M3Lex001Image.write(subset)), "deterministic v2 bytes");
            check(Arrays.equals(v3, M3Lex001Image.writeIndexed(subset)), "deterministic v3 bytes");
        }
        // v1 has historically permitted gaps; retain this exact behavior.
        byte[] sparse = header(1, 1, 72, 2, 76);
        ByteBuffer.wrap(sparse).putInt(64, 1).putInt(68, 1).put(74, (byte) 'a');
        seal(sparse);
        valid(ByteBuffer.wrap(sparse), 1, 1);
        System.out.println("M3LEX_DIMENSION_BOUNDS_PASS checks=" + checks);
    }

    private static byte[] wrapped(int version) throws Exception {
        if (version == 3) return header(3, 0, 64, (Long.MAX_VALUE - 64) / 2, 128);
        long payload = version == 1 ? 72 : 76;
        return header(version, 1, payload, Long.MAX_VALUE - ((payload - 64) / 2 - 1), 64);
    }

    private static byte[] header(int version, int count, long payload, long units, int size)
            throws Exception {
        ByteBuffer image = ByteBuffer.allocate(size);
        image.putLong(0, MAGIC).putInt(8, version).putInt(12, count)
                .putLong(16, payload).putLong(24, units);
        seal(image.array());
        return image.array();
    }

    private static void seal(byte[] bytes) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(bytes, 0, 32); sha.update(bytes, 64, bytes.length - 64);
        System.arraycopy(sha.digest(), 0, bytes, 32, 32);
    }

    private static byte[] legacy(byte[] v2) throws Exception {
        ByteBuffer in = ByteBuffer.wrap(v2);
        int count = in.getInt(12), from = Math.toIntExact(in.getLong(16)), to = 64 + 8 * count;
        byte[] bytes = Arrays.copyOf(v2, to + v2.length - from);
        ByteBuffer out = ByteBuffer.wrap(bytes);
        out.putInt(8, 1).putLong(16, to);
        for (int row = 0; row < count; row++) {
            out.putInt(64 + 8 * row, in.getInt(64 + 12 * row));
            out.putInt(68 + 8 * row, in.getInt(68 + 12 * row));
        }
        System.arraycopy(v2, from, bytes, to, v2.length - from);
        seal(bytes);
        return bytes;
    }

    private static void refuse(byte[] bytes, String reason) throws Exception {
        try {
            M3Lex001Image.verify(ByteBuffer.wrap(bytes));
            throw new AssertionError("accepted malformed image");
        } catch (M3LexiconFormatException expected) {
            check(expected.getMessage().contains(reason), "wrong refusal: " + expected);
        } catch (RuntimeException wrong) {
            throw new AssertionError("unchecked refusal instead of format exception", wrong);
        }
    }

    private static void valid(ByteBuffer image, int version, int count) throws Exception {
        int position = image.position();
        var facts = M3Lex001Image.verify(image);
        check(facts.version() == version && facts.count() == count && image.position() == position,
                "valid image / caller position");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }
}
