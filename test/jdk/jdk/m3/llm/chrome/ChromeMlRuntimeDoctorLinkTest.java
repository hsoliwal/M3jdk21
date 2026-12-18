// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The runtime doctor refuses a configuration or an asset through a symbolic link or a
 *          Windows junction
 * @modules jdk.m3.llm
 * @run main ChromeMlRuntimeDoctorLinkTest
 */

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Properties;

import jdk.m3.llm.chrome.ChromeMlRuntimeDoctor;

public class ChromeMlRuntimeDoctorLinkTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory(Path.of("").toAbsolutePath(), "doctor").toRealPath();
        Path real = Files.createDirectory(root.resolve("real"));
        Properties assets = new Properties();
        assets.setProperty("workingDirectory", real.toString());
        for (String name : new String[] {"runner", "chromeMlDll", "dawnDll", "weights"}) {
            Path file = Files.writeString(real.resolve(name + ".bin"), name);
            assets.setProperty(name, file.toString());
            assets.setProperty(name + ".sha256", sha256(name));
        }
        String report = audit(write(real.resolve("doctor.properties"), assets));
        if (!report.contains("assetState=BYTES_MATCH_ONLY")) {
            throw new AssertionError("plain configuration not audited: " + report);
        }
        Path link = link(root.resolve("linked"), real);
        try {
            refused(link.resolve("doctor.properties"));
            assets.setProperty("weights", link.resolve("weights.bin").toString());
            refused(write(real.resolve("linked-weights.properties"), assets));
        } finally {
            Files.delete(link);
        }
    }

    private static String audit(Path config) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            ChromeMlRuntimeDoctor.run(new String[] {"audit", config.toString()}, output);
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    private static void refused(Path config) throws Exception {
        try {
            throw new AssertionError(config + " was audited: " + audit(config));
        } catch (IOException expected) {
            if (!"SYMLINK_NOT_ALLOWED".equals(expected.getMessage())) {
                throw expected;
            }
        }
    }

    private static Path write(Path file, Properties properties) throws IOException {
        try (OutputStream out = Files.newOutputStream(file)) {
            properties.store(out, null);
        }
        return file;
    }

    private static String sha256(String text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8)));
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
