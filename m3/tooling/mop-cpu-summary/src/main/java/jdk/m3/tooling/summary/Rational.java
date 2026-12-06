// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.summary;

import java.math.BigInteger;

/**
 * Exact non-negative rational ({@code fractions.Fraction} subset) for byte-stable rank fusion.
 *
 * @param numerator reduced numerator
 * @param denominator reduced positive denominator
 */
public record Rational(BigInteger numerator, BigInteger denominator) implements Comparable<Rational> {
    /** Zero. */
    public static final Rational ZERO = new Rational(BigInteger.ZERO, BigInteger.ONE);

    /** Reduces to lowest terms. */
    public Rational {
        if (denominator.signum() <= 0) {
            throw new IllegalArgumentException("denominator must be positive");
        }
        BigInteger g = numerator.gcd(denominator);
        if (!g.equals(BigInteger.ONE) && g.signum() != 0) {
            numerator = numerator.divide(g);
            denominator = denominator.divide(g);
        }
    }

    /** @return {@code Fraction(n, d)} */
    public static Rational of(long n, long d) {
        return new Rational(BigInteger.valueOf(n), BigInteger.valueOf(d));
    }

    /** @return the exact sum */
    public Rational add(Rational o) {
        return new Rational(numerator.multiply(o.denominator).add(o.numerator.multiply(denominator)),
                denominator.multiply(o.denominator));
    }

    /** @return {@code float(self)}, correctly rounded */
    public double toDouble() {
        return PyFloat.divide(numerator, denominator);
    }

    @Override
    public int compareTo(Rational o) {
        return numerator.multiply(o.denominator).compareTo(o.numerator.multiply(denominator));
    }
}
