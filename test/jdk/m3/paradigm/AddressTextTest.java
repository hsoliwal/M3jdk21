/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The IPv6 loopback address counts as loopback, and every pointer is read back from its
 *          own text
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main AddressTextTest
 */

import java.net.URI;
import java.util.UUID;

import jdk.internal.m3.paradigm.context.Chrome2ApiProvider;
import jdk.internal.m3.paradigm.context.IPointer;
import jdk.internal.m3.paradigm.context.ProviderDefinition;

public class AddressTextTest {
    public static void main(String[] args) {
        for (String host : new String[] {"127.0.0.1", "[::1]", "[0:0:0:0:0:0:0:1]"}) {
            ProviderDefinition local =
                    Chrome2ApiProvider.local(URI.create("http://" + host + ":11435/v1"));
            check(local.isLoopback(), host);
        }
        for (String host : new String[] {"example.com", "10.0.0.1", "[::2]", "localhost"}) {
            URI endpoint = URI.create("http://" + host + ":11435/v1");
            try {
                Chrome2ApiProvider.local(endpoint);
                throw new AssertionError("accepted " + host);
            } catch (IllegalArgumentException expected) {
                // Only a numeric loopback address is a local endpoint.
            }
        }

        for (long value : new long[] {0, 1, 0x1a, Long.MAX_VALUE, Long.MIN_VALUE, -1}) {
            same(IPointer.seq(value));
        }
        same(IPointer.nullId());
        same(IPointer.id(new UUID(0x1234L, -5L)));
        check(IPointer.parse("1A").equals(IPointer.seq(0x1a)), "no prefix");
        check(IPointer.parse("-1a").equals(IPointer.seq(-0x1a)), "minus sign");
        check(IPointer.parse(" ").equals(IPointer.nullId()), "blank");
        for (String wrong : new String[] {"ux", "uxg", "nul", "ux10000000000000000"}) {
            try {
                throw new AssertionError(wrong + " gave " + IPointer.parse(wrong));
            } catch (NumberFormatException expected) {
                // Not a pointer.
            }
        }
    }

    private static void same(IPointer<?> pointer) {
        IPointer<?> read = IPointer.parse(pointer.toCanonical());
        check(read.equals(pointer), pointer + " was read as " + read);
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}
