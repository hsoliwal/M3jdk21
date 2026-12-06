// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * CPython {@code decimal} semantics on {@link BigDecimal}: construction from text, the correctly rounded
 * {@code Decimal.ln()} and fixed-point formatting. Arithmetic itself is {@link BigDecimal} with a
 * {@link MathContext}: libmpdec rounds each {@code + - * /} result correctly to the context precision, and so
 * does {@link BigDecimal}; the numeric values are therefore identical (only the stored exponent may differ,
 * which no caller observes).
 */
public final class PyDecimal {
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final Map<Integer, BigDecimal[]> CONSTANTS = new ConcurrentHashMap<>();

    private PyDecimal() { }

    /**
     * {@code Decimal(text)} restricted to finite values: whitespace stripped ({@code str.strip()}), every
     * {@code _} removed, Unicode decimal digits mapped to ASCII, then
     * {@code [sign] (digits [. [digits]] | . digits) [e [sign] digits]}.
     *
     * @param text decimal text
     * @return the exact value
     * @throws NumberFormatException for invalid or non-finite text
     */
    public static BigDecimal parseFinite(String text) {
        String s = PyText.strip(text);
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '_') {
                continue;
            }
            if (cp > 0x7f && Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER) {
                b.append((char) ('0' + Character.digit(cp, 10)));
            } else {
                b.appendCodePoint(cp);
            }
        }
        String a = b.toString();
        if (!a.matches("[+-]?([0-9]+(\\.[0-9]*)?|\\.[0-9]+)([eE][+-]?[0-9]+)?")) {
            throw new NumberFormatException("invalid decimal: " + text);
        }
        return new BigDecimal(a.startsWith("+") ? a.substring(1) : a);
    }

    /**
     * {@code format(value.quantize(Decimal("1E-<places>")), "f")} with {@code ROUND_HALF_EVEN}; a negative
     * value that rounds to zero keeps its sign, as {@code Decimal.quantize} does.
     *
     * @param value value
     * @param places decimal places
     * @return fixed-point text
     */
    public static String fixed(BigDecimal value, int places) {
        BigDecimal q = value.setScale(places, RoundingMode.HALF_EVEN);
        String t = q.toPlainString();
        return value.signum() < 0 && q.signum() == 0 ? "-" + t : t;
    }

    /**
     * {@code Decimal.ln()} under a context of {@code mc.getPrecision()} digits and {@code ROUND_HALF_EVEN}:
     * the correctly rounded natural logarithm. Ziv's strategy: evaluate with guard digits and an explicit
     * error bound, and widen the working precision until both ends of the bound round alike.
     *
     * @param x positive argument
     * @param mc result precision (rounding must be {@code HALF_EVEN})
     * @return {@code ln(x)} correctly rounded
     */
    public static BigDecimal ln(BigDecimal x, MathContext mc) {
        if (x.signum() <= 0) {
            throw new ArithmeticException("ln of non-positive value");
        }
        if (x.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ZERO;
        }
        for (int guard = 20; ; guard += 20) {
            int wp = mc.getPrecision() + guard;
            BigDecimal y = lnApprox(x, wp);
            BigDecimal err = y.abs().add(BigDecimal.ONE).movePointLeft(wp - 8);
            BigDecimal lo = y.subtract(err).round(mc);
            BigDecimal hi = y.add(err).round(mc);
            if (lo.compareTo(hi) == 0) {
                return y.round(mc);
            }
        }
    }

    /** ln(x) with absolute and relative error well below 10^-(wp-8) of max(1, |ln x|). */
    private static BigDecimal lnApprox(BigDecimal x, int wp) {
        MathContext w = new MathContext(wp + 10, RoundingMode.HALF_EVEN);
        if (x.compareTo(new BigDecimal("0.5")) >= 0 && x.compareTo(TWO) <= 0) {
            return atanhLn(x, w);
        }
        int k = x.precision() - x.scale() - 1;
        BigDecimal m = x.movePointLeft(k);
        int j = (int) Math.round(Math.log(m.doubleValue()) / Math.log(2));
        BigDecimal r = j >= 0 ? m.divide(TWO.pow(j)) : m.multiply(TWO.pow(-j));
        BigDecimal[] c = constants(wp + 10);
        return atanhLn(r, w).add(c[0].multiply(BigDecimal.valueOf(j), w), w)
                .add(c[1].multiply(BigDecimal.valueOf(k), w), w);
    }

    /** ln(r) = 2 atanh((r - 1) / (r + 1)) by its Taylor series. */
    private static BigDecimal atanhLn(BigDecimal r, MathContext w) {
        BigDecimal z = r.subtract(BigDecimal.ONE).divide(r.add(BigDecimal.ONE), w);
        return atanh(z, w).multiply(TWO, w);
    }

    private static BigDecimal atanh(BigDecimal z, MathContext w) {
        BigDecimal z2 = z.multiply(z, w);
        BigDecimal term = z;
        BigDecimal sum = z;
        BigDecimal eps = BigDecimal.ONE.movePointLeft(w.getPrecision() + 2);
        for (int n = 3; term.abs().compareTo(eps) > 0; n += 2) {
            term = term.multiply(z2, w);
            sum = sum.add(term.divide(BigDecimal.valueOf(n), w), w);
        }
        return sum;
    }

    /** @return {ln 2, ln 10} at {@code digits} digits (ln 2 = 2 atanh(1/3); ln 10 = 3 ln 2 + 2 atanh(1/9)) */
    private static BigDecimal[] constants(int digits) {
        return CONSTANTS.computeIfAbsent(digits, d -> {
            MathContext w = new MathContext(d + 10, RoundingMode.HALF_EVEN);
            BigDecimal ln2 = atanh(BigDecimal.ONE.divide(BigDecimal.valueOf(3), w), w).multiply(TWO, w);
            BigDecimal ln10 = ln2.multiply(BigDecimal.valueOf(3), w)
                    .add(atanh(BigDecimal.ONE.divide(BigDecimal.valueOf(9), w), w).multiply(TWO, w), w);
            return new BigDecimal[] {ln2, ln10};
        });
    }

    /**
     * {@code Decimal(n)}.
     *
     * @param n integer
     * @return the exact value
     */
    public static BigDecimal of(long n) {
        return new BigDecimal(BigInteger.valueOf(n));
    }
}
