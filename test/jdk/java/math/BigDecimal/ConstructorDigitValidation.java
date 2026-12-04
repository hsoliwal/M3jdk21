/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * SPDX-License-Identifier: GPL-2.0-only
 */

/*
 * @test
 * @summary BigDecimal parsing must validate every exponent digit and require a significand digit
 * @run main ConstructorDigitValidation
 */

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;

public class ConstructorDigitValidation {
    private static int checks;

    public static void main(String[] args) {
        rejectedExponentTails();
        requiredSignificandDigits();
        exactScaleBoundaries();
        ordinaryValuesAndRounding();
        nullAndBounds();
        System.out.println("ConstructorDigitValidation passed " + checks + " checks");
    }

    private static void rejectedExponentTails() {
        for (int zeros : new int[] {0, 1, 30, 31, 398, 399, 400, 401, 4096}) {
            for (String sign : new String[] {"", "+", "-"}) {
                for (String exponentSign : new String[] {"", "+", "-"}) {
                    for (String tail : new String[] {"0", "1", "0000000000001"}) {
                        for (String bound : new String[] {"2147483647", "2147483648"}) {
                            rejected(sign + "0." + "0".repeat(zeros) + "1e"
                                    + exponentSign + bound + tail);
                        }
                    }
                }
            }
        }
        rejected("0." + "0".repeat(100_000) + "1e21474836470");
        rejected("1e2147483647" + "0".repeat(100_000));
        rejected("0." + "0".repeat(400) + "0e21474836470");
    }

    private static void requiredSignificandDigits() {
        for (int zeros : new int[] {0, 1, 28, 29, 30, 31, 32, 396, 397, 398, 399, 400, 401, 4096}) {
            for (String sign : new String[] {"", "+", "-"}) {
                for (String exponentSign : new String[] {"", "+", "-"}) {
                    String exponent = "E" + exponentSign + "0".repeat(zeros) + "1";
                    rejected(sign + "." + exponent);
                    rejected(sign + exponent);
                    long power = "-".equals(exponentSign) ? -1 : 1;
                    accepted(sign + "0." + exponent, BigDecimal.valueOf(0, (int) -power));
                    accepted(sign + ".0" + exponent, BigDecimal.valueOf(0, (int) (1 - power)));
                    accepted(sign + "00." + exponent, BigDecimal.valueOf(0, (int) -power));
                    accepted(sign + ".00" + exponent, BigDecimal.valueOf(0, (int) (2 - power)));
                }
            }
        }
    }

    private static void exactScaleBoundaries() {
        long[] powers = {0, 1, -1, Integer.MAX_VALUE - 1L, Integer.MAX_VALUE,
                Integer.MAX_VALUE + 1L, Integer.MAX_VALUE + 2L,
                Integer.MIN_VALUE + 1L, Integer.MIN_VALUE};
        for (int fraction : new int[] {0, 1, 2, 399, 400, 401, 4096}) {
            for (long power : powers) {
                for (String sign : new String[] {"", "+", "-"}) {
                    String mantissa = fraction == 0 ? "1" : "0." + "0".repeat(fraction - 1) + "1";
                    String literal = sign + "0".repeat(400) + mantissa + "e" + power;
                    long scale = (long) fraction - power;
                    if (scale < Integer.MIN_VALUE || scale > Integer.MAX_VALUE) {
                        rejected(literal);
                    } else {
                        BigInteger unscaled = "-".equals(sign) ? BigInteger.ONE.negate() : BigInteger.ONE;
                        accepted(literal, new BigDecimal(unscaled, (int) scale));
                    }
                }
            }
        }
        accepted("0.1e" + "0".repeat(400) + "2147483648",
                BigDecimal.valueOf(1, -Integer.MAX_VALUE));
        accepted("0.1e" + "0".repeat(400) + "2147483649",
                BigDecimal.valueOf(1, Integer.MIN_VALUE));
        accepted("1e-" + "0".repeat(400) + "2147483647",
                BigDecimal.valueOf(1, Integer.MAX_VALUE));
    }

