// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A path of a checkout through a symbolic link or a Windows junction is refused
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main ToolFilesLinkTest
 */

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import jdk.internal.m3.paradigm.context.ToolFiles;

public class ToolFilesLinkTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory(Path.of("").toAbsolutePath(), "checkout")
                .toRealPath();
        Path real = Files.createDirectory(root.resolve("real"));
        Files.writeString(real.resolve("a.txt"), "a");
        Path file = ToolFiles.resolve(root, "real/a.txt");
        if (!"a".equals(new String(ToolFiles.read(file, 16), StandardCharsets.UTF_8))) {
            throw new AssertionError("plain path not read: " + file);
        }
        Path link = link(root.resolve("linked"), real);
        try {
            ToolFiles.resolve(root, "linked/a.txt");
            throw new AssertionError("path through " + link + " was accepted");
        } catch (IOException expected) {
            System.out.println("refused: " + expected.getMessage());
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
