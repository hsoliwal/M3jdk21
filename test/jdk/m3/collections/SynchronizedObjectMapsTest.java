/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The synchronized object-to-primitive maps ask their map about all pairs
 * @modules jdk.m3.collections/jdk.m3.collections.eclipse.impl.map.mutable.primitive
 *          jdk.m3.collections/jdk.m3.collections.eclipse.api.map.primitive
 *          jdk.m3.collections/jdk.m3.collections.eclipse.api.block.predicate.primitive
 * @run main SynchronizedObjectMapsTest
 */

import jdk.m3.collections.eclipse.impl.map.mutable.primitive.ObjectBooleanHashMap;
import jdk.m3.collections.eclipse.impl.map.mutable.primitive.ObjectByteHashMap;
import jdk.m3.collections.eclipse.impl.map.mutable.primitive.ObjectCharHashMap;
import jdk.m3.collections.eclipse.impl.map.mutable.primitive.ObjectDoubleHashMap;
import jdk.m3.collections.eclipse.impl.map.mutable.primitive.ObjectFloatHashMap;
import jdk.m3.collections.eclipse.impl.map.mutable.primitive.ObjectIntHashMap;
import jdk.m3.collections.eclipse.impl.map.mutable.primitive.ObjectLongHashMap;
import jdk.m3.collections.eclipse.impl.map.mutable.primitive.ObjectShortHashMap;

public class SynchronizedObjectMapsTest {
    public static void main(String[] args) {
        var booleans = new ObjectBooleanHashMap<String>().asSynchronized();
        booleans.put("a", true);
        check(booleans.allSatisfyKeyValue((key, value) -> value),
                booleans.allSatisfyKeyValue((key, value) -> !value), "boolean");

        var bytes = new ObjectByteHashMap<String>().asSynchronized();
        bytes.put("a", (byte) 1);
        check(bytes.allSatisfyKeyValue((key, value) -> value == 1),
                bytes.allSatisfyKeyValue((key, value) -> value == 2), "byte");

        var chars = new ObjectCharHashMap<String>().asSynchronized();
        chars.put("a", 'x');
        check(chars.allSatisfyKeyValue((key, value) -> value == 'x'),
                chars.allSatisfyKeyValue((key, value) -> value == 'y'), "char");

        var doubles = new ObjectDoubleHashMap<String>().asSynchronized();
        doubles.put("a", 1.0);
        check(doubles.allSatisfyKeyValue((key, value) -> value == 1.0),
                doubles.allSatisfyKeyValue((key, value) -> value == 2.0), "double");

        var floats = new ObjectFloatHashMap<String>().asSynchronized();
        floats.put("a", 1.0f);
        check(floats.allSatisfyKeyValue((key, value) -> value == 1.0f),
                floats.allSatisfyKeyValue((key, value) -> value == 2.0f), "float");

        var longs = new ObjectLongHashMap<String>().asSynchronized();
        longs.put("a", 1L);
        check(longs.allSatisfyKeyValue((key, value) -> value == 1L),
                longs.allSatisfyKeyValue((key, value) -> value == 2L), "long");

        var shorts = new ObjectShortHashMap<String>().asSynchronized();
        shorts.put("a", (short) 1);
        check(shorts.allSatisfyKeyValue((key, value) -> value == 1),
                shorts.allSatisfyKeyValue((key, value) -> value == 2), "short");

        var ints = new ObjectIntHashMap<String>().asSynchronized();
        check(ints.allSatisfyKeyValue((key, value) -> false), false, "int, empty");
        ints.put("a", 1);
        ints.put("b", 2);
        check(ints.allSatisfyKeyValue((key, value) -> key.equals("a") == (value == 1)),
                ints.allSatisfyKeyValue((key, value) -> value == 1), "int, two pairs");
    }

    private static void check(boolean all, boolean notAll, String what) {
        if (!all || notAll) {
            throw new AssertionError(what + ": " + all + " " + notAll);
        }
    }
}
