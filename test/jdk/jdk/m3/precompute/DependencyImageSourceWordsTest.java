// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A dependency image keeps one owner word per 64 sources, rounded up, for each
 *          capability, and finds the owners of a capability in every word
 * @modules java.base/jdk.m3.precompute
 * @run main DependencyImageSourceWordsTest
 */

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import jdk.m3.precompute.IndexPrecomputeCapability;
import jdk.m3.precompute.IndexPrecomputeDependencyImage;
import jdk.m3.precompute.IndexPrecomputeManifest;
import jdk.m3.precompute.IndexPrecomputeManifest.SourceCapabilityBinding;
import jdk.m3.precompute.IndexPrecomputeManifest.SourceDescriptor;

/**
 * The word count (sources + 63) / 64 wrapped for more than 2^31 - 64 sources, which needs over
 * 2^31 source descriptors and is not built here; this test checks the count at the word bounds
 * of small manifests. Every check runs; the failures are reported together at the end.
 */
public class DependencyImageSourceWordsTest {
    private static final int CAPABILITIES = IndexPrecomputeCapability.values().length;
    private static final IndexPrecomputeCapability SHARED = IndexPrecomputeCapability.PROVENANCE;
    private static final IndexPrecomputeCapability LAST = IndexPrecomputeCapability.JAVA_HASH;
    private static final List<String> FAILURES = new ArrayList<>();
    private static int checks;

    public static void main(String[] args) {
        for (int n : new int[] {1, 2, 63, 64, 65, 127, 128, 129, 200}) {
            image(n);
        }
        System.out.println(checks + " checks, " + FAILURES.size() + " failed");
        if (!FAILURES.isEmpty()) {
            throw new AssertionError(FAILURES.size() + " of " + checks + " checks failed:\n"
                    + String.join("\n", FAILURES));
        }
    }

    /** n sources; the first and the last own SHARED, the last alone owns LAST. */
    private static void image(int n) {
        List<SourceDescriptor> sources = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            sources.add(new SourceDescriptor(id(i), root(i), "type"));
        }
        String first = id(0);
        String last = id(n - 1);
        List<SourceCapabilityBinding> bindings = new ArrayList<>();
        bindings.add(new SourceCapabilityBinding(first, SHARED));
        if (n > 1) {
            bindings.add(new SourceCapabilityBinding(last, SHARED));
        }
        bindings.add(new SourceCapabilityBinding(last, LAST));
        IndexPrecomputeManifest manifest = new IndexPrecomputeManifest("words-" + n, 1_024, 64,
                true, 0, 0, 0, true, sources, bindings, List.of(), Map.of(), 0, List.of("p"),
                Set.of(SHARED, LAST), Map.of(), Map.of());
        IndexPrecomputeDependencyImage image = IndexPrecomputeDependencyImage.from(manifest);
        String what = n + " sources";
        same(n, image.sourceCount(), what + ": source count");
        int words = (n + 63) / 64;
        int capabilityWords = (CAPABILITIES + 63) / 64;
        long bytes = 8L * (CAPABILITIES * words + 2L * CAPABILITIES * capabilityWords);
        same(bytes, image.retainedPrimitiveBytes(), what + ": retained bytes, " + words
                + " owner words per capability");
        // with one source the first is the last and owns both
        same(n == 1 ? Set.of(first) : Set.of(first, last), image.sourcesFor(SHARED),
                what + ": owners of " + SHARED);
        same(Set.of(last), image.sourcesFor(LAST), what + ": owners of " + LAST);
        same(Set.of(LAST, SHARED), image.invalidatedBySourceRoots(changed(image, last)),
                what + ": a new root of the last source");
        same(n == 1 ? Set.of(LAST, SHARED) : Set.of(SHARED),
                image.invalidatedBySourceRoots(changed(image, first)),
                what + ": a new root of the first source");
        same(Set.of(), image.invalidatedBySourceRoots(image.sourceRoots()),
                what + ": the sealed roots");
    }

    private static Map<String, String> changed(IndexPrecomputeDependencyImage image, String id) {
        Map<String, String> roots = new HashMap<>(image.sourceRoots());
        roots.put(id, "f".repeat(64));
        return roots;
    }

    private static String id(int i) {
        return String.format("source-%04d", i);
    }

    private static String root(int i) {
        return String.format("%064x", i + 1);
    }

    private static void same(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            FAILURES.add(what + ": expected " + expected + " but was " + actual);
        }
    }
}
