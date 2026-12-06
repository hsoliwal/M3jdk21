// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.smartbuild;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class SmartBuildReceiverTest {
  @TempDir Path temp;

  @Test void verifiedJarBuildsAnExactNoShellCommand() throws Exception {
    Path root = Files.createDirectory(temp.resolve("jdk"));
    Path module = Files.createDirectories(root.resolve("m3/file"));
    Files.writeString(module.resolve("pom.xml"), "<project/>");
    Path jar = temp.resolve("smart-build.jar");
    Files.writeString(jar, "reviewed-java21-build-tool");
    Path modules = temp.resolve("reactor.txt");
    Files.writeString(modules, ".\n");
    SmartBuildReceiver.Request input = new SmartBuildReceiver.Request(
        root, jar, hash(jar), "a".repeat(40), temp.resolve("evidence"), "m3/file",
        "mvn", modules, null, "http://127.0.0.1:11435", false);
    List<String> command = SmartBuildReceiver.command(input);
    assertTrue(command.contains("--maven-project"));
    assertTrue(command.contains("m3/file"));
    assertTrue(command.contains("--active-modules"));
    assertTrue(command.contains("--chrome-llm-origin"));
    assertFalse(command.contains("--run"));
    assertFalse(command.contains("-c"));
  }

  @Test void hashAndJdkScopeFailClosed() throws Exception {
    Path root = Files.createDirectory(temp.resolve("jdk"));
    Path m3 = Files.createDirectories(root.resolve("m3"));
    Files.writeString(m3.resolve("pom.xml"), "<project/>");
    Path jar = temp.resolve("smart-build.jar");
    Files.writeString(jar, "the-file");
    SmartBuildReceiver.Request candidate = new SmartBuildReceiver.Request(
        root, jar, "0".repeat(64), "a".repeat(40), temp.resolve("outside"),
        "m3", "mvn", null, null, null, true);
    assertThrows(java.io.IOException.class, () -> SmartBuildReceiver.command(candidate));
    assertThrows(IllegalArgumentException.class, () -> new SmartBuildReceiver.Request(
        root, jar, hash(jar), "a".repeat(40), temp.resolve("outside"),
        "src/hotspot", "mvn", null, null, null, true));
    assertThrows(IllegalArgumentException.class, () -> new SmartBuildReceiver.Request(
        root, jar, hash(jar), "a".repeat(40), root.resolve("m3/out"),
        "m3", "mvn", null, null, null, true));
    assertThrows(IllegalArgumentException.class, () -> new SmartBuildReceiver.Request(
        root, jar, hash(jar), "a".repeat(40), temp.resolve("outside"),
        "m3", "mvn", null, "http://remote.example/cache", null, true));
  }

  @Test void optionalCacheAndMavenExecutableRemainExplicit() throws Exception {
    Path root = Files.createDirectory(temp.resolve("jdk"));
    Path m3 = Files.createDirectories(root.resolve("m3"));
    Files.writeString(m3.resolve("pom.xml"), "<project/>");
    Path jar = temp.resolve("smart-build.jar");
    Files.writeString(jar, "correct-jar-bytes");
    SmartBuildReceiver.Request request = new SmartBuildReceiver.Request(
        root, jar, hash(jar), "b".repeat(40), temp.resolve("outside"), "m3",
        "mvn", null, "https://cache.example.invalid/reviewed", null, true);
    List<String> args = SmartBuildReceiver.command(request);
    assertTrue(args.stream().filter("--remote-cache-url"::equals).count() == 1);
    assertEquals("https://cache.example.invalid/reviewed",
        args.get(args.indexOf("--remote-cache-url") + 1));
    assertEquals("--run", args.getLast());
  }

  @Test void defaultMainClassIsTheCanonicalSynexiaCli() throws Exception {
    Path root = Files.createDirectory(temp.resolve("jdk"));
    Path m3 = Files.createDirectories(root.resolve("m3"));
    Files.writeString(m3.resolve("pom.xml"), "<project/>");
    Path jar = temp.resolve("smart-build.jar");
    Files.writeString(jar, "canonical-cli-jar");
    List<String> args = SmartBuildReceiver.command(new SmartBuildReceiver.Request(
        root, jar, hash(jar), "c".repeat(40), temp.resolve("outside"), "m3",
        "mvn", null, null, null, false));
    assertEquals("com.synexia.build.inventory.RepositorySmartBuildCli",
        SmartBuildReceiver.DEFAULT_MAIN_CLASS);
    assertEquals(SmartBuildReceiver.DEFAULT_MAIN_CLASS, args.get(args.indexOf("-cp") + 2));
    assertEquals("--root", args.get(args.indexOf("-cp") + 3));
    assertFalse(args.contains("jdk.internal.m3.build.inventory.RepositorySmartBuildCli"));
    assertFalse(args.contains("--chrome-token-env"));
    assertFalse(args.contains("--chrome-deadline-seconds"));
  }

  @Test void explicitMainAndChromeOptionsAreValidatedAndForwarded() throws Exception {
    Path root = Files.createDirectory(temp.resolve("jdk"));
    Path module = Files.createDirectories(root.resolve("m3/file"));
    Files.writeString(module.resolve("pom.xml"), "<project/>");
    Path jar = temp.resolve("smart-build.jar");
    Files.writeString(jar, "override-jar");
    String sha = hash(jar);
    String[] flags = {"--jdk-root", root.toString(), "--smartbuild-jar", jar.toString(),
        "--jar-sha256", sha, "--baseline", "d".repeat(40),
        "--evidence", temp.resolve("outside").toString(), "--project", "m3/file",
        "--maven-executable", "mvn", "--chrome-origin", "http://127.0.0.1:11435",
        "--smartbuild-main", "org.example.smart.Cli", "--chrome-token-env", "CHROME_TOKEN",
        "--chrome-deadline-seconds", "300", "--run"};
    List<String> args = SmartBuildReceiver.command(SmartBuildReceiver.request(flags));
    assertEquals("org.example.smart.Cli", args.get(args.indexOf("-cp") + 2));
    assertEquals("CHROME_TOKEN", args.get(args.indexOf("--chrome-token-env") + 1));
    assertEquals("300", args.get(args.indexOf("--chrome-deadline-seconds") + 1));
    assertTrue(args.indexOf("--chrome-llm-origin") < args.indexOf("--chrome-token-env"));
    assertEquals("--run", args.getLast());
    for (String main : List.of("Cli", "-Dx=y", "org.example..Cli", "org.example.Cli;x",
        "org example.Cli", ".org.Cli", "org.Cli.")) {
      assertThrows(IllegalArgumentException.class, () -> new SmartBuildReceiver.Request(
          root, jar, sha, "d".repeat(40), temp.resolve("outside"), "m3/file", "mvn",
          null, null, null, false, main, null, null), main);
    }
    assertThrows(IllegalArgumentException.class, () -> new SmartBuildReceiver.Request(
        root, jar, sha, "d".repeat(40), temp.resolve("outside"), "m3/file", "mvn",
        null, null, null, false, null, "CHROME_TOKEN", null));
    assertThrows(IllegalArgumentException.class, () -> new SmartBuildReceiver.Request(
        root, jar, sha, "d".repeat(40), temp.resolve("outside"), "m3/file", "mvn",
        null, null, null, false, null, null, 60));
    for (Integer bad : List.of(0, -1, SmartBuildReceiver.MAX_CHROME_DEADLINE_SECONDS + 1)) {
      assertThrows(IllegalArgumentException.class, () -> new SmartBuildReceiver.Request(
          root, jar, sha, "d".repeat(40), temp.resolve("outside"), "m3/file", "mvn",
          null, null, "http://127.0.0.1:11435", false, null, null, bad));
    }
    for (String env : List.of("lower", "X", "1ABC", "A-B")) {
      assertThrows(IllegalArgumentException.class, () -> new SmartBuildReceiver.Request(
          root, jar, sha, "d".repeat(40), temp.resolve("outside"), "m3/file", "mvn",
          null, null, "http://127.0.0.1:11435", false, null, env, null));
    }
    String[] badDeadline = flags.clone();
    badDeadline[java.util.Arrays.asList(flags).indexOf("300")] = "030";
    assertThrows(IllegalArgumentException.class, () -> SmartBuildReceiver.request(badDeadline));
  }

  private static String hash(Path path) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
        .digest(Files.readAllBytes(path)));
  }
}
