// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code random.Random(seed)}: CPython's Mersenne Twister (MT19937) with CPython's integer seeding
 * ({@code init_by_array} over the 32-bit words of {@code abs(seed)}), {@code random()} (53-bit),
 * {@code getrandbits}, {@code _randbelow} by rejection, {@code shuffle}, {@code randrange}/{@code randint},
 * {@code choice} and {@code uniform}, so seeded sequences equal CPython's.
 */
public final class PyRandom {
    private static final int N = 624;
    private static final int M = 397;
    private final int[] mt = new int[N];
    private int mti = N + 1;

    /** {@code random.Random(seed)} for an int seed. */
    public PyRandom(long seed) {
        BigInteger n = BigInteger.valueOf(seed).abs();
        int words = Math.max(1, (n.bitLength() + 31) / 32);
        int[] key = new int[words];
        for (int i = 0; i < words; i++) {
            key[i] = n.shiftRight(32 * i).intValue();
        }
        initByArray(key);
    }

    private void initGenrand(int s) {
        mt[0] = s;
        for (mti = 1; mti < N; mti++) {
            mt[mti] = 1812433253 * (mt[mti - 1] ^ (mt[mti - 1] >>> 30)) + mti;
        }
    }

    private void initByArray(int[] key) {
        initGenrand(19650218);
        int i = 1;
        int j = 0;
        for (int k = Math.max(N, key.length); k > 0; k--) {
            mt[i] = (mt[i] ^ ((mt[i - 1] ^ (mt[i - 1] >>> 30)) * 1664525)) + key[j] + j;
            i++;
            j++;
            if (i >= N) {
                mt[0] = mt[N - 1];
                i = 1;
            }
            if (j >= key.length) {
                j = 0;
            }
        }
        for (int k = N - 1; k > 0; k--) {
            mt[i] = (mt[i] ^ ((mt[i - 1] ^ (mt[i - 1] >>> 30)) * 1566083941)) - i;
            i++;
            if (i >= N) {
                mt[0] = mt[N - 1];
                i = 1;
            }
        }
        mt[0] = 0x80000000;
    }

    private int genrand() {
        if (mti >= N) {
            int kk;
            for (kk = 0; kk < N - M; kk++) {
                int y = (mt[kk] & 0x80000000) | (mt[kk + 1] & 0x7fffffff);
                mt[kk] = mt[kk + M] ^ (y >>> 1) ^ ((y & 1) != 0 ? 0x9908b0df : 0);
            }
            for (; kk < N - 1; kk++) {
                int y = (mt[kk] & 0x80000000) | (mt[kk + 1] & 0x7fffffff);
                mt[kk] = mt[kk + (M - N)] ^ (y >>> 1) ^ ((y & 1) != 0 ? 0x9908b0df : 0);
            }
            int y = (mt[N - 1] & 0x80000000) | (mt[0] & 0x7fffffff);
            mt[N - 1] = mt[M - 1] ^ (y >>> 1) ^ ((y & 1) != 0 ? 0x9908b0df : 0);
            mti = 0;
        }
        int y = mt[mti++];
        y ^= y >>> 11;
        y ^= (y << 7) & 0x9d2c5680;
        y ^= (y << 15) & 0xefc60000;
        y ^= y >>> 18;
        return y;
    }

    /** @return {@code random()} in [0, 1) with 53 random bits */
    public double random() {
        long a = (genrand() & 0xffffffffL) >>> 5;
        long b = (genrand() & 0xffffffffL) >>> 6;
        return (a * 67108864.0 + b) * (1.0 / 9007199254740992.0);
    }

    /** @return {@code getrandbits(k)} for {@code 0 < k <= 63} */
    public long getrandbits(int k) {
        if (k <= 32) {
            return (genrand() & 0xffffffffL) >>> (32 - k);
        }
        long lo = genrand() & 0xffffffffL;
        long hi = (genrand() & 0xffffffffL) >>> (64 - k);
        return hi << 32 | lo;
    }

    private long randbelow(long n) {
        if (n <= 0) {
            return 0;
        }
        int k = 64 - Long.numberOfLeadingZeros(n);
        long r = getrandbits(k);
        while (r >= n) {
            r = getrandbits(k);
        }
        return r;
    }

    /** {@code shuffle(x)}: Fisher-Yates from the end with {@code _randbelow(i + 1)} (CPython 3.11+) */
    public <T> void shuffle(List<T> x) {
        for (int i = x.size() - 1; i > 0; i--) {
            int j = (int) randbelow(i + 1L);
            T t = x.get(i);
            x.set(i, x.get(j));
            x.set(j, t);
        }
    }

    /** @return {@code randrange(start, stop)} */
    public long randrange(long start, long stop) {
        long width = stop - start;
        if (width <= 0) {
            throw PyError.of("ValueError", "empty range in randrange(" + start + ", " + stop + ")");
        }
        return start + randbelow(width);
    }

    /** @return {@code randint(a, b)} */
    public long randint(long a, long b) {
        return randrange(a, b + 1);
    }

    /** @return {@code choice(seq)} */
    public <T> T choice(List<T> seq) {
        if (seq.isEmpty()) {
            throw PyError.of("IndexError", "Cannot choose from an empty sequence");
        }
        return seq.get((int) randbelow(seq.size()));
    }

    /** @return {@code uniform(a, b)} */
    public double uniform(double a, double b) {
        return a + (b - a) * random();
    }

    /** @return {@code sample(population, k)} */
    public <T> List<T> sample(List<T> population, int k) {
        List<T> pool = new ArrayList<>(population);
        List<T> out = new ArrayList<>();
        for (int i = 0; i < k; i++) {
            int j = (int) randbelow(pool.size() - i);
            out.add(pool.get(j));
            pool.set(j, pool.get(pool.size() - i - 1));
        }
        return out;
    }
}
