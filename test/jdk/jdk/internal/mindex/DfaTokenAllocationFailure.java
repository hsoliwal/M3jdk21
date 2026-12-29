/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors.
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A failed JNI array copy must not publish zero or dead DFA token transitions
 * @modules java.base/jdk.internal.mindex:+open
 * @run main/othervm -XX:+UnlockDiagnosticVMOptions -XX:NativeMemoryTracking=summary
 *      -XX:MallocLimit=internal:2m:oom DfaTokenAllocationFailure
 */
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import jdk.internal.mindex.M3RX7;

/**
 * The VM option makes a Get&lt;Type&gt;ArrayElements copy of 2 MiB return NULL, and the VM does
 * not throw for it. The token kernels have to report that failure themselves; Java then uses
 * its own loop or refuses the optional index.
 */
public class DfaTokenAllocationFailure {
    private static final int STATES = 1024;
    private static final int TOKENS = 1024;
    private static final int PAGE = 4096;

    public static void main(String[] args) throws Exception {
        short[] next = new short[STATES * 128];
        for (int i = 0; i < next.length; i++) next[i] = (short) (((i >> 7) + (i & 127)) % STATES);
        byte[] accepting = new byte[STATES];
        accepting[7] = 1;
        byte[] packed = new byte[TOKENS];
        int[] offsets = new int[TOKENS], lengths = new int[TOKENS];
        for (int token = 0; token < TOKENS; token++) {
            packed[token] = (byte) (token & 127);
            offsets[token] = token;
            lengths[token] = 1;
        }
        Method build = M3RX7.class.getDeclaredMethod("buildPacked0", short[].class, byte[].class,
                int[].class, int[].class, short[].class);
        refused(build, next, packed, offsets, lengths, new short[STATES * TOKENS]);

        // Null is the documented answer when the optional preparation has no resources.
        M3RX7.TokenIndex spelled = M3RX7.fromAsciiDfa("0".repeat(64), 0, next, accepting)
                .prepareTokenIndex(packed, offsets, lengths);
        for (int cell = 0; spelled != null && cell < STATES * TOKENS; cell++) {
            int state = cell / TOKENS, token = cell % TOKENS;
            equal((state + (token & 127)) % STATES, spelled.nextState(state, token), "prepared");
        }

        short[] rows = new short[STATES * TOKENS];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = (short) ((i / TOKENS + i % TOKENS) % STATES);
        }
        int[] ids = new int[PAGE + 1];
        Arrays.fill(ids, 1);
        Method advance = M3RX7.class.getDeclaredMethod("advanceTokens0", short[].class,
                int.class, int.class, int[].class, int.class, int.class);
        refused(advance, rows, TOKENS, 5, ids, 0, PAGE);

        M3RX7.TokenIndex symbols = M3RX7.fromTokenDfa("0".repeat(64), "1".repeat(64), 0,
                TOKENS, rows, accepting);
        equal((5 + PAGE) % STATES, symbols.advance(5, ids, 0, PAGE), "native page");
        equal((6 + PAGE) % STATES, symbols.advance(5, ids, 0, PAGE + 1), "page and tail");
        System.out.println("PASS prepared=" + (spelled != null));
    }

    private static void refused(Method kernel, Object... arguments) throws Exception {
        kernel.setAccessible(true);
        try {
            Object result = kernel.invoke(null, arguments);
            throw new AssertionError(kernel.getName() + " returned " + result + " without a copy");
        } catch (InvocationTargetException failure) {
            if (!(failure.getCause() instanceof OutOfMemoryError)) throw failure;
        }
    }

    private static void equal(int expected, int actual, String message) {
        if (expected != actual) {
            throw new AssertionError(message + ": expected " + expected + " but got " + actual);
        }
    }
}
