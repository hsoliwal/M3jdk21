// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.next.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Iteration order of a CPython {@code set} of {@code str} built by successive {@code add}s, under
 * {@code PYTHONHASHSEED=0} (SipHash-1-3 with a zero key over the PEP 393 storage, {@code setobject.c}
 * open addressing with 9 linear probes and perturbed rehash, growth at fill*5 &gt;= mask*3).
 *
 * <p>The owner's oracle leaks set order into its output in a few places ({@code sorted(set, key=str.lower)}
 * ties and float {@code sum} over a set); with a randomized seed the oracle itself is not reproducible, so
 * the declared parity contract runs it with seed 0 and this class reproduces that order.
 */
public final class PyStrSet {
    private static final int LINEAR_PROBES = 9;
    private static final int PERTURB_SHIFT = 5;
    private String[] keys = new String[8];
    private long[] hashes = new long[8];
    private int fill;

    /** @return the distinct elements of {@code items} in CPython set iteration order */
    public static List<String> order(Collection<String> items) {
        PyStrSet set = new PyStrSet();
        for (String item : items) {
            set.add(item);
        }
        return set.iterationOrder();
    }

    /** Adds {@code key} ({@code set.add}). */
    public void add(String key) {
        long hash = hash(key);
        int mask = keys.length - 1;
        int i = (int) (hash & mask);
        long perturb = hash;
        while (true) {
            int probes = i + LINEAR_PROBES <= mask ? LINEAR_PROBES : 0;
            int j = i;
            for (int p = 0; p <= probes; p++, j++) {
                if (keys[j] == null) {
                    keys[j] = key;
                    hashes[j] = hash;
                    fill++;
                    if ((long) fill * 5 >= (long) mask * 3) {
                        resize(fill > 50000 ? fill * 2 : fill * 4);
                    }
                    return;
                }
                if (hashes[j] == hash && keys[j].equals(key)) {
                    return;
                }
            }
            perturb >>>= PERTURB_SHIFT;
            i = (int) ((i * 5L + 1 + perturb) & mask);
        }
    }

    private void resize(int minused) {
        int newsize = 8;
        while (newsize <= minused) {
            newsize <<= 1;
        }
        String[] oldKeys = keys;
        long[] oldHashes = hashes;
        keys = new String[newsize];
        hashes = new long[newsize];
        int mask = newsize - 1;
        for (int k = 0; k < oldKeys.length; k++) {
            if (oldKeys[k] != null) {
                insertClean(oldKeys[k], oldHashes[k], mask);
            }
        }
    }

    private void insertClean(String key, long hash, int mask) {
        long perturb = hash;
        int i = (int) (hash & mask);
        while (true) {
            if (keys[i] == null) {
                keys[i] = key;
                hashes[i] = hash;
                return;
            }
            if (i + LINEAR_PROBES <= mask) {
                for (int j = 1; j <= LINEAR_PROBES; j++) {
                    if (keys[i + j] == null) {
                        keys[i + j] = key;
                        hashes[i + j] = hash;
                        return;
                    }
                }
            }
            perturb >>>= PERTURB_SHIFT;
            i = (int) ((i * 5L + 1 + perturb) & mask);
        }
    }

    /** @return elements in table-slot order */
    public List<String> iterationOrder() {
        List<String> out = new ArrayList<>(fill);
        for (String key : keys) {
            if (key != null) {
                out.add(key);
            }
        }
        return out;
    }

    /** @return CPython {@code hash(s)} with {@code PYTHONHASHSEED=0} */
    public static long hash(String s) {
        if (s.isEmpty()) {
            return 0;
        }
        int maxCp = 0;
        int n = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            maxCp = Math.max(maxCp, cp);
            i += Character.charCount(cp);
            n++;
        }
        int kind = maxCp < 0x100 ? 1 : maxCp < 0x10000 ? 2 : 4;
        byte[] data = new byte[n * kind];
        int k = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            for (int b = 0; b < kind; b++) {
                data[k++] = (byte) (cp >>> (8 * b));
            }
            i += Character.charCount(cp);
        }
        long x = siphash13(data);
        return x == -1 ? -2 : x;
    }

    static long siphash13(byte[] in) {
        long v0 = 0x736f6d6570736575L;
        long v1 = 0x646f72616e646f6dL;
        long v2 = 0x6c7967656e657261L;
        long v3 = 0x7465646279746573L;
        int len = in.length;
        long b = ((long) len) << 56;
        int off = 0;
        long[] v = {v0, v1, v2, v3};
        while (len - off >= 8) {
            long mi = 0;
            for (int i = 7; i >= 0; i--) {
                mi = mi << 8 | (in[off + i] & 0xffL);
            }
            off += 8;
            v[3] ^= mi;
            round(v);
            v[0] ^= mi;
        }
        long t = 0;
        for (int i = len - off - 1; i >= 0; i--) {
            t = t << 8 | (in[off + i] & 0xffL);
        }
        b |= t;
        v[3] ^= b;
        round(v);
        v[0] ^= b;
        v[2] ^= 0xff;
        round(v);
        round(v);
        round(v);
        return (v[0] ^ v[1]) ^ (v[2] ^ v[3]);
    }

    private static void round(long[] v) {
        // HALF_ROUND(v0,v1,v2,v3,13,16)
        v[0] += v[1];
        v[2] += v[3];
        v[1] = Long.rotateLeft(v[1], 13) ^ v[0];
        v[3] = Long.rotateLeft(v[3], 16) ^ v[2];
        v[0] = Long.rotateLeft(v[0], 32);
        // HALF_ROUND(v2,v1,v0,v3,17,21)
        v[2] += v[1];
        v[0] += v[3];
        v[1] = Long.rotateLeft(v[1], 17) ^ v[2];
        v[3] = Long.rotateLeft(v[3], 21) ^ v[0];
        v[2] = Long.rotateLeft(v[2], 32);
    }
}
