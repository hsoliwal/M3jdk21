// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary Forged, truncated and oversized grammar images are refused with their diagnostics
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.regexcursor:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          GrammarImageRefusalTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.regexcursor.GrammarImageRefusalTest
 */

package jdk.m3.regexcursor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * Complete images ({@link GrammarSpecification#image()}) and syntax images
 * ({@link GrammarSpecification#syntaxImage()}) that are forged, truncated or too large are
 * refused with their diagnostics. The images are decoded and re-encoded here from the layout
 * the writers document, independently of GrammarSpecification's readers; an unchanged re-encode
 * reproduces the original bytes and loads.
 */
class GrammarImageRefusalTest {
    private static final List<StaticGrammarLexicon.Literal> LITERALS = List.of(
            new StaticGrammarLexicon.Literal("(", 1, false),
            new StaticGrammarLexicon.Literal(")", 2, false),
            new StaticGrammarLexicon.Literal("x", 3, true));
    private static final List<GrammarSpecification.RegexRule> REGEX =
            List.of(new GrammarSpecification.RegexRule(4, "[0-9]+", 0, 0));
    /** S -> ( E ) and E -> x | epsilon; nonterminal index 0 is E (-2), 1 is S (-1). */
    private static final List<GrammarSpecification.Production> RULES = List.of(
            new GrammarSpecification.Production(-1, new int[] {1, -2, 2}),
            new GrammarSpecification.Production(-2, new int[] {3}),
            new GrammarSpecification.Production(-2, new int[0]));

    private static GrammarSpecification grammar() {
        return GrammarSpecification.compile("image-test", "1", LITERALS, REGEX, -1, RULES);
    }

    private record Lexeme(String spelling, int tokenId, boolean contextual) { }
    private record Rule(int tokenId, String expression, int flags, int precedence) { }
    private record Row(int lhs, int[] rhs) { }

    private static String text(DataInputStream in) throws IOException {
        char[] units = new char[in.readInt()];
        for (int i = 0; i < units.length; i++) units[i] = in.readChar();
        return new String(units);
    }

    private static void text(DataOutputStream out, String text) throws IOException {
        out.writeInt(text.length());
        out.writeChars(text);
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    /** Appends the 32-byte SHA-256 trailer both image kinds carry. */
    private static byte[] seal(byte[] body) {
        byte[] sealed = Arrays.copyOf(body, body.length + 32);
        System.arraycopy(sha256(body), 0, sealed, body.length, 32);
        return sealed;
    }

    /** Version 2 complete image fields, in the order image() writes them. */
    private static final class Complete {
        int magic;
        int version;
        String language;
        String revision;
        final List<Lexeme> lexemes = new ArrayList<>();
        final List<Rule> rules = new ArrayList<>();
        int start;
        final List<Row> rows = new ArrayList<>();
        long[] keys;
        int[] values;
        String fingerprint;
        byte[] trailing = new byte[0];

        static Complete decode(byte[] sealed) throws IOException {
            Complete c = new Complete();
            DataInputStream in = new DataInputStream(
                    new ByteArrayInputStream(sealed, 0, sealed.length - 32));
            c.magic = in.readInt();
            c.version = in.readInt();
            c.language = text(in);
            c.revision = text(in);
            for (int i = in.readInt(); i > 0; i--) {
                c.lexemes.add(new Lexeme(text(in), in.readInt(), in.readBoolean()));
            }
            for (int i = in.readInt(); i > 0; i--) {
                c.rules.add(new Rule(in.readInt(), text(in), in.readInt(), in.readInt()));
            }
            c.start = in.readInt();
            for (int i = in.readInt(); i > 0; i--) {
                int lhs = in.readInt();
                int[] rhs = new int[in.readInt()];
                for (int j = 0; j < rhs.length; j++) rhs[j] = in.readInt();
                c.rows.add(new Row(lhs, rhs));
            }
            c.keys = new long[in.readInt()];
            c.values = new int[c.keys.length];
            for (int i = 0; i < c.keys.length; i++) {
                c.keys[i] = in.readLong();
                c.values[i] = in.readInt();
            }
            c.fingerprint = text(in);
            assertEquals(0, in.available(), "the whole payload was decoded");
            return c;
        }

        byte[] payload() throws IOException {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeInt(magic);
            out.writeInt(version);
            text(out, language);
            text(out, revision);
            out.writeInt(lexemes.size());
            for (Lexeme lexeme : lexemes) {
                text(out, lexeme.spelling());
                out.writeInt(lexeme.tokenId());
                out.writeBoolean(lexeme.contextual());
            }
            out.writeInt(rules.size());
            for (Rule rule : rules) {
                out.writeInt(rule.tokenId());
                text(out, rule.expression());
                out.writeInt(rule.flags());
                out.writeInt(rule.precedence());
            }
            out.writeInt(start);
            out.writeInt(rows.size());
            for (Row row : rows) {
                out.writeInt(row.lhs());
                out.writeInt(row.rhs().length);
                for (int symbol : row.rhs()) out.writeInt(symbol);
            }
            out.writeInt(keys.length);
            for (int i = 0; i < keys.length; i++) {
                out.writeLong(keys[i]);
                out.writeInt(values[i]);
            }
            text(out, fingerprint);
            out.write(trailing);
            out.flush();
            return bytes.toByteArray();
        }
    }

    /** Syntax image fields, in the order syntaxImage() writes them. */
    private static final class Syntax {
        int magic;
        int version;
        final byte[] fingerprint = new byte[64];
        int start;
        int[] nonterminals;
        int[] terminals;
        long[] keys;
        int[] values;
        int declaredCount;
        byte[] trailing = new byte[0];

        private static int[] ints(DataInputStream in) throws IOException {
            int[] numbers = new int[in.readInt()];
            for (int i = 0; i < numbers.length; i++) numbers[i] = in.readInt();
            return numbers;
        }

        private static void ints(DataOutputStream out, int[] numbers) throws IOException {
            out.writeInt(numbers.length);
            for (int number : numbers) out.writeInt(number);
        }

        static Syntax decode(byte[] image) throws IOException {
            Syntax s = new Syntax();
            DataInputStream in = new DataInputStream(
                    new ByteArrayInputStream(image, 0, image.length - 32));
            s.magic = in.readInt();
            s.version = in.readInt();
            in.readFully(s.fingerprint);
            s.start = in.readInt();
            s.nonterminals = ints(in);
            s.terminals = ints(in);
            s.declaredCount = in.readInt();
            s.keys = new long[s.declaredCount];
            s.values = new int[s.declaredCount];
            for (int i = 0; i < s.keys.length; i++) {
                s.keys[i] = in.readLong();
                s.values[i] = in.readInt();
            }
            assertEquals(0, in.available(), "the whole body was decoded");
            return s;
        }

        byte[] body() throws IOException {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeInt(magic);
            out.writeInt(version);
            out.write(fingerprint);
            out.writeInt(start);
            ints(out, nonterminals);
            ints(out, terminals);
            out.writeInt(declaredCount);
            for (int i = 0; i < keys.length; i++) {
                out.writeLong(keys[i]);
                out.writeInt(values[i]);
            }
            out.write(trailing);
            out.flush();
            return bytes.toByteArray();
        }
    }

    private static GrammarSpecification load(byte[] sealed) {
        return GrammarSpecification.fromImage(sealed, GrammarSpecification.imageSha256(sealed));
    }

    private static String completeRefusal(Consumer<Complete> change) throws IOException {
        Complete image = Complete.decode(grammar().image());
        change.accept(image);
        byte[] sealed = seal(image.payload());
        return assertThrows(IllegalArgumentException.class, () -> load(sealed)).getMessage();
    }

    private static GrammarSpecification withSyntax(byte[] image) {
        return GrammarSpecification.compileWithSyntaxImage("image-test", "1", LITERALS, REGEX, -1,
                RULES, image);
    }

    private static String syntaxRefusal(Consumer<Syntax> change) throws IOException {
        Syntax image = Syntax.decode(grammar().syntaxImage());
        change.accept(image);
        byte[] sealed = seal(image.body());
        return assertThrows(IllegalArgumentException.class, () -> withSyntax(sealed)).getMessage();
    }

    private static void assertSameLanguage(GrammarSpecification expected,
            GrammarSpecification actual) {
        assertEquals(expected.grammarSha256(), actual.grammarSha256());
        assertTrue(actual.contextual(3));
        int[][] samples = {{1, 2}, {1, 3, 2}, {1, 3}, {3}, {1, 4, 2}, {}, {1, 3, 3, 2}};
        for (int[] tokens : samples) {
            assertEquals(expected.accepts(tokens), actual.accepts(tokens), Arrays.toString(tokens));
        }
        assertTrue(actual.accepts(new int[] {1, 3, 2}));
        assertFalse(actual.accepts(new int[] {1, 3, 3, 2}));
    }

    @Test
    void unchangedReencodingLoads() throws IOException {
        GrammarSpecification source = grammar();
        byte[] complete = source.image();
        Complete decoded = Complete.decode(complete);
        assertEquals(3, decoded.keys.length);
        byte[] rewritten = seal(decoded.payload());
        assertArrayEquals(complete, rewritten);
        assertSameLanguage(source, GrammarSpecification.fromImageBuffer(ByteBuffer.wrap(rewritten),
                GrammarSpecification.imageSha256(rewritten)));

        byte[] syntax = source.syntaxImage();
        byte[] resealed = seal(Syntax.decode(syntax).body());
        assertArrayEquals(syntax, resealed);
        assertSameLanguage(source, withSyntax(resealed));
    }

    private static void swap(Complete c, int i, int j) {
        long key = c.keys[i];
        c.keys[i] = c.keys[j];
        c.keys[j] = key;
        int value = c.values[i];
        c.values[i] = c.values[j];
        c.values[j] = value;
    }

    @Test
    void forgedCompleteImagesAreRefused() throws IOException {
        assertEquals("invalid grammar image length", assertThrows(IllegalArgumentException.class,
                () -> GrammarSpecification.fromImageBuffer(ByteBuffer.allocate(39), "0".repeat(64)))
                .getMessage());
        assertEquals("invalid grammar image magic", completeRefusal(c -> c.magic = 0x4d334700));
        assertEquals("unsupported grammar image schema 3", completeRefusal(c -> c.version = 3));
        assertEquals("unsorted prediction keys", completeRefusal(c -> swap(c, 0, 1)));
        assertEquals("invalid prediction value", completeRefusal(c -> c.values[0] = c.rows.size()));
        // Key 0 predicts for E (-2), but production 0 belongs to S (-1).
        assertEquals("invalid predictive transition", completeRefusal(c -> c.values[0] = 0));
        assertEquals("trailing grammar image payload",
                completeRefusal(c -> c.trailing = new byte[] {0}));
        assertEquals("undefined grammar terminal",
                completeRefusal(c -> c.rows.set(1, new Row(-2, new int[] {9}))));
        assertEquals("undefined nonterminal",
                completeRefusal(c -> c.rows.set(0, new Row(-1, new int[] {1, -7, 2}))));
        assertEquals("invalid grammar start", completeRefusal(c -> c.start = -7));
        assertEquals("grammar fingerprint mismatch",
                completeRefusal(c -> c.fingerprint = "0".repeat(64)));
        // Changing a token's meaning under the old fingerprint is caught by the fingerprint.
        assertEquals("grammar fingerprint mismatch",
                completeRefusal(c -> c.rules.set(0, new Rule(4, "[0-8]+", 0, 0))));
        assertEquals("invalid UTF-16 image text length",
                completeRefusal(c -> c.fingerprint = "0".repeat(65)));
    }

    @Test
    void truncatedCompleteImageIsRefused() throws IOException {
        // Magic and version only: the language text is missing.
        byte[] sealed = seal(Arrays.copyOf(Complete.decode(grammar().image()).payload(), 8));
        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> load(sealed));
        assertEquals("invalid grammar image", refusal.getMessage());
        assertInstanceOf(EOFException.class, refusal.getCause());
    }

    @Test
    void forgedSyntaxImagesAreRefused() throws IOException {
        assertEquals("unsupported syntax image version", syntaxRefusal(s -> s.version = 2));
        assertEquals("syntax image symbol identity mismatch", syntaxRefusal(s -> s.start = -2));
        assertEquals("syntax image vector length mismatch", syntaxRefusal(
                s -> s.nonterminals = Arrays.copyOf(s.nonterminals, s.nonterminals.length + 1)));
        assertEquals("syntax image decision count invalid",
                syntaxRefusal(s -> s.declaredCount = -1));
        assertEquals("syntax image trailing bytes",
                syntaxRefusal(s -> s.trailing = new byte[] {0, 0, 0, 0}));

        // Cut inside the first terminal ID; still longer than the 120-byte minimum.
        Syntax syntax = Syntax.decode(grammar().syntaxImage());
        int cut = 8 + 64 + 4 + 4 + 4 * syntax.nonterminals.length + 4 + 2;
        byte[] sealed = seal(Arrays.copyOf(syntax.body(), cut));
        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> withSyntax(sealed));
        assertEquals("truncated/invalid syntax image", refusal.getMessage());
        assertInstanceOf(EOFException.class, refusal.getCause());
    }

    @Test
    void oversizedImagesAreRefused() {
        // A -> t for 1,200 terminals and X_k -> A for 1,166 nonterminals: every X_k predicts
        // every terminal, 1,400,400 decisions of 12 bytes each in both images.
        int terminals = 1_200;
        int users = 1_166;
        List<StaticGrammarLexicon.Literal> literals = new ArrayList<>(terminals);
        List<GrammarSpecification.Production> rules = new ArrayList<>(terminals + users);
        for (int t = 1; t <= terminals; t++) {
            literals.add(new StaticGrammarLexicon.Literal("t" + t, t, false));
            rules.add(new GrammarSpecification.Production(-1, new int[] {t}));
        }
        for (int k = 2; k <= users + 1; k++) {
            rules.add(new GrammarSpecification.Production(-k, new int[] {-1}));
        }
        GrammarSpecification wide =
                GrammarSpecification.compile("wide", "1", literals, List.of(), -2, rules);
        assertTrue(wide.accepts(new int[] {7}));
        assertTrue(wide.accepts(new int[] {terminals}));
        assertFalse(wide.accepts(new int[] {7, 7}));
        assertEquals("syntax image size limit exceeded",
                assertThrows(IllegalArgumentException.class, wide::syntaxImage).getMessage());
        assertEquals("grammar image size limit exceeded",
                assertThrows(IllegalStateException.class, wide::image).getMessage());
    }
}