    private static void ordinaryValuesAndRounding() {
        String literal = "0".repeat(400) + "12.3456789e50";
        BigDecimal expected = BigDecimal.valueOf(123456789, -43);
        accepted(literal, expected);
        for (RoundingMode mode : RoundingMode.values()) {
            for (int precision : new int[] {1, 7, 9, 34}) {
                MathContext context = new MathContext(precision, mode);
                if (mode == RoundingMode.UNNECESSARY && precision < 9) {
                    expect(ArithmeticException.class, () -> new BigDecimal(literal, context));
                    expect(ArithmeticException.class,
                            () -> new BigDecimal(literal.toCharArray(), 0, literal.length(), context));
                } else {
                    equal(new BigDecimal(literal, context), expected.round(context), literal);
                    equal(new BigDecimal(literal.toCharArray(), 0, literal.length(), context),
                            expected.round(context), literal);
                }
            }
        }
        String unicode = literal.replace('0', '\u0660').replace('1', '\u0661');
        accepted(unicode, expected);
        accepted("-" + "0".repeat(400) + ".00e+1", BigDecimal.valueOf(0, 1));
        rejected("0".repeat(400) + "1e\ud800");
        rejected("0".repeat(400) + "1e\udc00");
        rejected("0".repeat(400) + "1e1\u0000");
        rejected("0".repeat(400) + "1e1 ");
    }

    private static void nullAndBounds() {
        expect(NullPointerException.class, () -> new BigDecimal((String) null));
        expect(NullPointerException.class, () -> new BigDecimal((char[]) null));
        expect(NullPointerException.class, () -> new BigDecimal("0".repeat(400) + "1", null));
        char[] input = ("0".repeat(400) + "1").toCharArray();
        for (int[] range : new int[][] {{-1, input.length}, {0, -1}, {1, input.length},
                {Integer.MAX_VALUE, 1}, {1, Integer.MAX_VALUE}, {0, 0}}) {
            expect(NumberFormatException.class, () -> new BigDecimal(input, range[0], range[1]));
            expect(NumberFormatException.class,
                    () -> new BigDecimal(input, range[0], range[1], MathContext.UNLIMITED));
        }
    }

    private static BigDecimal construct(String literal, int mode) {
        char[] chars = literal.toCharArray();
        char[] surrounded = ("x" + literal + "y").toCharArray();
        return switch (mode) {
            case 0 -> new BigDecimal(literal);
            case 1 -> new BigDecimal(literal, MathContext.UNLIMITED);
            case 2 -> new BigDecimal(chars);
            case 3 -> new BigDecimal(chars, MathContext.UNLIMITED);
            case 4 -> new BigDecimal(surrounded, 1, chars.length);
            default -> new BigDecimal(surrounded, 1, chars.length, MathContext.UNLIMITED);
        };
    }

    private static void accepted(String literal, BigDecimal expected) {
        for (int mode = 0; mode < 6; mode++) {
            equal(construct(literal, mode), expected, literal);
        }
    }

    private static void rejected(String literal) {
        for (int mode = 0; mode < 6; mode++) {
            final int constructor = mode;
            expect(NumberFormatException.class, () -> construct(literal, constructor));
        }
    }

    private static void equal(BigDecimal actual, BigDecimal expected, String input) {
        checks++;
        if (!actual.equals(expected) || actual.precision() != expected.precision()) {
            throw new AssertionError("Length " + input.length() + ": expected " + expected + ", got " + actual);
        }
    }

    private static void expect(Class<? extends RuntimeException> type, Runnable operation) {
        checks++;
        try {
            operation.run();
        } catch (RuntimeException failure) {
            if (failure.getClass() == type) {
                return;
            }
            throw new AssertionError("Expected " + type.getName() + ", got " + failure, failure);
        }
        throw new AssertionError("Expected " + type.getName());
    }
}
