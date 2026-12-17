// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A source read through a symbolic link or a Windows junction is refused
 * @modules jdk.m3.llm
 * @run main AiXSourceSnapshotLinkTest
 */

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import jdk.m3.llm.chrome.aix.AiXSourceSnapshot;

public class AiXSourceSnapshotLinkTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory(Path.of("").toAbsolutePath(), "aix").toRealPath();
        Path real = Files.createDirectory(root.resolve("real"));
        Files.writeString(real.resolve("source.txt"), "text");
        if (!AiXSourceSnapshot.read(real.resolve("source.txt")).text().equals("text")) {
            throw new AssertionError("plain source not read");
        }
        Path link = link(root.resolve("linked"), real);
        try {
            AiXSourceSnapshot.read(link.resolve("source.txt"));
            throw new AssertionError("source through " + link + " was accepted");
        } catch (IOException expected) {
            if (!"SOURCE_SYMLINK_FORBIDDEN".equals(expected.getMessage())) {
                throw expected;
            }
        } finally {
            Files.delete(link);
        }
    }

    /** A junction on Windows, which is no symbolic link, and a symbolic link elsewhere. */
    static Path link(Path link, Path target) throws Exception {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            return Files.createSymbolicLink(link, target);
        }
        Process mklink = new ProcessBuilder("cmd", "/c", "mklink", "/J",
                link.toString(), target.toString()).redirectErrorStream(true).start();
        String output = new String(mklink.getInputStream().readAllBytes());
        if (mklink.waitFor() != 0 || !Files.isDirectory(link) || Files.isSymbolicLink(link)) {
            throw new AssertionError("no junction: " + output);
        }
        return link;
    }
}
