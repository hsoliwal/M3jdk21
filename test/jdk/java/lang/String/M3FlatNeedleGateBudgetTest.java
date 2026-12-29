/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The -XX:+UseM3StringStorage actions of M3FlatNeedleGateTest run in interpreted mode.
 *          Together they must run its whole corpus of 172,125 searches, each (length, alphabet,
 *          shape) cell in exactly one action, and each action must stay under a work cap that
 *          keeps it well inside the jtreg timeout.
 * @modules java.base/java.lang:+open
 *          java.base/jdk.internal.misc
 * @build M3FlatNeedleGateTest
 * @run main M3FlatNeedleGateBudgetTest
 */

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/**
 * Reads the {@code @run} declarations of M3FlatNeedleGateTest, asks the test for its cell plan
 * ({@code M3FlatNeedleGateTest plan <n>}, run in a separate JVM, which searches nothing) and checks
 * the split of its -XX:+UseM3StringStorage actions: one plain action runs the whole corpus; the flag
 * actions are the shards 0..n-1 of one n-way split, each declared once; every cell of the corpus is in
 * exactly one shard; the shards add up to the 172,125 searches; the corpus still spans both sides of
 * every edge of the trigram gate band; and no flag action scans more than {@link #WORK_CAP} source
 * units. A flag action without a shard argument runs the whole corpus, about 3.3e9 units, and fails.
 */
public final class M3FlatNeedleGateBudgetTest {

    /** The searches of the whole corpus, as M3FlatNeedleGateTest counts them. */
    private static final long CORPUS_CHECKS = 172_125L;

    /**
     * The most source units one flag action may scan (each check scans at most its source, once on
     * each side). With -XX:+UseM3StringStorage the VM runs in interpreted mode with the String
     * intrinsics off. The single flag action of the whole corpus, 3.305e9 units, took 296.9 s on a
     * GitHub-hosted linux-x64 runner (2026-11-28) and about 4.1e-7 s per unit, about 1,350 s, on a
     * shared 8-CPU host at load 8 to 10, against the 480 s budget of a jtreg action (120 s, timeout
     * factor 4). 2.9e8 units is about 120 s on that host, a quarter of the budget.
     */
    static final long WORK_CAP = 290_000_000L;

    private static final String TEST = "M3FlatNeedleGateTest";
    private static final String FLAG = "-XX:+UseM3StringStorage";
    private static final int KINDS = 5;
    private static final int SHAPES = 3;
    private static final int ALL_NEEDLE_CLASSES = 53;

    private record Action(String declaration, List<String> options, List<String> arguments) {
        boolean flagged() {
            return options.contains(FLAG);
        }
    }

    private record Cell(int length, int kind, int shape) {
    }

    private record Planned(int shard, int needles, int repeats, int operations, long checks, long work) {
    }

