/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Literal split delimiters of an M3-backed String remain views of the receiver owner
 * @modules java.base/java.lang:+open
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:-UseM3StringStorage
 *      M3StringSplitDelimiterOwnerTest plain
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3StringSplitDelimiterOwnerTest m3
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      -XX:-CompactStrings M3StringSplitDelimiterOwnerTest m3
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Random;
import java.util.regex.Pattern;

/**
 * Regression for the literal split lane. Every result must equal the independent Pattern
 * oracle over a char-backed StringBuilder. For an M3-backed receiver, each nonempty piece,
 * including each multi-character literal delimiter, must be a view of the receiver's own
 * canonical owner and never the caller's delimiter object. A receiver without M3 storage keeps
 * the original literal lane, which returns the caller's delimiter object itself.
 */
public final class M3StringSplitDelimiterOwnerTest {
    private static final String[] LITERALS = {
            "::", "aa", "abc", "--", "\u0100\u0101", "x\u0100", "\u00e9\u00e9"};
    // Not admitted to the literal lane; the Pattern path also slices the receiver.
    private static final String[] PATTERN_DELIMITERS = {"\ud83d\ude42", "a\ud83d\ude42"};
    private static final String[] TEXTS = {
            "boo::and::foo", "::lead", "trail::", "::", "a::::b", ":::", ":::::", "no-delimiter",
            "aaaaa", "aaaa", "abcabcab", "abcabc", "x--y--", "--", "---",
            "\u0100\u0101x\u0100\u0101y\u0100\u0101", "x\u0100x\u0100\u0100x\u0100",
            "\u00e9\u00e9\u00e9caf\u00e9\u00e9", "a\ud83d\ude42b\ud83d\ude42\ud83d\ude42",
            "mixed::\u0100\u0101--abc\ud83d\ude42aa"};
    private static final int[] LIMITS = {-2, -1, 0, 1, 2, 3, 4, 64};
    private static final char[] ALPHABET = {
            'a', 'b', 'c', ':', '-', 'x', '\u00e9', '\u0100', '\u0101', '\ud83d', '\ude42'};

