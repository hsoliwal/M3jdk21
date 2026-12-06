// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * CPython float semantics used by the retrieval ports: {@code repr(x)} (the JSON text of a float) and
 * {@code round(x, n)}. Same algorithm as {@code jdk.m3.tooling.summary.PyFloat} (mop-cpu-summary).
 */
public final class PyFloat {
    private PyFloat() { }

    /**
     * {@code repr(x)}: shortest round-tripping digits laid out by CPython's rule (scientific iff the
     * decimal point position is {@code <= -4} or {@code > 16}).
     *
     * @param x value
     * @return CPython text
     */
    public static String repr(double x) {
        if (Double.isNaN(x)) {
            return "NaN";
        }
        if (Double.isInfinite(x)) {
            return x > 0 ? "Infinity" : "-Infinity";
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

    /**
     * {@code round(x, ndigits)}: the exact binary value rounded half-even to {@code ndigits} decimals, then
     * correctly rounded back to a double (sign of zero preserved).
     *
     * @param x value
     * @param ndigits decimals
     * @return rounded value
     */
    public static double round(double x, int ndigits) {
        if (x == 0.0 || Double.isNaN(x) || Double.isInfinite(x)) {
            return x;
        }
        BigDecimal rounded = new BigDecimal(x).setScale(ndigits, RoundingMode.HALF_EVEN);
        double back = Double.parseDouble(rounded.toString());
        return back == 0.0 ? Math.copySign(0.0, x) : back;
    }
}
