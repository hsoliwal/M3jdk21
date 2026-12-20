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
 * @summary Float.parseFloat and Double.parseDouble agree with the original converter around the
 *          ends of both ranges, and decide long literals out of range without a copy
 * @modules java.base/jdk.internal.math:open jdk.management
 * @run main FloatRangeTest
 */

import com.sun.management.ThreadMXBean;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.SplittableRandom;

public class FloatRangeTest {
    private static Method read;
    private static Method floatValue;
    private static Method doubleValue;
    private static int checks;

    public static void main(String[] args) throws Exception {
        Class<?> decimal = Class.forName("jdk.internal.math.FloatingDecimal");
        read = decimal.getDeclaredMethod("readJavaFormatString", String.class);
        read.setAccessible(true);
        floatValue = read.getReturnType().getMethod("floatValue");
        floatValue.setAccessible(true);
        doubleValue = read.getReturnType().getMethod("doubleValue");
        doubleValue.setAccessible(true);
        everyExponent(-90, 60);
        everyExponent(-370, -300);
        everyExponent(280, 330);
        halfwayValues();
        longLiterals();
        allocation();
        System.out.println(checks + " literals checked");
    }

    private static void everyExponent(int first, int last) throws Exception {
        SplittableRandom random = new SplittableRandom(20261217L);
        for (int exponent = first; exponent <= last; exponent++) {
            for (int digits = 1; digits <= 24; digits++) {
                StringBuilder number = new StringBuilder();
                number.append(random.nextInt(1, 10));
                while (number.length() < digits) number.append(random.nextInt(10));
                check(number + "e" + exponent);
                check("9".repeat(digits) + "e" + exponent);
                check("1" + "0".repeat(digits - 1) + "e" + exponent);
                number.insert(random.nextInt(number.length() + 1), '.');
                check(number + "e" + (exponent + digits) + "f");
                check("0.000" + number.toString().replace(".", "") + "E" + exponent);
            }
        }
    }

    /** Half of the smallest value and half a step above the largest one, and their neighbours. */
    private static void halfwayValues() throws Exception {
        BigDecimal low = BigDecimal.ONE.divide(new BigDecimal(BigInteger.TWO.pow(150)));
        BigDecimal high = new BigDecimal(BigInteger.ONE.shiftLeft(25).subtract(BigInteger.ONE)
                .shiftLeft(103));
        BigDecimal lowDouble = BigDecimal.ONE.divide(new BigDecimal(BigInteger.TWO.pow(1075)));
        BigDecimal highDouble = new BigDecimal(BigInteger.ONE.shiftLeft(54).subtract(BigInteger.ONE)
                .shiftLeft(970));
        for (BigDecimal middle : new BigDecimal[] {low, high, lowDouble, highDouble}) {
            for (int precision = 1; precision <= middle.precision() + 3; precision++) {
                BigDecimal step = BigDecimal.ONE.scaleByPowerOfTen(
                        middle.precision() - middle.scale() - precision);
                BigDecimal near = middle.round(new java.math.MathContext(precision));
                check(near.toString());
                check(near.add(step).toString());
                check(near.subtract(step).toString());
                check(near.unscaledValue() + "e" + -near.scale());
            }
        }
        require(Float.parseFloat(low.toString()) == 0.0f, "half of MIN_VALUE");
        require(Float.parseFloat(high.toString()) == Float.POSITIVE_INFINITY, "past MAX_VALUE");
        require(Double.parseDouble(lowDouble.toString()) == 0.0, "half of Double.MIN_VALUE");
        require(Double.parseDouble(highDouble.toString()) == Double.POSITIVE_INFINITY,
                "past Double.MAX_VALUE");
    }

    /** The parser stops counting an exponent at 1024, so long literals can look in range. */
    private static void longLiterals() throws Exception {
        for (int zeros : new int[] {18, 19, 20, 45, 64, 65, 300, 325, 334, 335, 343, 800, 1000,
                1023, 1100, 10300}) {
            for (String exponent : new String[] {"", "e30", "e-30", "e64", "e-64", "e1000",
                    "e-1000", "e1024", "e-1024", "e10240", "e-10240", "e99999", "e-99999"}) {
                check("0." + "0".repeat(zeros) + "123456789" + exponent);
                check("123456789" + "0".repeat(zeros) + exponent);
                check("123456789" + "0".repeat(zeros) + "1" + exponent);
            }
        }
    }

    /** The original converter copies the digits of a literal, the fast parser does not. */
    private static void allocation() {
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().threadId();
        String zeros = "0".repeat(100_000);
        for (String text : new String[] {"1" + zeros, "0." + zeros + "1"}) {
            double sum = Double.parseDouble(text) + Float.parseFloat(text);
            long before = threads.getThreadAllocatedBytes(thread);
            sum += Double.parseDouble(text) + Float.parseFloat(text);
            long allocated = threads.getThreadAllocatedBytes(thread) - before;
            require(sum == 0 || sum == Double.POSITIVE_INFINITY, "sum " + sum);
            require(allocated < 50_000, allocated + " bytes for " + text.length() + " characters");
        }
    }

    private static void check(String literal) throws Exception {
        for (String text : new String[] {literal, "-" + literal}) {
            float expected = (float) floatValue.invoke(read.invoke(null, text));
            float actual = Float.parseFloat(text);
            require(Float.floatToRawIntBits(actual) == Float.floatToRawIntBits(expected),
                    text + " gave " + actual + ", not " + expected);
            double expectedDouble = (double) doubleValue.invoke(read.invoke(null, text));
            double actualDouble = Double.parseDouble(text);
            require(Double.doubleToRawLongBits(actualDouble)
                            == Double.doubleToRawLongBits(expectedDouble),
                    text + " gave " + actualDouble + ", not " + expectedDouble);
        }
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
