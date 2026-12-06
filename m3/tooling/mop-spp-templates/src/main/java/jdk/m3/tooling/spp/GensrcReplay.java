// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.spp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Applies a Gensrc proposal patch to a scratch tree and replays every {@code SetupM3SppGen} call of
 * the applied {@code Gensrc.gmk} files with the real Spp (Java port of lane 5 {@code gmk_crosscheck.py}).
 *
 * <p>GNU make is not executed: the {@code M3SppTypeTable} blocks and the recipe's {@code TOOL_SPP}
 * argument list are parsed and rebuilt per call. A CR before LF in a make file is ignored when parsing.
 * Both hosts are replayed: LF host ({@code line.separator=\n}) and the Windows recipe (native CRLF run,
 * then {@code tr -d '\r'}). Each output is compared with the checked-in file the patch deletes.
 */
public final class GensrcReplay {
  private static final Pattern STAGED =
      Pattern.compile("(?m)^diff --git a/(\\S+) b/\\S+\\n(new file mode|deleted file mode|---)");
  private static final Pattern TYPE_BLOCK = Pattern.compile("(?s)ifeq \\(\\$2, (\\w+)\\)\\n(.*?)\\n  endif");
  private static final Pattern TYPE_VAR = Pattern.compile("\\$1_(\\w+) := (.*)");
  private static final Pattern RECIPE = Pattern.compile("(?s)\\$\\(TOOL_SPP\\) (.*?)\\$\\(strip \\$5\\)");
  private static final Pattern CALL = Pattern.compile(
      "\\$\\(eval \\$\\(call SetupM3SppGen,([^,]+),([^,]+),([^,]+),([^,]+),([^)]*)\\)\\)");

  /**
   * Replay of one call.
   *
   * @param module module
   * @param rule rule name
   * @param template template, module-root relative
   * @param out generated class, module-root relative
   * @param type primitive type
   * @param args Spp arguments rebuilt from the recipe
   * @param handwrittenLeft true when the hand-written copy still exists in the applied tree
   * @param existingSha checked-in sha256
   * @param lfSha LF host sha256
   * @param winSha Windows recipe sha256
   * @param lfIdentical LF host identity
   * @param winIdentical Windows recipe identity
   */
  public record Call(String module, String rule, String template, String out, String type, List<String> args,
      boolean handwrittenLeft, String existingSha, String lfSha, String winSha, boolean lfIdentical,
      boolean winIdentical) {
  }

  private GensrcReplay() {
  }

  /**
   * Writes into {@code tree} every file the patch modifies or deletes, from the base.
   *
   * @param patch patch text
   * @param base base bytes by repository path
   * @param tree scratch tree root
   * @return staged repository paths
   * @throws IOException on I/O failure
   */
  public static List<String> stage(String patch, Function<String, byte[]> base, Path tree) throws IOException {
    List<String> staged = new ArrayList<>();
    Matcher m = STAGED.matcher(patch);
    while (m.find()) {
      if (!m.group(2).equals("new file mode")) {
        Path dst = tree.resolve(m.group(1));
        Files.createDirectories(dst.getParent());
        Files.write(dst, base.apply(m.group(1)));
        staged.add(m.group(1));
      }
    }
    return staged;
  }

  /**
   * {@code git apply --check -v} then {@code git apply -v} in {@code tree} (LF, no autocrlf).
   *
   * @param tree scratch tree
   * @param patchFile patch file
   * @param log receives command output
   * @return true when both commands exit 0
   * @throws IOException on I/O failure
   */
  public static boolean gitApply(Path tree, Path patchFile, StringBuilder log) throws IOException {
    for (String mode : List.of("--check", "")) {
      List<String> cmd = new ArrayList<>(List.of("git", "-c", "core.autocrlf=false", "-c", "core.eol=lf", "apply"));
      if (!mode.isEmpty()) {
        cmd.add(mode);
      }
      cmd.addAll(List.of("-v", patchFile.toString()));
      Process p = new ProcessBuilder(cmd).directory(tree.toFile()).redirectErrorStream(true).start();
      String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      int rc = waitFor(p);
      log.append("[GIT] ").append(String.join(" ", cmd)).append('\n').append(out).append("[GIT] exit=").append(rc)
          .append('\n');
      if (rc != 0) {
        return false;
      }
    }
    return true;
  }

  private static int waitFor(Process p) throws IOException {
    try {
      return p.waitFor();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException(e);
    }
  }

  /**
   * Replays every call of {@code make/modules/<module>/Gensrc.gmk} in the applied tree.
   *
   * @param tree applied tree (repository layout)
   * @param srcRoot {@code src/} of the unpatched checkout (expected bytes)
   * @param outDir replay output directory ({@code lf/} and {@code win/} below it)
   * @param modules modules to replay
   * @param spp Spp runner
   * @param log receives Spp log records
   * @return replayed calls
   * @throws IOException on I/O failure
   */
  public static List<Call> replay(Path tree, Path srcRoot, Path outDir, List<String> modules, SppRunner spp,
      List<String> log) throws IOException {
    String common = read(tree.resolve("make/common/modules/GensrcM3Spp.gmk"));
    Map<String, Map<String, String>> table = typeTable(common);
    String recipe = recipeArgs(common);
    List<String[]> found = new ArrayList<>();
    for (String mod : modules) {
      Path gp = tree.resolve("make/modules/" + mod + "/Gensrc.gmk");
      if (Files.exists(gp)) {
        Matcher c = CALL.matcher(read(gp).replace("\\\n", " "));
        while (c.find()) {
          found.add(new String[] {mod, c.group(1).strip(), c.group(2).strip(), c.group(3).strip(),
              c.group(4).strip(), c.group(5).strip()});
        }
      }
    }
    List<String> sync = java.util.Collections.synchronizedList(log);
    try {
      return found.parallelStream().map(g -> replayCall(tree, srcRoot, outDir, g, table, recipe, spp, sync)).toList();
    } catch (java.io.UncheckedIOException e) {
      throw e.getCause();
    }
  }