    private static Field storage;
    private static Method owner;
    private static Class<?> tupleType;
    private static boolean m3Mode;
    private static long checks;
    private static long m3Receivers;
    private static long plainReceivers;
    private static long tupleReceivers;
    private static long m3Delimiters;
    private static long ownedPieces;
    private static long plainDelimiters;

    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !(args[0].equals("m3") || args[0].equals("plain"))) {
            throw new IllegalArgumentException("expected one mode argument: m3 or plain");
        }
        m3Mode = args[0].equals("m3");
        storage = String.class.getDeclaredField("m3");
        storage.setAccessible(true);
        Class<?> m3 = Class.forName("java.lang.M3String");
        owner = m3.getDeclaredMethod("owner");
        owner.setAccessible(true);
        tupleType = Class.forName("java.lang.M3StringTuple");

        for (String text : TEXTS) {
            for (String receiver : receivers(text)) {
                for (String literal : LITERALS) exercise(receiver, literal, true);
                for (String delimiter : PATTERN_DELIMITERS) exercise(receiver, delimiter, false);
            }
        }
        randomized();
        coverage();
        System.out.println("M3_STRING_SPLIT_DELIMITER_OWNER_PASS|mode=" + args[0]
                + "|checks=" + checks + "|m3Receivers=" + m3Receivers
                + "|tupleReceivers=" + tupleReceivers + "|plainReceivers=" + plainReceivers
                + "|m3Delimiters=" + m3Delimiters + "|ownedPieces=" + ownedPieces
                + "|plainDelimiters=" + plainDelimiters);
    }

    /** Flat, composed and nonzero-offset views of the same UTF-16 text. */
    private static String[] receivers(String text) throws ReflectiveOperationException {
        String flat = new String(text.toCharArray());
        int first = text.length() / 3;
        int second = (text.length() * 2) / 3;
        String joined = String.join("", new String(text.substring(0, first).toCharArray()),
                new String(text.substring(first, second).toCharArray()),
                new String(text.substring(second).toCharArray()));
        String framed = new String(("<<" + text + ">>").toCharArray());
        String range = framed.substring(2, framed.length() - 2);
        for (String receiver : new String[] {flat, joined, range}) {
            check(receiver.equals(text), "receiver content: " + text);
            if (m3Mode && !text.isEmpty()) {
                check(storage.get(receiver) != null,
                        "constructed receiver must use canonical M3 storage: " + text);
            }
            if (!m3Mode) {
                check(storage.get(receiver) == null, "plain run admitted M3 storage: " + text);
            }
        }
        return new String[] {flat, joined, range};
    }

    private static void randomized() throws Exception {
        Random random = new Random(0x4d3353504c44454cL);
        for (int trial = 0; trial < 768; trial++) {
            char[] units = new char[random.nextInt(72)];
            for (int i = 0; i < units.length; i++) {
                units[i] = ALPHABET[random.nextInt(ALPHABET.length)];
            }
            String text = new String(units);
            String[] receivers = receivers(text);
            String receiver = receivers[random.nextInt(receivers.length)];
            if (random.nextInt(5) == 0) {
                exercise(receiver, PATTERN_DELIMITERS[random.nextInt(PATTERN_DELIMITERS.length)],
                        false);
            } else {
                exercise(receiver, LITERALS[random.nextInt(LITERALS.length)], true);
            }
        }
    }

    private static void exercise(String receiver, String delimiter, boolean literalLane)
            throws Exception {
        Object receiverStorage = storage.get(receiver);
        if (receiverStorage != null) {
            m3Receivers++;
            if (tupleType.isInstance(owner.invoke(receiverStorage))) tupleReceivers++;
        } else {
            plainReceivers++;
        }
        Pattern pattern = Pattern.compile(delimiter);
        for (int limit : LIMITS) {
            String[] expectedSplit = pattern.split(new StringBuilder(receiver), limit);
            String[] actualSplit = receiver.split(delimiter, limit);
            check(Arrays.equals(actualSplit, expectedSplit),
                    "split parity " + describe(receiver, delimiter, limit));
            verifyPieces(receiver, receiverStorage, delimiter, actualSplit, false, literalLane,
                    limit);

            String[] expectedDelimited =
                    pattern.splitWithDelimiters(new StringBuilder(receiver), limit);
            String[] actualDelimited = receiver.splitWithDelimiters(delimiter, limit);
            check(Arrays.equals(actualDelimited, expectedDelimited),
                    "splitWithDelimiters parity " + describe(receiver, delimiter, limit));
            verifyPieces(receiver, receiverStorage, delimiter, actualDelimited, true, literalLane,
                    limit);
        }
        check(Arrays.equals(receiver.split(delimiter), receiver.split(delimiter, 0)),
                "one-argument split equals limit zero " + describe(receiver, delimiter, 0));
    }

    private static void verifyPieces(String receiver, Object receiverStorage, String delimiter,
            String[] pieces, boolean withDelimiters, boolean literalLane, int limit)
            throws Exception {
        String label = describe(receiver, delimiter, limit) + " delimiters=" + withDelimiters;
        if (pieces.length == 1 && receiver.indexOf(delimiter) < 0) {
            check(pieces[0] == receiver, "no-match split returns the receiver " + label);
        }
        Object receiverOwner = receiverStorage == null ? null : owner.invoke(receiverStorage);
        for (int i = 0; i < pieces.length; i++) {
            String piece = pieces[i];
            boolean delimiterPiece = withDelimiters && (i & 1) == 1;
            if (delimiterPiece) {
                check(piece.equals(delimiter), "delimiter piece content " + label);
            }
            if (receiverStorage != null) {
                if (piece.isEmpty()) continue;
                Object pieceStorage = storage.get(piece);
                check(pieceStorage != null, "nonempty piece lost M3 storage " + label);
                if (literalLane) {
                    check(owner.invoke(pieceStorage) == receiverOwner,
                            "piece is not a view of the receiver owner " + label);
                    ownedPieces++;
                }
                if (delimiterPiece) {
                    check(piece != delimiter,
                            "M3 receiver returned the caller's delimiter object " + label);
                    m3Delimiters++;
                }
            } else if (delimiterPiece && literalLane) {
                check(piece == delimiter,
                        "plain literal lane returns the caller's delimiter object " + label);
                plainDelimiters++;
            }
        }
    }

    private static void coverage() {
        if (m3Mode) {
            check(m3Receivers > 0 && tupleReceivers > 0, "M3 flat and tuple receivers exercised");
            check(m3Delimiters > 0, "M3 delimiter pieces exercised");
            check(ownedPieces > 0, "owner views of literal pieces exercised");
        } else {
            check(m3Receivers == 0, "plain run has no M3 receiver");
            check(plainDelimiters > 0, "plain literal delimiter identity exercised");
        }
    }

    private static String describe(String receiver, String delimiter, int limit) {
        return "receiver=" + escape(receiver) + " delimiter=" + escape(delimiter)
                + " limit=" + limit;
    }

    private static String escape(String value) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char unit = value.charAt(i);
            if (unit >= 0x20 && unit < 0x7f) {
                out.append(unit);
            } else {
                out.append(String.format("\\u%04x", (int) unit));
            }
        }
        return out.toString();
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
