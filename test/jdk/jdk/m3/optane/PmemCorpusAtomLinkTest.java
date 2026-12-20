// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A source atom is not read through a symbolic link or a Windows junction
 * @comment An empty source is read without the native mapping, so this runs on every host
 * @modules jdk.m3.io/jdk.m3.optane:+open
 * @run main PmemCorpusAtomLinkTest
 */

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

public class PmemCorpusAtomLinkTest {
    public static void main(String[] args) throws Exception {
        Method read = Class.forName("jdk.m3.optane.PmemCorpusAtom").getDeclaredMethod("read",
                Path.class, String.class, long.class, String.class, long.class, int.class);
        read.setAccessible(true);
        String empty = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(new byte[0]));
        Path root = Files.createTempDirectory(Path.of("").toAbsolutePath(), "atom").toRealPath();
        Path real = Files.createDirectory(root.resolve("real"));
        Files.createFile(real.resolve("empty.java"));
        read.invoke(null, root, "real/empty.java", 0L, empty, 0L, 0);
        Path link = link(root.resolve("linked"), real);
        try {
            refused(read, root, "linked/empty.java", empty);
            refused(read, link, "empty.java", empty);
        } finally {
            Files.delete(link);
        }
    }

    private static void refused(Method read, Path root, String relative, String sha256)
            throws Exception {
        try {
            read.invoke(null, root, relative, 0L, sha256, 0L, 0);
            throw new AssertionError(relative + " in " + root + " was read");
        } catch (InvocationTargetException thrown) {
            if (!(thrown.getCause() instanceof IOException refused)
                    || !"symlink path refused".equals(refused.getMessage())) {
                throw thrown;
            }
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
