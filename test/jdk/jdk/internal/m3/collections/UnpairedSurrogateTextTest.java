/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Texts that differ in an unpaired surrogate get different DigestOps digests, and a
 *          source or method signal image whose names UTF-8 cannot keep is refused
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @run main UnpairedSurrogateTextTest
 */

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import jdk.internal.m3.collections.DigestOps;
import jdk.internal.m3.collections.MethodSignalImage;
import jdk.m3.collections.SourceSignalImage;

public class UnpairedSurrogateTextTest {
    private static final String SOURCE_HEADER = "# M3JDK21-SOURCE-SIGNALS/1\n";
    private static final String METHOD_HEADER = "# M3JDK21-METHOD-SIGNALS/1\n"
            + "# M=exact source AST counts; C=attributed method-call candidates, not runtime"
            + " observations\n"
            + "# method identity is the attributed owner/signature, not a lexical hash\n";
    /** An unpaired high surrogate, which UTF-8 writes as a question mark. */
    private static final String HIGH = String.valueOf((char) 0xd800);
    /** An unpaired low surrogate. */
    private static final String LOW = String.valueOf((char) 0xdc00);
    /** U+1F600, a surrogate pair, which UTF-8 keeps. */
    private static final String PAIR = Character.toString(0x1f600);

    public static void main(String[] args) throws Exception {
        digests();
        sourceImage();
        methodImage();
    }

    private static void digests() throws Exception {
        List<String> wellFormed = List.of("", "?", "a?", "abc",
                Character.toString(0xe9), Character.toString(0xff), PAIR);
        List<String> malformed = List.of(HIGH, LOW, "a" + HIGH, LOW + HIGH);
        for (String text : wellFormed) {
            byte[] utf8 = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            check(Arrays.equals(DigestOps.sha256Utf8(text), utf8),
                    "the digest of " + escape(text) + " is the digest of its UTF-8");
        }
        List<String> texts = new ArrayList<>(wellFormed);
        texts.addAll(malformed);
        Map<String, String> owners = new HashMap<>();
        for (String text : texts) {
            String hex = DigestOps.sha256HexUtf8(text);
            check(hex.equals(HexFormat.of().formatHex(DigestOps.sha256Utf8(text))),
                    "the hex digest of " + escape(text) + " spells its digest");
            String other = owners.put(hex, text);
            check(other == null, escape(text) + " and " + escape(other)
                    + " have the same digest");
        }
    }

    private static void sourceImage() {
        String question = sealed(SOURCE_HEADER + sourceRow("p.A?"));
        check(SourceSignalImage.parse(question).typeName(0).equals("p.A?"),
                "a source type name with a question mark is kept");
        String pair = sealed(SOURCE_HEADER + sourceRow("p.A" + PAIR));
        check(SourceSignalImage.parse(pair).typeName(0).equals("p.A" + PAIR),
                "a source type name with a surrogate pair is kept");
        // Its UTF-8, and so its seal, is that of the image with the question mark.
        String lone = question.replace("p.A?", "p.A" + HIGH);
        refused("a source type name with an unpaired surrogate",
                () -> SourceSignalImage.parse(lone).typeName(0));
    }

    private static void methodImage() {
        String question = sealed(METHOD_HEADER + methodRow("p.A?#m()"));
        check(MethodSignalImage.parse(question).methodName(0).equals("p.A?#m()"),
                "a method name with a question mark is kept");
        String pair = sealed(METHOD_HEADER + methodRow("p.A" + PAIR + "#m()"));
        check(MethodSignalImage.parse(pair).methodName(0).equals("p.A" + PAIR + "#m()"),
                "a method name with a surrogate pair is kept");
        String lone = sealed(METHOD_HEADER + methodRow("p.A" + HIGH + "#m()"));
        refused("a method name with an unpaired surrogate",
                () -> MethodSignalImage.parse(lone).methodName(0));
        // Two distinct, ordered names that UTF-8 turns into the same name.
        String twins = sealed(METHOD_HEADER + methodRow("p.A?#m()")
                + methodRow("p.A" + HIGH + "#m()"));
        refused("two method names that differ in an unpaired surrogate", () -> {
            MethodSignalImage image = MethodSignalImage.parse(twins);
            return image.methodName(0) + " and " + image.methodName(1);
        });
    }

    private static String sourceRow(String owner) {
        return "S\t" + owner + "\t0".repeat(15) + "\n";
    }

    private static String methodRow(String symbol) {
        return "M\t" + symbol + "\t0".repeat(14) + "\n";
    }

    /** Seals the payload the way the compiler plugins do, with the SHA-256 of its UTF-8. */
    private static String sealed(String payload) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8));
            return payload + "# sha256\t" + HexFormat.of().formatHex(digest) + "\n";
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static void refused(String what, Supplier<String> parse) {
        String names;
        try {
            names = parse.get();
        } catch (IllegalArgumentException expected) {
            System.out.println("refused " + what + ": " + expected.getMessage());
            return;
        }
        throw new AssertionError(what + " was accepted and reads back as " + escape(names));
    }

    /** The text in quotes, with each character outside printable ASCII as its code. */
    private static String escape(String text) {
        if (text == null) return "null";
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x20 && c < 0x7f) {
                out.append(c);
            } else {
                out.append("<").append(Integer.toHexString(c)).append(">");
            }
        }
        return out.append('"').toString();
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError("failed: " + what);
    }
}
