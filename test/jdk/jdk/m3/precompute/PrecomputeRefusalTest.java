/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary Damaged manifests, refused facets and very large sizes are handled as documented, and
 *          text with an unpaired surrogate has its own fingerprint
 * @modules java.base/jdk.m3.precompute
 * @run main PrecomputeRefusalTest
 */

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.m3.precompute.IndexPrecomputeCandidate;
import jdk.m3.precompute.IndexPrecomputeCapability;
import jdk.m3.precompute.IndexPrecomputeFacet;
import jdk.m3.precompute.IndexPrecomputeManifest;
import jdk.m3.precompute.IndexPrecomputePlan;
import jdk.m3.precompute.IndexPrecomputePlanner;
import jdk.m3.precompute.IndexPrecomputeSnapshotBuilder;
import jdk.m3.precompute.IndexPrecomputeWorkload;

public final class PrecomputeRefusalTest {
    private static final IndexPrecomputeCapability[] CAPABILITIES =
            IndexPrecomputeCapability.values();

    private PrecomputeRefusalTest() { }

    public static void main(String[] args) throws Exception {
        truncatedManifest();
        refusedFacet();
        largeSizes();
        worstScore();
        fingerprints();
    }

    /** Every record cut off after every field is refused with the documented exception. */
    private static void truncatedManifest() {
        String good = manifest("g").canonicalText();
        if (!IndexPrecomputeManifest.parseCanonical(good).canonicalText().equals(good)) {
            throw new AssertionError("round trip");
        }
        for (String line : good.split("\n")) {
            for (int end = line.length(); end > 0; end = line.lastIndexOf('\t', end - 1)) {
                String text = line.substring(0, end);
                refused(text, () -> IndexPrecomputeManifest.parseCanonical(text));
                refused(text, () -> IndexPrecomputeManifest.parseCanonical(
                        good.replace(line, text) + "x"));
            }
        }
    }

    /** A facet above the budget leaves no trace in the builder. */
    private static void refusedFacet() {
        IndexPrecomputeSnapshotBuilder builder =
                new IndexPrecomputeSnapshotBuilder("g", IndexPrecomputePlan.everything(10));
        try {
            builder.add("owner", facet(11));
            throw new AssertionError("facet above the budget was accepted");
        } catch (IllegalStateException expected) {
            // Documented by the message: byte budget exceeded.
        }
        if (!builder.capabilities().isEmpty() || !builder.ownerIds().isEmpty()) {
            throw new AssertionError("refused facet is registered");
        }
        builder.build();
        builder.add("owner", facet(10)).build();
    }

    /** A candidate which can never fit is left out, also when the sum of the sizes overflows. */
    private static void largeSizes() {
        IndexPrecomputeWorkload workload = IndexPrecomputeWorkload.builder()
                .weight(CAPABILITIES[0], 1).weight(CAPABILITIES[1], 1).buildPenalty(0).build();
        List<IndexPrecomputeCandidate> candidates = new ArrayList<>();
        for (int i = 0; i <= IndexPrecomputePlanner.EXACT_LIMIT; i++) {
            candidates.add(IndexPrecomputeCandidate.of(
                    CAPABILITIES[i], i == 1 ? Long.MAX_VALUE : 1, 0, 1));
        }
        // Two candidates: all subsets are compared. More than EXACT_LIMIT: the greedy way.
        for (var some : List.of(candidates.subList(0, 2), candidates)) {
            var chosen = new IndexPrecomputePlanner().recommend(some, 100, workload);
            Set<IndexPrecomputeCapability> capabilities = chosen.capabilities();
            if (!capabilities.contains(CAPABILITIES[0])
                    || capabilities.contains(CAPABILITIES[1])) {
                throw new AssertionError(some.size() + " candidates: " + capabilities);
            }
        }
    }

    /** The only possible subset is chosen although its score is the lowest there is. */
    private static void worstScore() {
        List<IndexPrecomputeCandidate> mandatory = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            mandatory.add(new IndexPrecomputeCandidate(
                    CAPABILITIES[i], 1, Long.MAX_VALUE, 1, Set.of(), true));
        }
        var chosen = new IndexPrecomputePlanner().recommend(mandatory, 100,
                IndexPrecomputeWorkload.builder().buildPenalty(1).build());
        if (chosen.capabilities().size() != 2) {
            throw new AssertionError(chosen.toString());
        }
    }

    private static void fingerprints() throws Exception {
        List<String> texts = List.of("?", "\ud800", "\udc00", "a\ud800", "a?", "\ud83d\ude00",
                "\u00ff", "\u00e9");
        List<String> roots = new ArrayList<>();
        for (String text : texts) {
            IndexPrecomputeManifest manifest = manifest(text);
            IndexPrecomputeManifest read =
                    IndexPrecomputeManifest.parseCanonical(manifest.canonicalText());
            if (!read.generationId().equals(text) || !read.providerIds().equals(List.of(text))) {
                throw new AssertionError("text " + texts.indexOf(text) + " is changed by a reread");
            }
            if (roots.contains(manifest.rootHash())) {
                throw new AssertionError("text " + texts.indexOf(text) + " has no own root");
            }
            roots.add(manifest.rootHash());
            byte[] canonical = manifest.canonicalText().getBytes(StandardCharsets.UTF_8);
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(canonical);
            if (!manifest.rootHash().equals(HexFormat.of().formatHex(hash))) {
                throw new AssertionError("root is not the SHA-256 of the canonical text");
            }
        }
        // Well-formed text is written as the Base64 of its UTF-8.
        if (!manifest("\u00e9\ud83d\ude00").canonicalText().contains("w6nwn5iA")) {
            throw new AssertionError("encoding of well-formed text");
        }
    }

    private static IndexPrecomputeManifest manifest(String text) {
        String root = "0".repeat(64);
        IndexPrecomputeCapability capability = CAPABILITIES[0];
        return new IndexPrecomputeManifest(text, 100, 1, true, 10, 10, 5, true,
                List.of(new IndexPrecomputeManifest.SourceDescriptor("source", root, "type")),
                List.of(new IndexPrecomputeManifest.SourceCapabilityBinding("source", capability)),
                List.of(new IndexPrecomputeManifest.CandidateDescriptor(
                        capability, 10, 1, 1, List.of(), true)),
                Map.of(capability, 1), 1, List.of(text), Set.of(capability),
                Map.of(capability, root),
                Map.of());
    }

    private static IndexPrecomputeFacet facet(long bytes) {
        return new IndexPrecomputeFacet() {
            @Override public IndexPrecomputeCapability capability() { return CAPABILITIES[0]; }
            @Override public String rootHash() { return "0".repeat(64); }
            @Override public long retainedBytes() { return bytes; }
        };
    }

    private static void refused(String what, Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError(what + " was accepted");
    }
}
