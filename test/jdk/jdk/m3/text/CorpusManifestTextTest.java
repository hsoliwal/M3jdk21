/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary A corpus manifest gives back each text it was made of, damaged manifests are refused
 *          with IOException, and so is a shard file name that no file system accepts
 * @modules java.base/jdk.m3.text
 * @run main CorpusManifestTextTest
 */
/*
 * @test
 * @summary The sidecar text readers of the shared lexicon catalogs refuse an escape that the end
 *          of the text cuts short with IOException, also at the end of a Latin-1 String of
 *          Integer.MAX_VALUE - 2 units
 * @requires vm.bits == 64 & os.maxMemory >= 10g
 * @modules java.base/jdk.m3.text:+open
 * @run main/othervm -Xmx6g -XX:+CompactStrings CorpusManifestTextTest sidecar-max-length
 */

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import jdk.m3.text.M3CorpusSourceReceipt;
import jdk.m3.text.M3LanguageCorpusManifest;
import jdk.m3.text.SharedLexiconCatalog;
import jdk.m3.text.SharedRelatedLexemeCatalog;

public final class CorpusManifestTextTest {
    private CorpusManifestTextTest() { }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("sidecar-max-length")) {
            sidecarMaxLength();
            return;
        }
        Path dir = Files.createTempDirectory(Path.of("."), "corpus");
        texts(dir);
        damaged(dir);
        shardName(dir);
    }

    private static void texts(Path dir) throws IOException {
        List<String> texts = List.of("r?", "r\ud800", "r\udc00", "r\ud83d\ude00", "r\u00e9");
        Set<String> roots = new HashSet<>();
        for (String text : texts) {
            var manifest = M3LanguageCorpusManifest.of(List.of(artifact(text)));
            if (!roots.add(manifest.root())) {
                throw new AssertionError("text " + texts.indexOf(text) + " has no own root");
            }
            var read = write(dir, manifest.canonicalBytes());
            if (!read.artifacts().equals(manifest.artifacts())
                    || !read.root().equals(manifest.root())) {
                throw new AssertionError("text " + texts.indexOf(text) + " is changed by a reread");
            }
        }
        // The values of an artifact make the same artifact, also without a period: an absent
        // period reads back as "" and is given as null again, since "" itself is refused.
        var first = artifact("r");
        String period = first.period().isEmpty() ? null : first.period();
        var second = new M3LanguageCorpusManifest.Artifact(first.plane(), first.languageTag(),
                first.corpusId(), first.tokenKind(), first.tokenizerVersion(),
                first.normalizationVersion(), first.generation(), first.coordinateFingerprint(),
                first.dictionarySha256(), first.outputSha256(), first.source(),
                first.attribution(), first.rightsEvidence(), first.order(), period);
        if (!first.equals(second)) throw new AssertionError("copy of an artifact");
        try {
            new M3LanguageCorpusManifest.Artifact(first.plane(), first.languageTag(),
                    first.corpusId(), first.tokenKind(), first.tokenizerVersion(),
                    first.normalizationVersion(), first.generation(),
                    first.coordinateFingerprint(), first.dictionarySha256(),
                    first.outputSha256(), first.source(), first.attribution(),
                    first.rightsEvidence(), first.order(), "");
            throw new AssertionError("an empty period is accepted");
        } catch (IllegalArgumentException expected) {
            // the release contract refuses "" (M3LanguageCorpusManifestRefusalContractTest)
        }
    }

    /** Each truncation and each changed byte is refused, or gives a manifest with another root. */
    private static void damaged(Path dir) throws IOException {
        var manifest = M3LanguageCorpusManifest.of(List.of(artifact("r")));
        byte[] good = manifest.canonicalBytes();
        for (int i = 0; i < good.length; i++) {
            byte[] changed = good.clone();
            changed[i] ^= 1;
            for (byte[] bytes : new byte[][] {java.util.Arrays.copyOf(good, i), changed}) {
                try {
                    if (write(dir, bytes).root().equals(manifest.root())) {
                        throw new AssertionError("byte " + i + " does not count");
                    }
                } catch (IOException expected) {
                    // The only exception type for a damaged file.
                }
            }
        }
    }

    private static void shardName(Path dir) throws IOException {
        Files.writeString(dir.resolve("m3.shards.tsv"),
                "shard_id\tfile\tfirst_lexeme\tlast_lexeme\timage_records\tutf16_units\tsha256\n"
                + "0\ta\0b\ta\tb\t1\t1\t" + "0".repeat(64) + "\n", StandardCharsets.UTF_8);
        try {
            SharedLexiconCatalog.open(dir);
        } catch (IOException expected) {
            if (!expected.getMessage().contains("unsafe shard file")) throw expected;
            return;
        }
        throw new AssertionError("shard file name with a zero character was accepted");
    }

    /**
     * Each sidecar reader refuses a backslash, u and one digit at the end of a text with the
     * IOException it gives for them in a short text, also in a Latin-1 String of
     * Integer.MAX_VALUE - 2 units, where the index after the backslash plus 5 passes
     * Integer.MAX_VALUE. The private readers are called by reflection: reading a line that long
     * from a file would need far more heap. Needs about 4 GB of heap.
     */
    private static void sidecarMaxLength() throws Exception {
        List<String> failures = new ArrayList<>();
        // The related reader turns two backslashes into one, which keeps its result short.
        for (Class<?> catalog : List.of(SharedLexiconCatalog.class,
                SharedRelatedLexemeCatalog.class)) {
            String unit = catalog == SharedLexiconCatalog.class ? "x" : "\\\\";
            Method decode = catalog.getDeclaredMethod("decodeSidecarText", String.class,
                    int.class);
            decode.setAccessible(true);
            String expected = refusal(decode, "\\u1");
            String actual = refusal(decode, longText(unit, "\\u1"));
            System.out.println(catalog.getSimpleName() + ": " + actual);
            if (!expected.equals(actual)) {
                failures.add(catalog.getSimpleName() + ": " + actual + " instead of " + expected);
            }
        }
        if (!failures.isEmpty()) throw new AssertionError(failures);
    }

    /** What reading {@code text} with {@code decode} ends with; an IOException gives its message */
    private static String refusal(Method decode, String text) throws Exception {
        try {
            return "accepted: " + decode.invoke(null, text, 0).toString().length() + " units";
        } catch (InvocationTargetException e) {
            return e.getCause() instanceof IOException refused ? refused.getMessage()
                    : e.getCause().toString();
        }
    }

    /**
     * A Latin-1 String of Integer.MAX_VALUE - 2 units: {@code unit} repeated, 'x' up to the
     * tail, then {@code tail}.
     */
    private static String longText(String unit, String tail) {
        byte[] bytes = new byte[Integer.MAX_VALUE - 2];
        int prefix = bytes.length - tail.length();
        int whole = prefix - prefix % unit.length();
        for (int i = 0; i < unit.length(); i++) bytes[i] = (byte) unit.charAt(i);
        for (int filled = unit.length(); filled < whole; ) {
            int count = Math.min(filled, whole - filled);
            System.arraycopy(bytes, 0, bytes, filled, count);
            filled += count;
        }
        Arrays.fill(bytes, whole, prefix, (byte) 'x');
        for (int i = 0; i < tail.length(); i++) bytes[prefix + i] = (byte) tail.charAt(i);
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    private static M3LanguageCorpusManifest write(Path dir, byte[] bytes) throws IOException {
        Path file = dir.resolve("manifest.tsv");
        Files.write(file, bytes);
        return M3LanguageCorpusManifest.read(file);
    }

    private static M3LanguageCorpusManifest.Artifact artifact(String revision) {
        String hash = "0".repeat(64);
        return new M3LanguageCorpusManifest.Artifact(M3LanguageCorpusManifest.Plane.TRANSLATION,
                "en", "corpus", "kind", "tokens", "normal", 0, 0, hash, hash,
                new M3CorpusSourceReceipt("provider", URI.create("https://example.org/corpus"),
                        revision, "licence", hash),
                "attribution", URI.create("https://example.org/rights"), 0, null);
    }
}
