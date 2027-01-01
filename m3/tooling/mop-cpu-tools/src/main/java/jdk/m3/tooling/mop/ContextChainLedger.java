// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Context-chain ledger in the Zex69 ledger schema: one row per lane of a multi-lane run, each lane a ring position
 * that owns a serial chain and exchanges only a slot pointer plus SHA-256 digests (never re-sent content).
 *
 * <ul>
 *   <li>{@code previous_context_sha256}: the sealed input every lane starts from, the SHA-256 of the seed contract;</li>
 *   <li>{@code context_sha256}: the SHA-256 of the lane's sealed {@code OUTPUT_CONTRACT.tsv}, empty while the lane has
 *       no contract and final report;</li>
 *   <li>{@code event_id}: the first 16 hex digits of SHA-256 over {@code lane|previous|context};</li>
 *   <li>{@code status}: {@code RUNNING} without a context, otherwise {@code VERIFIED} for lanes in the verified set and
 *       {@code SEALED} for the rest.</li>
 * </ul>
 *
 * <p>Command line: {@code ContextChainLedger <out.tsv> <seed-contract> <lanes.txt> [--lab=D:/mop-lab]
 * [--slot-root=D:/mop-lab/] [--chain=mop-20261206] [--sequence=1] [--verified=lane,lane]}. The lane list has one
 * {@code role lane} pair per line.
 */
public final class ContextChainLedger {
    /** The ledger header, in Zex69 column order. */
    public static final String HEADER = "sequence\tposition\tchain_id\trole\tlane_id\tprevious_context_sha256"
            + "\tcontext_sha256\tevent_id\tstatus\tslot_path";

    /**
     * One lane of the ring.
     *
     * @param role   the lane's role, for example {@code implementer}
     * @param laneId the lane identifier, also its slot directory name
     */
    public record LaneSpec(String role, String laneId) {
    }

    /**
     * Ledger parameters shared by every row.
     *
     * @param sequence    the chain sequence number
     * @param chainPrefix the prefix of every {@code chain_id}, without the trailing {@code /}
     * @param seedSha     the SHA-256 of the seed contract
     * @param verified    the lanes whose sealed output was independently verified
     * @param slotRoot    the text prefixed to a lane id to form its {@code slot_path}
     */
    public record Config(int sequence, String chainPrefix, String seedSha, Set<String> verified, String slotRoot) {
    }

    /** Observes a lane's sealed context. */
    @FunctionalInterface
    public interface LaneProbe {
        /**
         * The lane's sealed context digest.
         *
         * @param laneId the lane
         * @return the SHA-256 of its output contract, or empty while the lane is not sealed
         */
        Optional<String> contextSha(String laneId);

        /**
         * A probe over lane directories {@code lab/<lane>}: sealed when both {@code OUTPUT_CONTRACT.tsv} and
         * {@code FINAL_REPORT.md} exist.
         *
         * @param lab the directory holding the lane slots
         * @return the probe
         */
        static LaneProbe directories(Path lab) {
            return lane -> {
                Path slot = lab.resolve(lane);
                Path contract = slot.resolve("OUTPUT_CONTRACT.tsv");
                boolean sealed = Files.isRegularFile(contract) && Files.isRegularFile(slot.resolve("FINAL_REPORT.md"));
                return sealed ? Optional.of(Sha256.file(contract)) : Optional.empty();
            };
        }
    }

    private ContextChainLedger() {
    }

    /**
     * Builds the ledger rows, positions numbered from 1 in lane order.
     *
     * @param config the shared parameters
     * @param lanes  the lanes in ring order
     * @param probe  the observer of sealed contexts
     * @return the rows, rendered as TSV without line ends
     */
    public static List<String> rows(Config config, List<LaneSpec> lanes, LaneProbe probe) {
        return IntStream.range(0, lanes.size()).mapToObj(i -> row(config, i + 1, lanes.get(i), probe)).toList();
    }

    /**
     * The event identifier of one lane observation.
     *
     * @param laneId  the lane
     * @param seedSha the previous context digest
     * @param context the lane's context digest, or empty
     * @return 16 lower-case hexadecimal digits
     */
    public static String eventId(String laneId, String seedSha, String context) {
        return Sha256.text(laneId + "|" + seedSha + "|" + context).substring(0, 16);
    }

    /**
     * Parses a lane list: one whitespace-separated {@code role lane} pair per line; blank lines and {@code #} comments
     * are skipped.
     *
     * @param lines the lines
     * @return the lanes in order
     */
    public static List<LaneSpec> parseLanes(Stream<String> lines) {
        return lines.map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#")).map(l -> l.split("\\s+"))
                .map(p -> new LaneSpec(p[0], p[1])).toList();
    }

    /**
     * Command-line entry point.
     *
     * @param args see the class documentation
     */
    public static void main(String[] args) {
        CliOptions o = CliOptions.parse(args);
        Config config = new Config(o.intValue("--sequence", 1), o.value("--chain").orElse("mop-20261206"),
                Sha256.file(Path.of(o.positional(1))), Set.copyOf(o.listValue("--verified")),
                o.value("--slot-root").orElse("D:/mop-lab/"));
        LaneProbe probe = LaneProbe.directories(Path.of(o.value("--lab").orElse("D:/mop-lab")));
        List<String> rows = rows(config, readLanes(Path.of(o.positional(2))), probe);
        Tsv.write(Path.of(o.positional(0)), HEADER, rows);
        System.out.println("CONTEXT_CHAIN lanes=" + rows.size() + " running="
                + rows.stream().filter(r -> r.contains("\tRUNNING\t")).count());
    }

    private static String row(Config config, int position, LaneSpec lane, LaneProbe probe) {
        String context = probe.contextSha(lane.laneId()).orElse("");
        String status = context.isEmpty() ? "RUNNING" : config.verified().contains(lane.laneId()) ? "VERIFIED" : "SEALED";
        return Tsv.row(config.sequence(), position, config.chainPrefix() + "/" + lane.laneId(), lane.role(),
                lane.laneId(), config.seedSha(), context, eventId(lane.laneId(), config.seedSha(), context), status,
                config.slotRoot() + lane.laneId());
    }

    private static List<LaneSpec> readLanes(Path file) {
        try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
            return parseLanes(lines);
        } catch (IOException e) {
            throw new UncheckedIOException(file.toString(), e);
        }
    }
}
