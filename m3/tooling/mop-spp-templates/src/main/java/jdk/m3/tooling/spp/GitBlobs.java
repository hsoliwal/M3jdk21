// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;

/**
 * Read-only blob access through {@code git --git-dir=<dir> cat-file}/{@code show} (no checkout needed).
 *
 * @param gitDir repository directory (bare or {@code .git})
 * @param ref revision
 */
public record GitBlobs(String gitDir, String ref) {
  /**
   * Bytes of {@code ref:path}.
   *
   * @param path repository path
   * @return blob bytes, or empty when the path does not exist at {@code ref}
   */
  public Optional<byte[]> read(String path) {
    if (run(List.of("cat-file", "-e", ref + ":" + path)).exit() != 0) {
      return Optional.empty();
    }
    Out o = run(List.of("show", ref + ":" + path));
    if (o.exit() != 0) {
      throw new UncheckedIOException(new IOException("git show " + ref + ":" + path + " exit " + o.exit()));
    }
    return Optional.of(o.bytes());
  }

  /**
   * Bytes of {@code ref:path}; the path must exist.
   *
   * @param path repository path
   * @return blob bytes
   */
  public byte[] require(String path) {
    return read(path).orElseThrow(() -> new UncheckedIOException(new IOException("missing " + ref + ":" + path)));
  }

  /**
   * Resolves {@code ref} to a commit id.
   *
   * @return full object id
   */
  public String commit() {
    return new String(run(List.of("rev-parse", ref + "^{commit}")).bytes(), java.nio.charset.StandardCharsets.UTF_8)
        .strip();
  }

  private record Out(int exit, byte[] bytes) {
  }

  private Out run(List<String> args) {
    List<String> cmd = new java.util.ArrayList<>(List.of("git", "--git-dir=" + gitDir));
    cmd.addAll(args);
    try {
      Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start();
      byte[] b = p.getInputStream().readAllBytes();
      return new Out(p.waitFor(), b);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new UncheckedIOException(new IOException(e));
    }
  }
}
