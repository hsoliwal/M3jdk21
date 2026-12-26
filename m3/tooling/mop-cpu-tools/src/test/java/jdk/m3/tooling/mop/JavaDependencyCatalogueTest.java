// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Source import catalogue and reverse impact closure remain deterministic and explain their evidence. */
class JavaDependencyCatalogueTest {
    @Test
    void catalogsExplicitWildcardAndSamePackageDependents(@TempDir Path root) throws IOException {
        write(root, "src/p/core/ProgressMonitors.java", "package p.core; class ProgressMonitors {}\n");
        write(root, "src/p/core/Peer.java", "package p.core; class Peer { ProgressMonitors monitor; }\n");
        write(root, "src/p/seq/Explicit.java", "package p.seq; import p.core.ProgressMonitors; "
                + "class Explicit { ProgressMonitors monitor; }\n");
        write(root, "src/p/seq/Wildcard.java", "package p.seq; import p.core.*; "
                + "class Wildcard { ProgressMonitors monitor; }\n");
        write(root, "src/p/seq/StaticUse.java", "package p.seq; "
                + "import static p.core.ProgressMonitors.noop; "
                + "class StaticUse { Object value() { return noop(); } }\n");
        write(root, "src/p/seq/Qualified.java", "package p.seq; "
                + "class Qualified { Object value = p.core.ProgressMonitors.class; }\n");
        write(root, "src/p/seq/External.java", "package p.seq; import java.util.Objects; "
                + "class External { Objects value; }\n");

        List<String> manifest = SourceManifest.files(root, "src", Set.of("java"));
        JavaDependencyCatalogue.Result result = JavaDependencyCatalogue.scan(root, manifest);

        assertEquals(7, result.sourceTypes().size());
        assertTrue(result.dependencies().stream().anyMatch(edge -> edge.source().equals("src/p/seq/Explicit.java")
                && edge.target().equals("src/p/core/ProgressMonitors.java")
                && edge.evidence().equals("explicit-import")));
        assertTrue(result.dependencies().stream().anyMatch(edge -> edge.source().equals("src/p/seq/Wildcard.java")
                && edge.target().equals("src/p/core/ProgressMonitors.java")
                && edge.evidence().equals("wildcard-import-name-match")));
        assertTrue(result.dependencies().stream().anyMatch(edge -> edge.source().equals("src/p/core/Peer.java")
                && edge.target().equals("src/p/core/ProgressMonitors.java")
                && edge.evidence().equals("same-package-name-match")));
        assertTrue(result.dependencies().stream().anyMatch(edge -> edge.source().equals("src/p/seq/StaticUse.java")
                && edge.target().equals("src/p/core/ProgressMonitors.java")
                && edge.evidence().equals("static-import-owner")));
        assertTrue(result.dependencies().stream().anyMatch(edge -> edge.source().equals("src/p/seq/Qualified.java")
                && edge.target().equals("src/p/core/ProgressMonitors.java")
                && edge.evidence().equals("fully-qualified-name-use")));
        assertTrue(result.imports().stream().anyMatch(item -> item.importName().equals("p.core.*")
                && item.status().equals("SOURCE_PACKAGE_MATCH")));
        assertEquals(List.of("src/p/core/Peer.java", "src/p/seq/Explicit.java", "src/p/seq/Qualified.java",
                "src/p/seq/StaticUse.java", "src/p/seq/Wildcard.java"),
                result.affectedDependents(Set.of("src/p/core/ProgressMonitors.java")).stream()
                        .filter(item -> item.distance() == 1).map(JavaDependencyCatalogue.Impact::source).toList());
        assertTrue(result.imports().stream().anyMatch(item -> item.importName().equals("java.util.Objects")
                && item.status().equals("EXTERNAL_OR_UNRESOLVED")));
        assertEquals(7, result.sourceHashes().size());
        long sourceBytes = 0;
        for (String relative : manifest) sourceBytes += Files.size(root.resolve(relative));
        assertEquals(sourceBytes, result.fingerprintBytes());
        assertEquals(sourceBytes, result.parserBytes());
        assertEquals(sourceBytes, result.validationBytes());
        assertEquals(sourceBytes * 3, result.bytesProcessed());
    }

    @Test
    void impactClosureReportsTransitiveDistance(@TempDir Path root) throws IOException {
        write(root, "src/p/A.java", "package p; class A {}\n");
        write(root, "src/p/B.java", "package p; import p.A; class B { A value; }\n");
        write(root, "src/p/C.java", "package p; import p.B; class C { B value; }\n");

        JavaDependencyCatalogue.Result result = JavaDependencyCatalogue.scan(root,
                SourceManifest.files(root, "src", Set.of("java")));

        assertEquals(List.of("src/p/B.java", "src/p/C.java"),
                result.affectedDependents(Set.of("src/p/A.java")).stream()
                        .filter(item -> item.distance() > 0).map(JavaDependencyCatalogue.Impact::source).toList());
        assertEquals(2, result.affectedDependents(Set.of("src/p/A.java")).get(2).distance());
    }

    @Test
    void rejectsManifestPathsOutsideTheDeclaredRoot(@TempDir Path temp) throws IOException {
        Path root = temp.resolve("corpus");
        write(root, "src/p/Safe.java", "package p; class Safe {}\\n");

        assertThrows(IllegalArgumentException.class,
                () -> SourceManifest.resolveSource(root, "../outside/Secret.java"));
        assertThrows(IllegalArgumentException.class,
                () -> JavaDependencyCatalogue.scan(root, List.of("../outside/Secret.java")));
        assertThrows(IllegalArgumentException.class,
                () -> SourceManifest.resolveSource(root, "C:/outside/Secret.java"));
        assertThrows(IllegalArgumentException.class,
                () -> SourceManifest.resolveSource(root, "C:outside/Secret.java"));
        assertThrows(IllegalArgumentException.class,
                () -> SourceManifest.resolveSource(root, "\\\\server\\share\\Secret.java"));
    }

    @Test
    void excludesAndRejectsSymbolicFilesAndDirectories(@TempDir Path temp) throws IOException {
        Path root = temp.resolve("corpus");
        write(root, "src/p/Visible.java", "package p; class Visible {}\\n");
        Path outside = temp.resolve("outside");
        write(outside, "Secret.java", "package p; class Secret {}\\n");
        Path linkedFile = root.resolve("src/p/Linked.java");
        Path linkedDirectory = root.resolve("src/linked-directory");
        try {
            Files.createSymbolicLink(linkedFile, outside.resolve("Secret.java"));
            Files.createSymbolicLink(linkedDirectory, outside);
        } catch (IOException | UnsupportedOperationException | SecurityException unavailable) {
            Assumptions.assumeTrue(false, "symbolic links are unavailable in this environment");
        }

        assertEquals(List.of("src/p/Visible.java"), SourceManifest.files(root, "src", Set.of("java")));
        assertThrows(IllegalArgumentException.class, () -> SourceManifest.resolveSource(root, "src/p/Linked.java"));
        assertThrows(IllegalArgumentException.class,
                () -> SourceManifest.resolveSource(root, "src/linked-directory/Secret.java"));
        assertThrows(IllegalArgumentException.class,
                () -> JavaDependencyCatalogue.scan(root, List.of("src/p/Linked.java")));
    }

    private static void write(Path root, String relative, String contents) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, contents);
    }
}