  private static String read(Path p) throws IOException {
    return Files.readString(p, StandardCharsets.UTF_8).replace("\r\n", "\n");
  }

  static Map<String, Map<String, String>> typeTable(String common) {
    int start = common.indexOf("define M3SppTypeTable");
    String body = common.substring(start, common.indexOf("endef", start));
    Map<String, Map<String, String>> table = new LinkedHashMap<>();
    Matcher b = TYPE_BLOCK.matcher(body);
    while (b.find()) {
      Map<String, String> vals = new LinkedHashMap<>();
      Matcher v = TYPE_VAR.matcher(b.group(2));
      while (v.find()) {
        vals.put(v.group(1), v.group(2));
      }
      vals.put("type", b.group(1));
      table.put(b.group(1), vals);
    }
    return table;
  }

  static String recipeArgs(String common) {
    Matcher m = RECIPE.matcher(common);
    if (!m.find()) {
      throw new IllegalArgumentException("no $(TOOL_SPP) recipe in GensrcM3Spp.gmk");
    }
    return m.group(1).replace("\\\n", " ");
  }

  static List<String> callArgs(String recipe, Map<String, String> t, String extra) {
    String a = recipe.replace("$$(addprefix -K, $$($1_keys))",
        String.join(" ", Arrays.stream(t.get("keys").trim().split("\\s+")).map(k -> "-K" + k).toList()));
    for (Map.Entry<String, String> e : t.entrySet()) {
      a = a.replace("$$($1_" + e.getKey() + ")", e.getValue());
    }
    a = a.replace("-nel -i$$($1_SRC) -o$$@.tmp", "");
    List<String> args = new ArrayList<>(splitWs(a));
    args.addAll(splitWs(extra));
    return args;
  }

  private static List<String> splitWs(String s) {
    return s.isBlank() ? List.of() : List.of(s.trim().split("\\s+"));
  }

  private static Call replayCall(Path tree, Path srcRoot, Path outDir, String[] c,
      Map<String, Map<String, String>> table, String recipe, SppRunner spp, List<String> log) {
    String mod = c[0];
    String[] g = Arrays.copyOfRange(c, 1, 6);
    List<String> args = callArgs(recipe, table.get(g[3]), g[4]);
    Path tsrc = tree.resolve("src/" + mod + "/share/classes/" + g[1]);
    try {
      byte[] orig = Files.readAllBytes(srcRoot.resolve(mod + "/share/classes/" + g[2]));
      byte[] lf = runHost(spp, args, tsrc, outDir.resolve("lf/" + mod + "/" + g[2]), true, log);
      byte[] win = runHost(spp, args, tsrc, outDir.resolve("win/" + mod + "/" + g[2]), false, log);
      boolean left = Files.exists(tree.resolve("src/" + mod + "/share/classes/" + g[2]));
      return new Call(mod, g[0], g[1], g[2], g[3], args, left, PyText.sha256(orig), PyText.sha256(lf),
          PyText.sha256(win), Arrays.equals(lf, orig), Arrays.equals(win, orig));
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  private static byte[] runHost(SppRunner spp, List<String> args, Path tsrc, Path dst, boolean lfHost,
      List<String> log) throws IOException {
    Path tmp = dst.resolveSibling(dst.getFileName() + ".tmp");
    SppRunner.Result r = spp.run(args, tsrc, tmp, lfHost);
    log.add(SppRunner.logRecord(r, tmp));
    byte[] data = r.exitCode() == 0 ? r.output() : new byte[0];
    if (!lfHost) {
      data = new String(data, StandardCharsets.ISO_8859_1).replace("\r", "").getBytes(StandardCharsets.ISO_8859_1);
    }
    Files.write(dst, data);
    return data;
  }

  /**
   * gmk verdicts keyed by {@code module + "\t" + out} for {@link RegenProof#row}.
   *
   * @param calls replayed calls
   * @return verdict map
   */
  public static Map<String, RegenProof.GmkVerdict> verdicts(List<Call> calls) {
    Map<String, RegenProof.GmkVerdict> m = new LinkedHashMap<>();
    calls.forEach(c -> m.put(c.module() + "\t" + c.out(),
        new RegenProof.GmkVerdict(c.lfIdentical() ? "yes" : "no", c.winIdentical() ? "yes" : "no")));
    return m;
  }

  /** Header of {@link #rows}. */
  public static final List<String> HEADER = List.of("module", "rule", "template", "out", "type",
      "handwritten_copy_after_patch", "existing_sha256", "lf_sha256", "win_sha256", "lf_identical", "win_identical",
      "spp_args");

  /**
   * TSV rows.
   *
   * @param calls replayed calls
   * @return rows
   */
  public static List<List<String>> rows(List<Call> calls) {
    return calls.stream().map(c -> List.of(c.module(), c.rule(), c.template(), c.out(), c.type(),
        Boolean.toString(c.handwrittenLeft()), c.existingSha(), c.lfSha(), c.winSha(), c.lfIdentical() ? "yes" : "no",
        c.winIdentical() ? "yes" : "no", String.join(" ", c.args()))).toList();
  }
}
