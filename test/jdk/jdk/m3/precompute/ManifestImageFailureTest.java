/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary A failed write leaves no manifest image, a thread without a context class loader can
 *          get the compiler, and sizes above a long exceed every budget
 * @modules java.base/jdk.m3.precompute
 * @run main ManifestImageFailureTest
 */

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.m3.precompute.IndexPrecomputeCapability;
import jdk.m3.precompute.IndexPrecomputeFacet;
import jdk.m3.precompute.IndexPrecomputeManifest;
import jdk.m3.precompute.IndexPrecomputeManifestImage;
import jdk.m3.precompute.IndexPrecomputeMultipassCompiler;
import jdk.m3.precompute.IndexPrecomputePlan;
import jdk.m3.precompute.IndexPrecomputeSnapshotBuilder;

public final class ManifestImageFailureTest {
    private static final IndexPrecomputeCapability CAPABILITY =
            IndexPrecomputeCapability.TUPLE_ID;

    private ManifestImageFailureTest() { }

    public static void main(String[] args) throws Exception {
        contextClassLoader();
        interruptedWrite();
        sizesAboveLong();
    }

    private static void contextClassLoader() {
        Thread thread = Thread.currentThread();
        ClassLoader loader = thread.getContextClassLoader();
        thread.setContextClassLoader(null);
        try {
            IndexPrecomputeMultipassCompiler.system();
        } finally {
            thread.setContextClassLoader(loader);
        }
    }

    /** An interrupted thread can create a file, but its channel is closed at the first write. */
    private static void interruptedWrite() throws IOException {
        IndexPrecomputeManifest manifest = manifest();
        Path image = Path.of("manifest.image");
        Thread.currentThread().interrupt();
        try {
            IndexPrecomputeManifestImage.writeCreateOnly(manifest, image);
            throw new AssertionError("written by an interrupted thread");
        } catch (IOException expected) {
            if (!Thread.interrupted()) throw new AssertionError("interrupt status lost");
        }
        if (Files.exists(image)) throw new AssertionError("incomplete image " + Files.size(image));
        IndexPrecomputeManifestImage.writeCreateOnly(manifest, image);
        long size = Files.size(image);
        try {
            IndexPrecomputeManifestImage.writeCreateOnly(manifest, image);
            throw new AssertionError("image written twice");
        } catch (IOException expected) {
            if (Files.size(image) != size) throw new AssertionError("existing image changed");
        }
    }

    /** The sum of two sizes is above the largest long, also above a budget of that size. */
    private static void sizesAboveLong() {
        var builder = new IndexPrecomputeSnapshotBuilder("g",
                IndexPrecomputePlan.everything(Long.MAX_VALUE));
        exceeds(builder, Map.of("a", Long.MAX_VALUE, "b", 1L));
        exceeds(builder, Map.of("a", Long.MAX_VALUE, "b", Long.MAX_VALUE, "c", Long.MAX_VALUE));
        builder.add("first", facet(Map.of("a", 2L)));
        exceeds(builder, Map.of("b", Long.MAX_VALUE - 1));
        builder.add("second", facet(Map.of("b", Long.MAX_VALUE - 2)));
        if (builder.retainedBytes() != Long.MAX_VALUE) {
            throw new AssertionError("retained " + builder.retainedBytes());
        }
    }

    private static void exceeds(IndexPrecomputeSnapshotBuilder builder, Map<String, Long> claims) {
        long before = builder.retainedBytes();
        try {
            builder.add("refused", facet(claims));
        } catch (IllegalStateException expected) {
            if (builder.retainedBytes() != before) throw new AssertionError("refused but counted");
            return;
        }
        throw new AssertionError("accepted " + claims);
    }

    private static IndexPrecomputeFacet facet(Map<String, Long> claims) {
        return new IndexPrecomputeFacet() {
            @Override public IndexPrecomputeCapability capability() { return CAPABILITY; }
            @Override public String rootHash() { return "0".repeat(64); }
            @Override public long retainedBytes() { return 1; }
            @Override public Map<String, Long> storageClaims() { return claims; }
        };
    }

    private static IndexPrecomputeManifest manifest() {
        String root = "0".repeat(64);
        return new IndexPrecomputeManifest("g", 100, 1, true, 10, 10, 5, true,
                List.of(new IndexPrecomputeManifest.SourceDescriptor("source", root, "type")),
                List.of(new IndexPrecomputeManifest.SourceCapabilityBinding("source", CAPABILITY)),
                List.of(new IndexPrecomputeManifest.CandidateDescriptor(
                        CAPABILITY, 10, 1, 1, List.of(), true)),
                Map.of(CAPABILITY, 1), 1, List.of("provider"), Set.of(CAPABILITY),
                Map.of(CAPABILITY, root), Map.of());
    }
}