    public static void main(String[] args) throws Exception {
        Path source = Path.of(System.getProperty("test.src"), TEST + ".java");
        List<Action> actions = actions(Files.readString(source, StandardCharsets.UTF_8));
        List<Action> plain = actions.stream().filter(a -> !a.flagged()).toList();
        List<Action> flagged = actions.stream().filter(Action::flagged).toList();
        check(plain.size() == 1, "expected one plain action, found " + plain.size());
        check(plain.get(0).arguments().isEmpty(), "the plain action must run the whole corpus: " + plain.get(0));
        check(!flagged.isEmpty(), "no " + FLAG + " action");

        // Shard k of n for every flag action; a flag action without arguments runs the whole corpus (0/1).
        int shards = -1;
        Map<Integer, Action> declared = new TreeMap<>();
        for (Action action : flagged) {
            int[] shard = shard(action);
            check(shards == -1 || shards == shard[1], "flag actions of different splits: " + action);
            shards = shard[1];
            check(declared.put(shard[0], action) == null, "shard declared twice: " + action);
        }
        TreeSet<Integer> expected = new TreeSet<>();
        for (int k = 0; k < shards; k++) expected.add(k);
        check(declared.keySet().equals(expected), "flag actions must be the shards 0.." + (shards - 1)
                + " of " + shards + ", found " + declared.keySet());

        Map<Cell, Planned> whole = plan(1);
        Map<Cell, Planned> split = shards == 1 ? whole : plan(shards);
        corpus(whole);
        check(split.keySet().equals(whole.keySet()), "the " + shards + "-way plan has other cells than the corpus");
        long[] checks = new long[shards];
        long[] work = new long[shards];
        int[] cells = new int[shards];
        for (Map.Entry<Cell, Planned> e : split.entrySet()) {
            Planned p = e.getValue();
            Planned w = whole.get(e.getKey());
            check(p.shard() >= 0 && p.shard() < shards, "cell outside the split: " + e);
            check(p.checks() == w.checks() && p.work() == w.work(), "cell differs between plans: " + e);
            checks[p.shard()] += p.checks();
            work[p.shard()] += p.work();
            cells[p.shard()]++;
        }
        long total = 0;
        boolean over = false;
        for (int k = 0; k < shards; k++) {
            total += checks[k];
            System.out.printf("shard %2d/%d: %3d cells, %6d checks, work %,d (%.1f%% of the cap)%n",
                    k, shards, cells[k], checks[k], work[k], 100.0 * work[k] / WORK_CAP);
            check(cells[k] > 0, "empty shard " + k);
            if (work[k] > WORK_CAP) {
                System.out.println("  over the cap: " + declared.get(k).declaration());
                over = true;
            }
        }
        check(total == CORPUS_CHECKS, "the shards run " + total + " checks, not " + CORPUS_CHECKS);
        check(!over, "a " + FLAG + " action scans more than " + WORK_CAP + " source units");
        System.out.println("M3FlatNeedleGateBudgetTest: " + shards + " flag actions, " + whole.size()
                + " cells, " + total + " checks, cap " + WORK_CAP);
    }

    /** The whole corpus: 172,125 checks, all alphabets and shapes, every needle class, all gate edges. */
    private static void corpus(Map<Cell, Planned> whole) throws Exception {
        long checks = 0;
        Map<Integer, TreeSet<String>> seen = new HashMap<>();
        for (Map.Entry<Cell, Planned> e : whole.entrySet()) {
            Cell c = e.getKey();
            Planned p = e.getValue();
            check(p.shard() == 0, "the 1-way plan must put every cell in shard 0: " + e);
            check(p.repeats() == 3 && p.operations() == 5, "every search three times, five operations: " + e);
            check(p.checks() == (long) p.needles() * p.repeats() * p.operations(), "checks per cell: " + e);
            check(c.length() < 80 || p.needles() == ALL_NEEDLE_CLASSES, "every needle class: " + e);
            check(p.work() == 2L * c.length() * p.checks(), "work per cell: " + e);
            seen.computeIfAbsent(c.length(), x -> new TreeSet<>()).add(c.kind() + "/" + c.shape());
            checks += p.checks();
        }
        check(checks == CORPUS_CHECKS, "the corpus runs " + checks + " checks, not " + CORPUS_CHECKS);
        for (Map.Entry<Integer, TreeSet<String>> e : seen.entrySet()) {
            int want = KINDS * (e.getKey() == 0 ? 1 : SHAPES);
            check(e.getValue().size() == want, "length " + e.getKey() + " has " + e.getValue().size()
                    + " alphabet/shape cells, not " + want);
        }
        Class<?> gate = Class.forName("java.lang.M3StringSearchPrecompute");
        int min = constant(gate, "MIN_TRIGRAM_SOURCE_UNITS");
        int band = constant(gate, "FLAT_NEEDLE_GATE_UNITS");
        int max = constant(gate, "MAX_TRIGRAM_SOURCE_UNITS");
        for (int length : new int[] {min - 1, min, min + 1, band - 1, band, band + 1, max, max + 1}) {
            check(seen.containsKey(length), "the corpus lost gate edge length " + length);
        }
    }

