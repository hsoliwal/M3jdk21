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
 * @test
 * @summary A String method stays usable if its first use overflowed the stack; the VM
 *          also starts with M3 String storage and without compact strings
 * @run main/othervm -Xss512k StringAfterStackOverflow indexOf
 * @run main/othervm -Xss512k StringAfterStackOverflow lastIndexOf
 * @run main/othervm -Xss512k StringAfterStackOverflow builder
 * @run main/othervm -Xss512k StringAfterStackOverflow toCharArray
 * @run main/othervm -Xss512k StringAfterStackOverflow split
 * @run main/othervm -Xss512k StringAfterStackOverflow matches
 * @run main/othervm -Xss512k StringAfterStackOverflow replaceAll
 * @run main/othervm -Xss512k -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      -XX:-CompactStrings StringAfterStackOverflow indexOf
 * @run main/othervm -Xss512k -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      StringAfterStackOverflow split
 */

import java.util.function.IntSupplier;
import java.util.regex.Pattern;

public class StringAfterStackOverflow {
    private static final String TEXT = "0123456789 jumps over the lazy dog 0123456789";
    private static final String WORDS = "jumps over the lazy";
    private static final StringBuilder BUILDER = new StringBuilder(TEXT);
    private static boolean used;

    public static void main(String[] args) {
        switch (args[0]) {
            case "indexOf" -> test(() -> TEXT.indexOf(WORDS), 11);
            case "lastIndexOf" -> test(() -> TEXT.lastIndexOf(WORDS), 11);
            case "builder" -> test(() -> BUILDER.indexOf(WORDS), 11);
            case "toCharArray" -> test(() -> TEXT.toCharArray().length, 45);
            // Pattern is in use before each regex case, so the case checks what String adds.
            case "split" -> {
                Pattern.compile(" +").split(TEXT);
                test(() -> TEXT.split(" +").length, 7);
            }
            case "matches" -> {
                Pattern.matches("0.*9", TEXT);
                test(() -> TEXT.matches("0.*9") ? 1 : 0, 1);
            }
            case "replaceAll" -> {
                Pattern.compile(" +").matcher(TEXT).replaceAll("_");
                test(() -> TEXT.replaceAll(" +", "_").indexOf("jumps_over"), 11);
            }
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    private static void test(IntSupplier method, int expected) {
        overflow(method);
        int result = method.getAsInt();
        if (result != expected) {
            throw new AssertionError(result + " instead of " + expected);
        }
    }

    /** Calls the method in each frame, the deepest first, until it has enough stack. */
    private static void overflow(IntSupplier method) {
        try {
            overflow(method);
        } catch (StackOverflowError expected) {
            // The method is tried below and in the frames above.
        }
        if (!used) {
            try {
                method.getAsInt();
                used = true;
            } catch (StackOverflowError | NoClassDefFoundError expected) {
                // Not enough stack yet, or already unusable; test() finds out.
            }
        }
    }
}
