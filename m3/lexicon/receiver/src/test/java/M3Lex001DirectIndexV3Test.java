// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;
import jdk.m3.lexicon.M3Lex001Image;
import jdk.m3.lexicon.M3LexiconFormat;
import jdk.m3.lexicon.M3LexiconFormatException;

/**
 * Source-built M3LEX001 version-3 receiver proof: the writer emits the payload-bound direct-index trailer,
 * the strict verifier refuses every malformed or unbound trailer, and versions 1 and 2 are unchanged.
 * With {@code --emit <dir>} it also writes a v3 image and its word list for the VM reader cross-check.
 */
public final class M3Lex001DirectIndexV3Test {
    private static final int INDEX_HEADER = 64;
    private static int assertions;

    private M3Lex001DirectIndexV3Test() { }

    public static void main(String[] args) throws Exception {
        List<String> words = words(2048, 20261205L);
        byte[] v3 = M3Lex001Image.writeIndexed(words);
        var facts = M3Lex001Image.verify(ByteBuffer.wrap(v3));
        check(facts.version() == 3 && facts.count() == words.size(), "exact v3 count");
        check(Arrays.equals(v3, M3Lex001Image.writeIndexed(words)), "deterministic v3 bytes");
        check(M3LexiconFormat.checkHeader(ByteBuffer.wrap(v3)) == M3LexiconFormat.M3LEX001, "v3 header gate");

        // The version-2 writer and its image are unchanged; v3 shares its directory and payload bytes.
        byte[] v2 = M3Lex001Image.write(words);
        check(M3Lex001Image.verify(ByteBuffer.wrap(v2)).version() == 2, "write() still emits version 2");
        int textEnd = textEnd(v3);
        check(textEnd == v2.length && Arrays.equals(Arrays.copyOfRange(v2, 64, textEnd),
                Arrays.copyOfRange(v3, 64, textEnd)), "v3 rows and payload equal the v2 bytes");
        check(Arrays.equals(facts.sha256(), payloadDigest(v3, textEnd)), "v3 digest covers the payload only");

        // Geometry: every row selects itself through its own complete-spelling key.
        ByteBuffer trailer = ByteBuffer.wrap(v3).order(ByteOrder.BIG_ENDIAN);
        check(trailer.getLong(textEnd) == M3Lex001Image.DIRECT_INDEX_MAGIC, "M3LXIDX2 magic");
        int displacementCount = trailer.getInt(textEnd + 16);
        int rowSlotCount = trailer.getInt(textEnd + 20);
        check(Integer.bitCount(displacementCount) == 1 && Integer.bitCount(rowSlotCount) == 1
                && rowSlotCount >= 2 * words.size(), "power-of-two geometry with load at most one half");
        check(trailer.getInt(textEnd + 24) == words.size() && trailer.getInt(textEnd + 28) == 0,
                "indexed rows and flags");
        check(v3.length == textEnd + INDEX_HEADER + 4L * (displacementCount + rowSlotCount), "exact v3 size");
        int rowLane = textEnd + INDEX_HEADER + 4 * displacementCount;
        int[] rows = new int[rowSlotCount];
        for (int slot = 0; slot < rowSlotCount; slot++) rows[slot] = trailer.getInt(rowLane + 4 * slot);

        // Trailer refusals (the VM falls back to the heap build; this cold verifier refuses outright).
        refused(Arrays.copyOf(v3, textEnd), "invalid dimensions", "no trailer");
        refused(Arrays.copyOf(v3, textEnd + 32), "invalid dimensions", "trailer shorter than its header");
        refused(Arrays.copyOf(v3, v3.length - 4), "invalid direct-index size", "truncated row lane");
        refused(Arrays.copyOf(v3, v3.length + 4), "invalid direct-index size", "trailing bytes");
        refused(flip(v3, rowLane + 3), "binding mismatch", "row lane tampered");
        refused(flip(v3, textEnd + INDEX_HEADER + 3), "binding mismatch", "displacement lane tampered");
        refused(flip(v3, textEnd + 40), "binding mismatch", "binding digest tampered");
        refused(rebind(putLong(v3, textEnd, 0x4d334c5849445831L)), "missing direct-index trailer",
                "unpublished M3LXIDX1 magic");
        refused(rebind(putInt(v3, textEnd + 28, 1)), "invalid direct-index header", "nonzero flags");
        refused(rebind(putInt(v3, textEnd + 24, words.size() - 1)), "invalid direct-index header",
                "indexed rows differ");
        int empty = slot(rows, false);
        refused(rebind(putInt(v3, rowLane + 4 * empty, words.size() + 1)), "row out of range", "row above count");
        refused(rebind(putInt(v3, rowLane + 4 * empty, -1)), "row out of range", "negative row");
        refused(rebind(putInt(v3, rowLane + 4 * empty, 1)), "occupancy mismatch", "extra occupied slot");
        refused(rebind(swap(v3, rowLane, rows)), "does not select itself", "unproven geometry");
        refused(rebind(putLong(v3, textEnd + 8, trailer.getLong(textEnd + 8) + 1)), "does not select itself",
                "wrong seed");
        refused(rebind(putInt(v3, textEnd + 20, rowSlotCount - 1)), "invalid direct-index header",
                "non-power-of-two slot count");
        List<String> other = new ArrayList<>(words);
        other.set(other.size() / 2, other.get(other.size() / 2) + "\u0001");
        other.sort(String::compareTo);
        refused(transplant(v3, M3Lex001Image.writeIndexed(other)), "binding mismatch",
                "trailer bound to another payload");

        // Container and payload refusals.
        refused(flip(v3, 64 + 12 * words.size()), "checksum", "v3 payload tampered");
        refused(sealWhole(v3), "checksum", "v3 sealed over the whole image");
        refused(putInt(v3, 8, 4), "unsupported version", "version 4");
        try {
            M3LexiconFormat.checkHeader(ByteBuffer.wrap(putInt(v3, 8, 4)));
            throw new AssertionError("format gate accepted version 4");
        } catch (M3LexiconFormatException expected) {
            check(true, "format gate refuses version 4");
        }

        // Empty dictionary keeps a valid minimal geometry; v1/v2 compatibility is untouched.
        byte[] emptyV3 = M3Lex001Image.writeIndexed(List.of());
        check(M3Lex001Image.verify(ByteBuffer.wrap(emptyV3)).count() == 0, "empty v3 verifies");
        check(emptyV3.length == 64 + INDEX_HEADER + 4 * (1 + 2), "empty v3 minimal geometry");
        check(M3Lex001Image.verify(ByteBuffer.wrap(M3Lex001Image.write(List.of()))).version() == 2,
                "empty v2 unchanged");
        try {
            M3Lex001Image.writeIndexed(List.of("b", "a"));
            throw new AssertionError("unsorted list accepted");
        } catch (IllegalArgumentException expected) {
            check(true, "writeIndexed refuses unsorted input");
        }

        if (args.length == 2 && args[0].equals("--emit")) {
            Path dir = Path.of(args[1]);
            Files.createDirectories(dir);
            Files.write(dir.resolve("receiver-v3.m3lex"), v3);
            Files.write(dir.resolve("receiver-v3.words"), escapedLines(words));
            System.out.println("M3LEX_V3_EMITTED " + dir.resolve("receiver-v3.m3lex") + " bytes=" + v3.length);
        }
        System.out.println("M3LEX_V3_DIRECT_INDEX_JAVA21_PASS assertions=" + assertions + " words=" + words.size()
                + " slots=" + rowSlotCount + " buckets=" + displacementCount);
    }

