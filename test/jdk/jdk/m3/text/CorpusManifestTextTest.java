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

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import jdk.m3.text.M3CorpusSourceReceipt;
import jdk.m3.text.M3LanguageCorpusManifest;
import jdk.m3.text.SharedLexiconCatalog;

public final class CorpusManifestTextTest {
    private CorpusManifestTextTest() { }

    public static void main(String[] args) throws Exception {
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
        // The values of an artifact make the same artifact, also without a period.
        var first = artifact("r");
        var second = new M3LanguageCorpusManifest.Artifact(first.plane(), first.languageTag(),
                first.corpusId(), first.tokenKind(), first.tokenizerVersion(),
                first.normalizationVersion(), first.generation(), first.coordinateFingerprint(),
                first.dictionarySha256(), first.outputSha256(), first.source(),
                first.attribution(), first.rightsEvidence(), first.order(), first.period());
        if (!first.equals(second)) throw new AssertionError("copy of an artifact");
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
