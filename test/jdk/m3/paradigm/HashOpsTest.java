/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A SHA-256 text is accepted as a valid hash, so that comparing two hashes tells a
 *          changed text from an unchanged one; the quick hash is FNV-1a in 16 hex digits; text
 *          with an unpaired surrogate has its own hashes
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.annotation
 *          jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 *          jdk.m3.paradigm/jdk.internal.m3.paradigm.contract
 * @run main HashOpsTest
 */

import java.util.HashSet;
import java.util.Set;
import jdk.internal.m3.paradigm.annotation.HashOps;
import jdk.internal.m3.paradigm.annotation.HashOps.CompareResult;
import jdk.internal.m3.paradigm.context.SemanticHash;
import jdk.internal.m3.paradigm.contract.PatternHash;

public class HashOpsTest {
    public static void main(String[] args) throws Exception {
        String first = HashOps.sha256("first");
        String second = HashOps.sha256("second");

        check(HashOps.isValidHash(first), "a real hash is valid");
        check(HashOps.isValidHash("sha256:" + "AbCdEf09".repeat(8)), "both letter cases");
        for (String wrong : new String[] {null, "", "sha256:", first.substring(1), first + "0",
            first.substring(0, 70) + "g", first.substring(0, 70) + "١",
            "sha256:-" + "0".repeat(63)}) {
            check(!HashOps.isValidHash(wrong), "not a hash: " + wrong);
        }

        check(HashOps.compare(first, first) == CompareResult.UNCHANGED, "same hash");
        check(HashOps.compare(first, second) == CompareResult.CHANGED, "other hash");
        check(HashOps.compare(null, first) == CompareResult.NEW_SPEC, "no old hash");
        check(HashOps.equals(first, HashOps.sha256("first")), "equal hashes");
        check(!HashOps.equals(first, second), "two different hashes");
        check(HashOps.isDifferent(first, second), "different hashes");
        check(!HashOps.isEmpty(first) && HashOps.isEmpty(""), "empty hash");

        // Published FNV-1a 64 values.
        check(HashOps.fnv1aHash("").equals("xxhash64:cbf29ce484222325"), "empty text");
        check(HashOps.fnv1aHash("foobar").equals("xxhash64:85944171f73967e8"), "foobar");
        for (String text : new String[] {"é", "€ 12", "😀"}) {
            check(HashOps.fnv1aHash(text).equals(fnv(text)), text);
        }
        for (int i = 0; i < 500; i++) {
            String hash = HashOps.fnv1aHash("key" + i);
            check(hash.length() == "xxhash64:".length() + 16, hash);
        }

        Set<String> seen = new HashSet<>();
        String[] texts = {"?", "\ud800", "\udc00", "a?", "a\ud800",
                "\u00ff", "\u00e9", "\ud83d\ude00"};
        for (String text : texts) {
            check(seen.add(HashOps.sha256(text)), "own SHA-256");
            check(seen.add(HashOps.fnv1aHash(text)), "own quick hash");
            check(seen.add(PatternHash.sha256(text)), "own pattern hash");
            check(seen.add(SemanticHash.sha256("domain", text)), "own field hash");
            check(seen.add(SemanticHash.sha256(text, "field")), "own domain hash");
        }
        // Well-formed text: the SHA-256 of its UTF-8, with the length before each field.
        check(HashOps.sha256("é 😀").equals("sha256:" + hex("é 😀")), "UTF-8");
        check(PatternHash.sha256("é 😀").equals(hex("é 😀")), "pattern hash");
        check(PatternHash.sha256(null).equals(hex("")), "pattern hash of null");
        check(SemanticHash.sha256("é", "😀").equals(hex("\0\0\0\2é\0\0\0\4😀")), "fields");
    }

    private static String hex(String text) throws java.security.NoSuchAlgorithmException {
        return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private static String fnv(String text) {
        java.math.BigInteger hash = new java.math.BigInteger("cbf29ce484222325", 16);
        for (byte b : text.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            hash = hash.xor(java.math.BigInteger.valueOf(Byte.toUnsignedInt(b)))
                    .multiply(java.math.BigInteger.valueOf(0x100000001b3L))
                    .mod(java.math.BigInteger.TWO.pow(64));
        }
        return String.format("xxhash64:%016x", hash);
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}