    private static List<String> words(int count, long seed) {
        TreeSet<String> result = new TreeSet<>(List.of(
                "", "a", "Aa", "BB", "é", "é", "नमस्ते", "猫",
                "😀", "\ud800", "\udc00"));
        char[] alphabet = {'a', 'B', '0', 0, 'é', '你', '\ud800', '\udc00', '\ud83d', '\ude80', 'q'};
        Random random = new Random(seed);
        while (result.size() < count) {
            char[] units = new char[1 + random.nextInt(20)];
            for (int i = 0; i < units.length; i++) units[i] = alphabet[random.nextInt(alphabet.length)];
            result.add(new String(units));
        }
        return new ArrayList<>(result);
    }

    /** One word per line; backslash and every unit outside printable ASCII escaped as backslash-u. */
    private static List<String> escapedLines(List<String> words) {
        List<String> lines = new ArrayList<>(words.size());
        for (String word : words) {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < word.length(); i++) {
                char unit = word.charAt(i);
                if (unit == '\\' || unit < 0x20 || unit > 0x7e) out.append(String.format("\\u%04x", (int) unit));
                else out.append(unit);
            }
            lines.add(out.toString());
        }
        return lines;
    }

    private static int textEnd(byte[] image) {
        ByteBuffer header = ByteBuffer.wrap(image).order(ByteOrder.BIG_ENDIAN);
        return Math.toIntExact(header.getLong(16) + 2 * header.getLong(24));
    }

    private static byte[] payloadDigest(byte[] image, int textEnd) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(image, 0, 32);
        sha.update(image, 64, textEnd - 64);
        return sha.digest();
    }

    private static byte[] rebind(byte[] image) throws Exception {
        int start = textEnd(image);
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(image, 32, 32);
        sha.update(image, start, 32);
        sha.update(image, start + INDEX_HEADER, image.length - start - INDEX_HEADER);
        System.arraycopy(sha.digest(), 0, image, start + 32, 32);
        return image;
    }

    private static byte[] sealWhole(byte[] image) throws Exception {
        byte[] copy = image.clone();
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(copy, 0, 32);
        sha.update(copy, 64, copy.length - 64);
        System.arraycopy(sha.digest(), 0, copy, 32, 32);
        return copy;
    }

    private static byte[] transplant(byte[] target, byte[] donor) {
        int targetEnd = textEnd(target);
        int donorEnd = textEnd(donor);
        byte[] image = Arrays.copyOf(target, targetEnd + donor.length - donorEnd);
        System.arraycopy(donor, donorEnd, image, targetEnd, donor.length - donorEnd);
        return image;
    }

    private static byte[] swap(byte[] image, int rowLane, int[] rows) {
        byte[] copy = image.clone();
        int first = slot(rows, true);
        for (int slot = first + 1; slot < rows.length; slot++) {
            if (rows[slot] != 0) {
                ByteBuffer.wrap(copy).putInt(rowLane + 4 * first, rows[slot]).putInt(rowLane + 4 * slot, rows[first]);
                return copy;
            }
        }
        throw new AssertionError("fixture needs two occupied slots");
    }

    private static int slot(int[] rows, boolean occupied) {
        for (int slot = 0; slot < rows.length; slot++) if ((rows[slot] != 0) == occupied) return slot;
        throw new AssertionError("no slot occupied=" + occupied);
    }

    private static byte[] flip(byte[] image, int at) {
        byte[] copy = image.clone();
        copy[at] ^= 1;
        return copy;
    }

    private static byte[] putInt(byte[] image, int at, int value) {
        byte[] copy = image.clone();
        ByteBuffer.wrap(copy).putInt(at, value);
        return copy;
    }

    private static byte[] putLong(byte[] image, int at, long value) {
        byte[] copy = image.clone();
        ByteBuffer.wrap(copy).putLong(at, value);
        return copy;
    }

    private static void refused(byte[] bytes, String fragment, String caseName) {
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