    private static int constant(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(null);
    }

    /** {k, n} of a flag action: {@code interpreted k/n}, or {0, 1} without arguments. */
    private static int[] shard(Action action) {
        List<String> a = action.arguments();
        if (a.isEmpty()) return new int[] {0, 1};
        check(a.size() == 2 && a.get(0).equals("interpreted"), "unexpected arguments: " + action);
        String[] kn = a.get(1).split("/", -1);
        check(kn.length == 2, "shard must be <k>/<n>: " + action);
        int k = Integer.parseInt(kn[0]);
        int n = Integer.parseInt(kn[1]);
        check(n >= 1 && k >= 0 && k < n, "no such shard: " + action);
        return new int[] {k, n};
    }

    /** Runs {@code M3FlatNeedleGateTest plan <n>} in a separate JVM and reads its cells. */
    private static Map<Cell, Planned> plan(int shards) throws IOException, InterruptedException {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        ProcessBuilder pb = new ProcessBuilder(java.toString(),
                "--add-exports", "java.base/jdk.internal.misc=ALL-UNNAMED",
                "-cp", System.getProperty("test.classes"), TEST, "plan", Integer.toString(shards));
        pb.redirectErrorStream(true);
        Process process = pb.start();
        byte[] out = process.getInputStream().readAllBytes();
        check(process.waitFor(120, TimeUnit.SECONDS), "plan " + shards + " did not finish");
        String text = new String(out, StandardCharsets.UTF_8);
        check(process.exitValue() == 0, "plan " + shards + " failed:\n" + text);
        Map<Cell, Planned> cells = new HashMap<>();
        for (String line : text.split("\n")) {
            if (!line.startsWith("PLAN cell ")) continue;
            String[] f = line.trim().split(" ");
            check(f.length == 17 && f[5].equals("shard") && f[7].equals("needles") && f[9].equals("repeats")
                    && f[11].equals("operations") && f[13].equals("checks") && f[15].equals("work"),
                    "unexpected plan line: " + line);
            Cell cell = new Cell(Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]));
            Planned planned = new Planned(Integer.parseInt(f[6]), Integer.parseInt(f[8]), Integer.parseInt(f[10]),
                    Integer.parseInt(f[12]), Long.parseLong(f[14]), Long.parseLong(f[16]));
            check(cells.put(cell, planned) == null, "cell listed twice: " + line);
        }
        check(!cells.isEmpty(), "plan " + shards + " printed no cells (the test has no plan mode):\n"
                + text.lines().limit(5).toList());
        return cells;
    }

    /** The @run declarations of the jtreg comment, with continuation lines joined. */
    static List<Action> actions(String source) {
        int test = source.indexOf("@test");
        check(test >= 0, "no @test comment");
        int end = source.indexOf("*/", test);
        List<String> tags = new ArrayList<>();
        for (String raw : source.substring(test, end).split("\n")) {
            String line = raw.strip();
            if (line.startsWith("*")) line = line.substring(1).strip();
            if (line.startsWith("@")) {
                tags.add(line);
            } else if (!line.isEmpty() && !tags.isEmpty()) {
                tags.set(tags.size() - 1, tags.get(tags.size() - 1) + " " + line);
            }
        }
        List<Action> actions = new ArrayList<>();
        for (String tag : tags) {
            if (!tag.startsWith("@run ")) continue;
            List<String> tokens = Arrays.asList(tag.substring(5).strip().split("\\s+"));
            check(tokens.get(0).equals("main") || tokens.get(0).startsWith("main/"), "not a main action: " + tag);
            int cls = tokens.indexOf(TEST);
            check(cls > 0, "action does not run " + TEST + ": " + tag);
            for (String option : tokens.subList(1, cls)) {
                check(option.startsWith("-"), "unexpected token before the class: " + tag);
            }
            actions.add(new Action(tag, tokens.subList(1, cls), tokens.subList(cls + 1, tokens.size())));
        }
        check(!actions.isEmpty(), "no @run declarations");
        return actions;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
