// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * CPython float semantics: {@code repr}, {@code round(x, n)}, {@code format(x, ".nf")}, the
 * compensated builtin {@code sum()} of CPython 3.12+, and correctly rounded integer division.
 *
 * <p>Adapted from {@code jdk.m3.tooling.summary.PyFloat} (branch mop/cpu-summary-java-20261206,
 * commit edbbd81d, Apache-2.0), whose outputs were byte-checked against CPython over 299,958 doubles.
 */
public final class PyFloat {
    private PyFloat() { }

    /** @return {@code json.dumps(x)} text: {@code NaN}, {@code Infinity}, {@code -Infinity}, else repr */
    public static String json(double x) {
        if (Double.isNaN(x)) {
            return "NaN";
        }
        if (Double.isInfinite(x)) {
            return x > 0 ? "Infinity" : "-Infinity";
        }
        return reprPython(x);
    }

    /**
     * {@code repr(x)}: the shortest round-tripping digits laid out by CPython's rule (scientific iff
     * the decimal point position is {@code <= -4} or {@code > 16}); {@code nan}, {@code inf}.
     */
    public static String reprPython(double x) {
        if (Double.isNaN(x)) {
            return "nan";
        }
        if (Double.isInfinite(x)) {
            return x > 0 ? "inf" : "-inf";
        }
        if (x == 0.0) {
            return Double.doubleToRawLongBits(x) < 0 ? "-0.0" : "0.0";
        }
        BigDecimal shortest = shortestDigits(Math.abs(x));
        String digits = shortest.unscaledValue().toString();
        int decpt = digits.length() - shortest.scale();
        return (x < 0 ? "-" : "") + layout(digits, decpt);
    }

    private static BigDecimal shortestDigits(double x) {
        BigDecimal java = new BigDecimal(Double.toString(x)).stripTrailingZeros();
        if (java.precision() != 2) {
            return java;
        }
        BigDecimal exact = new BigDecimal(x);
        BigDecimal best = null;
        for (RoundingMode mode : new RoundingMode[] {RoundingMode.FLOOR, RoundingMode.CEILING}) {
            BigDecimal candidate = java.round(new MathContext(1, mode));
            if (candidate.signum() > 0 && Double.parseDouble(candidate.toString()) == x
                    && (best == null || candidate.subtract(exact).abs().compareTo(best.subtract(exact).abs()) < 0)) {
                best = candidate;
            }
        }
        return best == null ? java : best.stripTrailingZeros();
    }

    private static String layout(String digits, int decpt) {
        if (decpt <= -4 || decpt > 16) {
            int exp = decpt - 1;
            String mantissa = digits.length() == 1 ? digits : digits.charAt(0) + "." + digits.substring(1);
            String e = String.valueOf(Math.abs(exp));
            return mantissa + "e" + (exp < 0 ? "-" : "+") + (e.length() < 2 ? "0" + e : e);
        }
        if (decpt <= 0) {
            return "0." + "0".repeat(-decpt) + digits;
        }
        if (decpt >= digits.length()) {
            return digits + "0".repeat(decpt - digits.length()) + ".0";
        }
        return digits.substring(0, decpt) + "." + digits.substring(decpt);
    }

    /** {@code round(x, ndigits)}: exact binary value rounded half-even, then back to the nearest double. */
    public static double round(double x, long ndigits) {
        if (x == 0.0 || Double.isNaN(x) || Double.isInfinite(x)) {
            return x;
        }
        BigDecimal rounded = new BigDecimal(x).setScale((int) ndigits, RoundingMode.HALF_EVEN);
        double back = Double.parseDouble(rounded.toString());
        return back == 0.0 ? Math.copySign(0.0, x) : back;
    }

    /** @return {@code format(x, f".{decimals}f")} (exact value, half-even) */
    public static String fixed(double x, long decimals) {
        String body = new BigDecimal(Math.abs(x)).setScale((int) decimals, RoundingMode.HALF_EVEN).toPlainString();
        return (Math.copySign(1.0, x) < 0 ? "-" : "") + body;
    }

    /** {@code n / d} for non-negative integers, correctly rounded to the nearest double (ties to even). */
    public static double divide(BigInteger n, BigInteger d) {
        if (n.signum() == 0) {
            return 0.0;
        }
        int shift = 60 - (n.bitLength() - d.bitLength());
        BigInteger nn = shift >= 0 ? n.shiftLeft(shift) : n;
        BigInteger dd = shift >= 0 ? d : d.shiftLeft(-shift);
        BigInteger[] qr = nn.divideAndRemainder(dd);
        BigInteger q = qr[0];
        int extra = q.bitLength() - 53;
        BigInteger mantissa = q.shiftRight(extra);
        BigInteger rest = q.subtract(mantissa.shiftLeft(extra));
        int cmp = rest.compareTo(BigInteger.ONE.shiftLeft(extra - 1));
        boolean sticky = qr[1].signum() != 0;
        if (cmp > 0 || cmp == 0 && (sticky || mantissa.testBit(0))) {
            mantissa = mantissa.add(BigInteger.ONE);
        }
        return Math.scalb(mantissa.doubleValue(), extra - shift);
    }

    /**
     * CPython 3.12+ builtin {@code sum()} over floats: Neumaier compensated summation, with the
     * compensation added once at the end when it is non-zero and finite.
     */
    public static final class Sum {
        private double total;
        private double compensation;

        /** Adds one float item. */
        public void add(double x) {
            double t = total + x;
            if (Math.abs(total) >= Math.abs(x)) {
                compensation += (total - t) + x;
            } else {
                compensation += (x - t) + total;
            }
            total = t;
        }

        /** @return the builtin {@code sum()} result */
        public double value() {
            if (compensation != 0.0 && Double.isFinite(compensation)) {
                return total + compensation;
            }
            return total;
        }
    }
}
