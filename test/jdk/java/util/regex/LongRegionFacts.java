/*
 * Copyright (c) 2026, Hitesh Soliwal and Contributors to the Synexia Project.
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
/*
 * @test
 * @summary One search of a long String must not build the trigram facts of the whole region
 * @modules java.base/java.util.regex:+open
 * @run main LongRegionFacts
 */

import java.lang.reflect.Field;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class LongRegionFacts {
    private static final String WORDS =
            "lorem ipsum, dolor sit amet; consectetur adipiscing elit abc ";

    public static void main(String[] args) throws Exception {
        Field facts = Matcher.class.getDeclaredField("m3TqFacts");
        facts.setAccessible(true);
        Pattern[] patterns = {
            Pattern.compile("abc", Pattern.LITERAL),
            Pattern.compile("abd", Pattern.LITERAL),
            Pattern.compile("consectetur adipiscing elit abc lorem ipsum, dolor sit"),
            Pattern.compile("consectetur adipiscing elit abc lorem ipsum, dolor sat")
        };
        for (int length : new int[] {1_024, 1_025, 5_000, 32_768}) {
            String text = new StringBuilder(WORDS.repeat(600)).substring(0, length);
            for (Pattern pattern : patterns) {
                Matcher string = pattern.matcher(text);
                Matcher builder = pattern.matcher(new StringBuilder(text));
                for (int from = 0; from + 1_024 < length; from += 1_500) {
                    string.region(from, length);
                    builder.region(from, length);
                    String message = pattern + " from " + from + " to " + length;
                    boolean found = builder.find();
                    check(string.find() == found, message);
                    check(!found || string.start() == builder.start(), message + ", start");
                    // A matcher that searched the whole of an M3-backed String may keep that
                    // String's own facts, built once per canonical owner and shared, across
                    // region(); it must not build facts of its own for a long region.
                    Object held = facts.get(string);
                    if (held != null) {
                        Matcher whole = pattern.matcher(text);
                        whole.find();
                        check(facts.get(whole) == held, message + ": facts of a long region");
                    }
                }
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
