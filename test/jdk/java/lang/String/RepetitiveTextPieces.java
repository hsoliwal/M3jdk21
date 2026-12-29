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
 * @summary Joining many equal pieces cut from one text stays fast and keeps one
 *          storage owner per sequence of pieces
 * @modules java.base/java.lang:+open
 * @run main/othervm RepetitiveTextPieces
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      RepetitiveTextPieces
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      -XX:-CompactStrings RepetitiveTextPieces
 */

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

public class RepetitiveTextPieces {
    private static final int PAIRS = 8_000;
    /** The work takes a few seconds; comparing every pair of equal pieces takes ten minutes. */
    private static final long LIMIT_MILLIS =
            (long) (60_000 * Double.parseDouble(System.getProperty("test.timeout.factor", "1")));

    public static void main(String[] args) throws Exception {
        String latin1 = "ab".repeat(PAIRS);
        String utf16 = "\u4e00b".repeat(PAIRS);
        within("replace char", "xb".repeat(PAIRS), () -> latin1.replace('a', 'x'));
        within("replace UTF-16 char", "\u4e01b".repeat(PAIRS),
                () -> utf16.replace('\u4e00', '\u4e01'));
        within("replace text", "cdb".repeat(PAIRS), () -> latin1.replace("a", "cd"));
        within("join slices", "[b]".repeat(PAIRS), () -> joinedSlices(latin1));
        sameOwnerForSamePieces(fresh(latin1));
        sameOwnerForSamePieces(fresh(utf16));
    }

    private static String joinedSlices(String text) {
        List<String> parts = new ArrayList<>(PAIRS);
        for (int index = 1; index < text.length(); index += 2) {
            parts.add("[" + text.substring(index, index + 1) + "]");
        }
        return String.join("", parts);
    }

    private static void within(String label, String expected, Supplier<String> work)
            throws InterruptedException {
        AtomicReference<Object> result = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try {
                result.set(work.get());
            } catch (Throwable failure) {
                result.set(failure);
            }
        }, label);
        worker.setDaemon(true);
        worker.start();
        worker.join(LIMIT_MILLIS);
        if (worker.isAlive()) {
            throw new AssertionError(label + " still runs after " + LIMIT_MILLIS + " ms");
        }
        check(expected.equals(result.get()), label);
    }

    /** The grouping of the pieces does not matter; pieces from other offsets stay distinct. */
    private static void sameOwnerForSamePieces(String text) throws Exception {
        String first = text.substring(1, 2);
        String second = text.substring(3, 4);
        String third = text.substring(5, 6);
        String left = first.concat(second).concat(third);
        String right = first.concat(second.concat(third));
        String moved = first.concat(second).concat(text.substring(7, 8));
        check(left.equals("bbb") && right.equals("bbb") && moved.equals("bbb"), "pieces");
        if (owner(left) != null) {
            check(owner(left) == owner(right), "one owner for one sequence of pieces");
            check(owner(left) != owner(moved), "another owner for a piece from elsewhere");
        }
    }

    private static Object owner(String text) throws Exception {
        Field storage = String.class.getDeclaredField("m3");
        storage.setAccessible(true);
        Object value = storage.get(text);
        if (value == null) return null;
        Field owner = value.getClass().getDeclaredField("owner");
        owner.setAccessible(true);
        return owner.get(value);
    }

    private static String fresh(String text) {
        return new String(text.toCharArray());
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
