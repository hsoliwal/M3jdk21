/*
 * @test
 * @summary LongDifferenceArray does not reject a representable suffix due to unused tail sentinel
 * @modules jdk.m3.collections/jdk.m3.collections.range
 * @run main LongDifferenceArrayBoundaryTest
 * @run main/othervm -Xint LongDifferenceArrayBoundaryTest
 */
// SPDX-License-Identifier: Apache-2.0
import jdk.m3.collections.range.LongDifferenceArray;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Random;

/** Independent mathematical oracle for exact 64-bit difference-lane admission. */
public final class LongDifferenceArrayBoundaryTest {
    private static final BigInteger MIN = BigInteger.valueOf(Long.MIN_VALUE);
    private static final BigInteger MAX = BigInteger.valueOf(Long.MAX_VALUE);
    private static final long[] EDGE = {
            Long.MIN_VALUE, Long.MIN_VALUE + 1, -5, -1, 0, 1, 5,
            Long.MAX_VALUE - 1, Long.MAX_VALUE
    };
    private static long accepted, refused, newlyAdmissible, materialized, overflowChecks;

    private static boolean fits(BigInteger value) {
        return value.compareTo(MIN) >= 0 && value.compareTo(MAX) <= 0;
    }

    private static BigInteger[] diff(int length) {
        BigInteger[] d = new BigInteger[length];
        Arrays.fill(d, BigInteger.ZERO);
        return d;
    }

    private static void verifyMaterialization(LongDifferenceArray obj, BigInteger[] d) {
        BigInteger running = BigInteger.ZERO;
        boolean valid = true;
        long[] expected = new long[d.length];
        for (int i = 0; i < d.length; i++) {
            running = running.add(d[i]);
            if (!fits(running)) {
                valid = false;
            } else {
                expected[i] = running.longValueExact();
            }
        }
        try {
            long[] actual = obj.materialize();
            if (!valid || !Arrays.equals(expected, actual)) {
                throw new AssertionError("materialized mismatch " + Arrays.toString(actual));
            }
            materialized++;
            if (!Arrays.equals(expected, obj.applyTo(new long[d.length]))) {
                throw new AssertionError("applyTo(zero) changed lane");
            }
        } catch (ArithmeticException thrown) {
            if (valid) {
                throw new AssertionError("unexpected materialize failure", thrown);
            }
            overflowChecks++;
        }
    }

    private static void runCase(int length, Random rng, int count) {
        LongDifferenceArray obj = new LongDifferenceArray(length);
        BigInteger[] d = diff(length);
        if (obj.payloadBytes() != (length + 1L) * Long.BYTES) {
            throw new AssertionError("payload layout changed");
        }
        for (int op = 0; op < count; op++) {
            if (op != 0 && op % 701 == 0) {
                obj.clear();
                d = diff(length);
                verifyMaterialization(obj, d);
            }
            int from = rng.nextInt(length + 1);
            int to = from + rng.nextInt(length - from + 1);
            long value = (op % 3 == 0) ? EDGE[rng.nextInt(EDGE.length)]
                    : ((op % 3 == 1) ? (rng.nextInt(31) - 15) : rng.nextLong());
            boolean empty = from == to || value == 0L;
            BigInteger amount = BigInteger.valueOf(value);
            BigInteger nextFrom = empty || from == length ? BigInteger.ZERO : d[from].add(amount);
            BigInteger nextTo = empty || to == length ? BigInteger.ZERO : d[to].subtract(amount);
            boolean shouldAccept = empty || (fits(nextFrom) && fits(nextTo));
            boolean succeeded;
            try {
                obj.rangeAdd(from, to, value);
                succeeded = true;
            } catch (ArithmeticException expected) {
                succeeded = false;
            }
            if (shouldAccept != succeeded) {
                throw new AssertionError("operation " + op + " length=" + length
                        + " from=" + from + " to=" + to + " value=" + value
                        + " expectedAccept=" + shouldAccept + " actual=" + succeeded);
            }
            if (succeeded) {
                accepted++;
                if (!empty) {
                    d[from] = nextFrom;
                    if (to < length) {
                        d[to] = nextTo;
                    }
                    if (to == length && value == Long.MIN_VALUE) {
                        newlyAdmissible++;
                    }
                }
            } else {
                refused++;
            }
            if ((op & 3) == 0 || !succeeded) {
                verifyMaterialization(obj, d);
            }
        }
    }

    private static void boundaryExtremes() {
        for (int length = 1; length <= 20; length++) {
            for (int from = 0; from < length; from++) {
                LongDifferenceArray obj = new LongDifferenceArray(length);
                obj.rangeAdd(from, length, Long.MIN_VALUE);
                long[] expected = new long[length];
                Arrays.fill(expected, from, length, Long.MIN_VALUE);
                if (!Arrays.equals(expected, obj.materialize())) {
                    throw new AssertionError("MIN_VALUE suffix from=" + from + " length=" + length);
                }
                obj.clear();
                obj.pointAdd(length - 1, Long.MIN_VALUE);
                long[] tail = new long[length];
                tail[length - 1] = Long.MIN_VALUE;
                if (!Arrays.equals(tail, obj.materialize())) {
                    throw new AssertionError("MIN_VALUE pointAdd tail");
                }
                newlyAdmissible += 2;
            }
        }
        LongDifferenceArray interior = new LongDifferenceArray(2);
        // A non-sentinel boundary must still refuse an unrepresentable difference.
        try {
            interior.rangeAdd(0, 1, Long.MIN_VALUE);
            throw new AssertionError("in-domain overflow was permitted");
        } catch (ArithmeticException expected) {
            if (!Arrays.equals(interior.materialize(), new long[2])) {
                throw new AssertionError("non-sentinel partial write");
            }
        }
        LongDifferenceArray single = new LongDifferenceArray(1);
        single.rangeAdd(0, 1, Long.MAX_VALUE);
        try {
            single.rangeAdd(0, 1, 1);
            throw new AssertionError("point overflow accepted");
        } catch (ArithmeticException expected) {
            if (!Arrays.equals(single.materialize(), new long[] {Long.MAX_VALUE})) {
                throw new AssertionError("failed update was not atomic");
            }
        }
    }

    public static void main(String[] args) {
        boolean wide = args.length > 0 && args[0].equals("--wide");
        if (args.length > 1 || (args.length == 1 && !wide)) {
            throw new IllegalArgumentException("usage: [--wide]");
        }
        boundaryExtremes();
        for (int length = 0; length <= 9; length++) {
            runCase(length, new Random(0x4d334c6f6e674465L + 101L * length), wide ? 16000 : 2500);
        }
        System.out.printf("DIFFERENCE_ORACLE_PASS accepted=%d refused=%d newlyAdmissible=%d "
                        + "materialized=%d materializeOverflow=%d%n",
                accepted, refused, newlyAdmissible, materialized, overflowChecks);
    }
}
