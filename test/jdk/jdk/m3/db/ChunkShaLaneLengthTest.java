// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A digest lane of 2^26 chunks or more has no int byte length: ChunkSha.of refuses it
 *          with OutOfMemoryError before hashing, not with a wrapped length
 * @modules java.base/jdk.m3.db
 * @run main/othervm -Xmx256m ChunkShaLaneLengthTest
 */

import java.security.MessageDigest;
import java.util.Arrays;
import jdk.m3.db.ChunkCdc;
import jdk.m3.db.ChunkSha;

public class ChunkShaLaneLengthTest {
    private static int checks;
    private static int failed;

    public static void main(String[] args) throws Exception {
        byte[] bytes = new byte[8];
        Arrays.fill(bytes, (byte) 'm');
        // The count is the record's; its lanes stay small. 2^26 * 32 is 2^31 (negative in int),
        // 3 * 2^25 * 32 is negative, and (2^27 + 1) * 32 is 32: a lane for one digest only
        refused(bytes, 1 << 26, 1);
        refused(bytes, 3 << 25, 1);
        refused(bytes, (1 << 27) + 1, 2);

        // Lanes that fit are hashed as before
        ChunkCdc.Chunks chunks = new ChunkCdc.Chunks(new int[] {0, 3, 3}, new int[] {3, 0, 5}, 3);
        ChunkSha.Digests digests = ChunkSha.of(bytes, chunks);
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        boolean same = digests.count() == 3 && digests.lane().length == 3 * ChunkSha.DIGEST_BYTES;
        for (int i = 0; same && i < 3; i++) {
            sha.update(bytes, chunks.offsets()[i], chunks.lengths()[i]);
            byte[] expected = sha.digest();
            same = Arrays.equals(digests.lane(), i * 32, (i + 1) * 32, expected, 0, 32);
        }
        check(same, "three chunks: the SHA-256 of each");

        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("ChunkShaLaneLengthTest PASS checks=" + checks);
    }

    private static void refused(byte[] bytes, int count, int laneLength) {
        int[] offsets = new int[laneLength];
        int[] lengths = new int[laneLength];
        Arrays.fill(lengths, 1);
        String what = count + " chunks";
        try {
            ChunkSha.Digests digests =
                    ChunkSha.of(bytes, new ChunkCdc.Chunks(offsets, lengths, count));
            check(false, what + ": a lane of " + digests.lane().length + " bytes");
        } catch (OutOfMemoryError expected) {
            check("Required array length too large".equals(expected.getMessage()),
                    what + ": " + expected);
        } catch (RuntimeException other) {
            check(false, what + ": expected OutOfMemoryError, got " + other);
        }
    }

    private static void check(boolean result, String what) {
        checks++;
        if (!result) {
            failed++;
            System.out.println("failed: " + what);
        } else {
            System.out.println("ok: " + what);
        }
    }
}
