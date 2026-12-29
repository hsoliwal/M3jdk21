// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary An artifact is named by its content and copies its payload
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.db:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED ArtifactTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.db.ArtifactTest
 */

package jdk.m3.db;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

final class ArtifactTest {
    @Test
    void createIsContentAddressedAndDefensivelyCopiesPayload() {
        byte[] input = "atom-index".getBytes(StandardCharsets.UTF_8);
        Artifact artifact =
                Artifact.create("semantic-nodes", "m3.semantic-index", 1, input);

        input[0] = 0;
        byte[] first = artifact.payload();
        byte[] second = artifact.payload();

        assertArrayEquals("atom-index".getBytes(StandardCharsets.UTF_8), first);
        assertArrayEquals(first, second);
        assertNotSame(first, second);
        assertEquals(10L, artifact.payloadLength());
        assertEquals(64, artifact.contentSha256().length());
    }

    @Test
    void rejectsInvalidMetadataAndContentDrift() {
        byte[] payload = {1, 2, 3};

        assertThrows(
                IllegalArgumentException.class,
                () -> Artifact.create("", "kind", 1, payload));
        assertThrows(
                IllegalArgumentException.class,
                () -> Artifact.create("name", "", 1, payload));
        assertThrows(
                IllegalArgumentException.class,
                () -> Artifact.create("name", "kind", 0, payload));
        assertThrows(
                IllegalArgumentException.class,
                () -> new Artifact(
                        "name",
                        "kind",
                        1,
                        "0".repeat(64),
                        payload));
        assertThrows(
                IllegalArgumentException.class,
                () -> new Artifact(
                        "name",
                        "kind",
                        1,
                        "not-a-sha",
                        payload));
    }
}
