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
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @summary The first number of a VM parsed at the edge of the stack, where the parse can fail
 *          with StackOverflowError, does not stop later parses of other numbers from working
 * @run main/othervm ParseAfterStackOverflow BigInteger 20
 * @run main/othervm ParseAfterStackOverflow BigInteger 450
 * @run main/othervm ParseAfterStackOverflow BigDecimal 20
 * @run main/othervm ParseAfterStackOverflow BigDecimal 450
 * @run main/othervm ParseAfterStackOverflow double
 */

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.util.function.Function;

public class ParseAfterStackOverflow {
    private static final String DOUBLE = "325.25";
    private static Function<String, Object> parse;
    private static String literal;
    private static int overflows;
    private static boolean firstParseEnded;

    public static void main(String[] args) throws InterruptedException {
        String first = args[0];
        int digits = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        // Ready the parsers of java.math on paths other than those of a decimal literal.
        check(new BigInteger("7".repeat(450), 16).signum(), 1);
        check(new BigDecimal(quartersLiteral(450).toCharArray(), 0, 453, new MathContext(1000)),
                quarters(450));
        switch (first) {
            case "BigInteger" -> {
                parse = BigInteger::new;
                literal = "7".repeat(digits);
            }
            case "BigDecimal" -> {
                parse = BigDecimal::new;
                literal = quartersLiteral(digits);
            }
            default -> {
                parse = Double::valueOf;
                literal = DOUBLE;
            }
        }

        Thread deep = new Thread(null, ParseAfterStackOverflow::recurse, "deep", 512 * 1024);
        deep.start();
        deep.join();
        if (overflows == 0) {
            throw new AssertionError("the first parse did not run at the edge of the stack");
        }
        System.out.println("first parse overflowed " + overflows + " times");

        for (int n : new int[] {20, 450}) {
            check(new BigInteger("7".repeat(n)), sevens(n));
            check(new BigInteger("7".repeat(n), 10), sevens(n));
            check(new BigDecimal(quartersLiteral(n)), quarters(n));
            check(new BigDecimal(quartersLiteral(n).toCharArray(), 0, n + 3), quarters(n));
        }
        if (!first.equals("double")) {
            // The JDK itself cannot parse doubles any more after the first such parse failed.
            check(Double.parseDouble(DOUBLE), 325.25);
            check(Float.parseFloat(DOUBLE), 325.25f);
        }
        System.out.println("PASS");
    }

    /**
     * Each frame on the way back from a stack overflow tries the first parse once more, until
     * one attempt ends otherwise.
     */
    private static void recurse() {
        try {
            recurse();
        } catch (StackOverflowError expected) {
            // try the parse in this frame
        }
        if (!firstParseEnded) {
            try {
                parse.apply(literal);
                firstParseEnded = true;
            } catch (StackOverflowError tooDeep) {
                overflows++;
            } catch (Throwable other) {
                firstParseEnded = true;
            }
        }
    }

    /** 77...7 with n sevens, computed without parsing a decimal literal. */
    private static BigInteger sevens(int n) {
        return BigInteger.TEN.pow(n).subtract(BigInteger.ONE)
                .divide(BigInteger.valueOf(9)).multiply(BigInteger.valueOf(7));
    }

    private static BigDecimal quarters(int n) {
        return new BigDecimal(sevens(n).multiply(BigInteger.valueOf(100))
                .add(BigInteger.valueOf(25)), 2);
    }

    private static String quartersLiteral(int n) {
        return "7".repeat(n) + ".25";
    }

    private static void check(Object actual, Object expected) {
        if (!actual.equals(expected)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }
}
