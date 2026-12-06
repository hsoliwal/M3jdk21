// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * {@code fractions.Fraction}: exact rationals in lowest terms (denominator positive), arithmetic with ints and
 * fractions, comparisons with ints/floats (exact), {@code float()} correctly rounded like CPython's
 * {@code numerator / denominator} ({@link PyFloat#divide}, from lane J3's {@code Rational}/{@code PyFloat}).
 */
public final class PyFraction extends Number implements PyObject {
    private static final long serialVersionUID = 1L;
    private final BigInteger num;
    private final BigInteger den;

    private PyFraction(BigInteger num, BigInteger den) {
        if (den.signum() == 0) {
            throw PyError.of("ZeroDivisionError", "Fraction(" + num + ", 0)");
        }
        if (den.signum() < 0) {
            num = num.negate();
            den = den.negate();
        }
        BigInteger g = num.gcd(den);
        if (g.signum() != 0 && !g.equals(BigInteger.ONE)) {
            num = num.divide(g);
            den = den.divide(g);
        }
        this.num = num;
        this.den = den;
    }

    /** @return {@code Fraction(n)} */
    public static PyFraction of(long n) {
        return new PyFraction(BigInteger.valueOf(n), BigInteger.ONE);
    }

    /** @return {@code Fraction(n, d)} */
    public static PyFraction of(long n, long d) {
        return new PyFraction(BigInteger.valueOf(n), BigInteger.valueOf(d));
    }

    /** @return {@code o} as a fraction (int, bool, Fraction, finite float), or null */
    static PyFraction from(Object o) {
        if (o instanceof PyFraction f) {
            return f;
        }
        if (Py.isInt(o) || o instanceof Boolean) {
            return new PyFraction(Py.big(o), BigInteger.ONE);
        }
        if (o instanceof Double d && Double.isFinite(d)) {
            BigDecimal b = new BigDecimal(d);
            return b.scale() > 0 ? new PyFraction(b.unscaledValue(), BigInteger.TEN.pow(b.scale()))
                    : new PyFraction(b.toBigIntegerExact(), BigInteger.ONE);
        }
        return null;
    }

    private static PyFraction need(Object o, String op, Object a, Object b) {
        PyFraction f = from(o);
        if (f == null || o instanceof Double) {
            throw PyError.of("TypeError", "unsupported operand type(s) for " + op + ": '" + Py.typeName(a) + "' and '"
                    + Py.typeName(b) + "'");
        }
        return f;
    }

    /** @return {@code a + b} (fraction or int operands) */
    public static PyFraction add(Object a, Object b) {
        PyFraction x = need(a, "+", a, b);
        PyFraction y = need(b, "+", a, b);
        return new PyFraction(x.num.multiply(y.den).add(y.num.multiply(x.den)), x.den.multiply(y.den));
    }

    /** @return {@code a - b} */
    public static PyFraction sub(Object a, Object b) {
        PyFraction x = need(a, "-", a, b);
        PyFraction y = need(b, "-", a, b);
        return new PyFraction(x.num.multiply(y.den).subtract(y.num.multiply(x.den)), x.den.multiply(y.den));
    }

    /** @return {@code a * b} */
    public static PyFraction mul(Object a, Object b) {
        PyFraction x = need(a, "*", a, b);
        PyFraction y = need(b, "*", a, b);
        return new PyFraction(x.num.multiply(y.num), x.den.multiply(y.den));
    }

    /** @return {@code a / b} */
    public static PyFraction div(Object a, Object b) {
        PyFraction x = need(a, "/", a, b);
        PyFraction y = need(b, "/", a, b);
        if (y.num.signum() == 0) {
            throw PyError.of("ZeroDivisionError", "Fraction(" + x.num.multiply(y.den) + ", 0)");
        }
        return new PyFraction(x.num.multiply(y.den), x.den.multiply(y.num));
    }

    /** @return {@code -self} */
    public PyFraction neg() {
        return new PyFraction(num.negate(), den);
    }

    /** @return the exact comparison of two rationals */
    static int compare(PyFraction a, PyFraction b) {
        return a.num.multiply(b.den).compareTo(b.num.multiply(a.den));
    }

    /** @return {@code float(self)}: numerator / denominator, correctly rounded */
    @Override
    public double doubleValue() {
        if (num.signum() == 0) {
            return 0.0;
        }
        double q = PyFloat.divide(num.abs(), den);
        return num.signum() < 0 ? -q : q;
    }

    @Override public int intValue() {
        return num.divide(den).intValue();
    }

    @Override public long longValue() {
        return num.divide(den).longValue();
    }

    @Override public float floatValue() {
        return (float) doubleValue();
    }

    @Override public boolean equals(Object o) {
        return o instanceof PyFraction f && f.num.equals(num) && f.den.equals(den);
    }

    @Override public int hashCode() {
        return num.hashCode() * 31 + den.hashCode();
    }

    @Override public String pyRepr() {
        return "Fraction(" + num + ", " + den + ")";
    }

    @Override public String pyStr() {
        return den.equals(BigInteger.ONE) ? num.toString() : num + "/" + den;
    }

    @Override public String pyTypeName() {
        return "Fraction";
    }
}
