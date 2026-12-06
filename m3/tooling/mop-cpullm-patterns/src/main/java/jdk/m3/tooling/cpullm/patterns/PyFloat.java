// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * CPython {@code float.__repr__}. Subset ({@code repr} and its helpers) copied from
 * {@code jdk.m3.tooling.summary.PyFloat} (branch {@code mop/cpu-summary-java-20261206}, commit
 * {@code edbbd81d}, Lane J3); the summary lane cross-checked it on 299,958 doubles against CPython.
 */
public final class PyFloat {
    private PyFloat() { }

    /**
     * {@code json.dumps(x)} for a double: the shortest round-tripping digits laid out by CPython's
     * rule (scientific iff the decimal point position is {@code <= -4} or {@code > 16});
     * non-finite values use the JSON spellings {@code NaN}, {@code Infinity}, {@code -Infinity}.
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

    /**
     * {@code repr(x)} / {@code str(x)} of a Python float: as {@link #repr(double)}, but non-finite
     * values are {@code nan}, {@code inf} and {@code -inf}.
     *
     * @param x value
     * @return CPython text
     */
    public static String pyRepr(double x) {
        if (Double.isNaN(x)) {
            return "nan";
        }
        if (Double.isInfinite(x)) {
            return x > 0 ? "inf" : "-inf";
        }
        return repr(x);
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
}
