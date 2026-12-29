/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 */

/*
 * @test
 * @summary A line, chunk or char is delivered once, also after the action threw an exception
 * @run main LineActionThrows
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage LineActionThrows
 */

import java.util.ArrayList;
import java.util.List;
import java.util.Spliterator;
import java.util.function.Supplier;
import java.util.stream.Stream;

public class LineActionThrows {
    public static void main(String[] args) {
        // Made at run time: only such a text gets the M3 storage when the VM uses it.
        String text = new String("a\nb\r\nc\n\nd".toCharArray());
        check("lines", text::lines, "a", "b", "c", "", "d");
        check("linesWithSeparators", text::linesWithSeparators,
                "a\n", "b\r\n", "c\n", "\n", "d");
        check("splitInclusive", () -> text.splitInclusive("\n"),
                "a\n", "b\r\n", "c\n", "\n", "d");
        checkChars(text);
    }

    /** A bulk traversal of chars that an action ended does not deliver its units again. */
    private static void checkChars(String text) {
        for (int thrower = 0; thrower < text.length(); thrower++) {
            Spliterator.OfInt units = text.chars().spliterator();
            List<Integer> seen = new ArrayList<>();
            int last = thrower;
            try {
                units.forEachRemaining((int unit) -> {
                    seen.add(unit);
                    if (seen.size() > last) {
                        throw new IllegalStateException();
                    }
                });
                throw new AssertionError("the exception of the action was lost");
            } catch (IllegalStateException expected) {
                units.forEachRemaining((int unit) -> seen.add(unit));
            }
            List<Integer> all = text.chars().boxed().toList();
            equal("chars after a throw at " + thrower, all.subList(0, thrower + 1), seen);
        }
    }

    private static void check(String label, Supplier<Stream<String>> source, String... parts) {
        List<String> all = List.of(parts);
        equal(label, all, rest(source.get().spliterator()));
        for (int thrower = 0; thrower < parts.length; thrower++) {
            equal(label + " after a throw at " + thrower,
                    all.subList(thrower + 1, parts.length), afterThrow(source, thrower));
        }
        equal(label + " nested", all, nested(source.get().spliterator()));
    }

    private static List<String> afterThrow(Supplier<Stream<String>> source, int thrower) {
        Spliterator<String> parts = source.get().spliterator();
        for (int index = 0; index < thrower; index++) {
            parts.tryAdvance(part -> { });
        }
        try {
            parts.tryAdvance(part -> {
                throw new IllegalStateException(part);
            });
            throw new AssertionError("the exception of the action was lost");
        } catch (IllegalStateException expected) {
            return rest(parts);
        }
    }

    /** Each action records its part and then advances again itself. */
    private static List<String> nested(Spliterator<String> parts) {
        List<String> seen = new ArrayList<>();
        while (parts.tryAdvance(part -> {
            seen.add(part);
            parts.tryAdvance(seen::add);
        })) { }
        return seen;
    }

    private static List<String> rest(Spliterator<String> parts) {
        List<String> seen = new ArrayList<>();
        parts.forEachRemaining(seen::add);
        return seen;
    }

    private static void equal(String label, List<?> expected, List<?> actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }
}
