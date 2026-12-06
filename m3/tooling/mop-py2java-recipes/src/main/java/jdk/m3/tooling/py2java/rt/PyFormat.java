// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/**
 * CPython's format-spec mini-language ({@code format(x, spec)}, f-string {@code {x:spec}}, {@code str.format})
 * and printf-style {@code %} formatting for str/int/float/bool. Float digits are the exact binary value
 * rounded half-even (CPython's correctly rounded dtoa).
 */
public final class PyFormat {
    private PyFormat() { }

    private record Spec(char fill, char align, char sign, boolean z, boolean alt, boolean zero, int width,
            char grouping, int precision, char type) { }

    private static Spec parse(String s) {
        int i = 0;
        char fill = ' ';
        char align = 0;
        if (s.length() >= 2 && "<>=^".indexOf(s.charAt(1)) >= 0) {
            fill = s.charAt(0);
            align = s.charAt(1);
            i = 2;
        } else if (!s.isEmpty() && "<>=^".indexOf(s.charAt(0)) >= 0) {
            align = s.charAt(0);
            i = 1;
        }
        char sign = 0;
        if (i < s.length() && "+- ".indexOf(s.charAt(i)) >= 0) {
            sign = s.charAt(i++);
        }
        boolean z = false;
        if (i < s.length() && s.charAt(i) == 'z') {
            z = true;
            i++;
        }
        boolean alt = false;
        if (i < s.length() && s.charAt(i) == '#') {
            alt = true;
            i++;
        }
        boolean zero = false;
        if (i < s.length() && s.charAt(i) == '0') {
            zero = true;
            i++;
        }
        int w = 0;
        int ws = i;
        while (i < s.length() && Character.isDigit(s.charAt(i))) {
            i++;
        }
        int width = i > ws ? Integer.parseInt(s.substring(ws, i)) : -1;
        char grouping = 0;
        if (i < s.length() && (s.charAt(i) == ',' || s.charAt(i) == '_')) {
            grouping = s.charAt(i++);
        }
        int precision = -1;
        if (i < s.length() && s.charAt(i) == '.') {
            int ps = ++i;
            while (i < s.length() && Character.isDigit(s.charAt(i))) {
                i++;
            }
            if (i == ps) {
                throw PyError.of("ValueError", "Format specifier missing precision");
            }
            precision = Integer.parseInt(s.substring(ps, i));
        }
        char type = 0;
        if (i < s.length()) {
            type = s.charAt(i++);
        }
        if (i != s.length()) {
            throw PyError.of("ValueError", "Invalid format specifier '" + s + "'");
        }
        if (zero && align == 0) {
            fill = '0';
            align = '=';
        }
        return new Spec(fill, align, sign, z, alt, zero, width + w, grouping, precision, type);
    }

    /** @return {@code format(value, spec)} */
    public static String format(Object value, String spec) {
        if (spec.isEmpty()) {
            return Py.str(value);
        }
        Spec sp = parse(spec);
        if (value instanceof String s) {
            if (sp.type != 0 && sp.type != 's') {
                throw PyError.of("ValueError", "Unknown format code '" + sp.type + "' for object of type 'str'");
            }
            String body = sp.precision >= 0 ? PyStr.slice(s, 0, sp.precision) : s;
            return pad("", body, sp, '<');
        }
        if (value instanceof Boolean b && sp.type == 0) {
            return pad("", b ? "True" : "False", sp, '<');
        }
        if (Py.isInt(value) || value instanceof Boolean) {
            if ("eEfFgG%".indexOf(sp.type) >= 0 && sp.type != 0) {
                return formatFloat(Py.toDouble(value), sp);
            }
            return formatInt(Py.big(value), sp);
        }
        if (value instanceof Double d) {
            return formatFloat(d, sp);
        }
        return pad("", Py.str(value), sp, '<');
    }

    private static String pad(String sign, String body, Spec sp, char dflt) {
        int len = PyStr.len(sign + body) > Integer.MAX_VALUE ? 0 : (int) PyStr.len(sign + body);
        if (sp.width <= len) {
            return sign + body;
        }
        int padding = sp.width - len;
        char align = sp.align == 0 ? dflt : sp.align;
        String f = String.valueOf(sp.fill);
        return switch (align) {
            case '<' -> sign + body + f.repeat(padding);
            case '^' -> f.repeat(padding / 2) + sign + body + f.repeat(padding - padding / 2);
            case '=' -> sign + f.repeat(padding) + body;
            default -> f.repeat(padding) + sign + body;
        };
    }

    private static String signOf(boolean negative, Spec sp) {
        if (negative) {
            return "-";
        }
        return sp.sign == '+' ? "+" : sp.sign == ' ' ? " " : "";
    }

    private static String group(String digits, char sep, int every) {
        if (sep == 0) {
            return digits;
        }
        StringBuilder b = new StringBuilder();
        int n = digits.length();
        for (int i = 0; i < n; i++) {
            if (i > 0 && (n - i) % every == 0) {
                b.append(sep);
            }
            b.append(digits.charAt(i));
        }
        return b.toString();
    }

    private static String formatInt(BigInteger v, Spec sp) {
        boolean neg = v.signum() < 0;
        BigInteger a = v.abs();
        String body;
        String prefix = "";
        switch (sp.type) {
            case 'b' -> {
                body = group(a.toString(2), sp.grouping, 4);
                prefix = sp.alt ? "0b" : "";
            }
            case 'o' -> {
                body = group(a.toString(8), sp.grouping, 4);
                prefix = sp.alt ? "0o" : "";
            }
            case 'x', 'X' -> {
                body = group(a.toString(16), sp.grouping, 4);
                body = sp.type == 'X' ? body.toUpperCase(java.util.Locale.ROOT) : body;
                prefix = sp.alt ? (sp.type == 'X' ? "0X" : "0x") : "";
            }
            case 'c' -> {
                body = PyStr.chr(v.longValueExact());
                neg = false;
            }
            case 'd', 'n', 0 -> body = group(a.toString(), sp.grouping, 3);
            default -> throw PyError.of("ValueError", "Unknown format code '" + sp.type + "' for object of type 'int'");
        }
        return padNumber(signOf(neg, sp) + prefix, body, sp);
    }

    private static String padNumber(String sign, String body, Spec sp) {
        if (sp.align == '=' && sp.fill == '0' && sp.grouping != 0 && sp.width > sign.length() + body.length()) {
            StringBuilder digits = new StringBuilder(body.replace(String.valueOf(sp.grouping), ""));
            int every = 3;
            while (sign.length() + group(digits.toString(), sp.grouping, every).length() < sp.width) {
                digits.insert(0, '0');
            }
            return sign + group(digits.toString(), sp.grouping, every);
        }
        return pad(sign, body, sp, '>');
    }

    private static String formatFloat(double d, Spec sp) {
        boolean neg = Math.copySign(1.0, d) < 0 && !Double.isNaN(d);
        double a = Math.abs(d);
        char type = sp.type;
        String body;
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            body = Double.isNaN(d) ? "nan" : "inf";
            body = Character.isUpperCase(type) ? body.toUpperCase(java.util.Locale.ROOT) : body;
            if (type == '%') {
                body = body + "%";
            }
            return pad(signOf(neg, sp), body, sp, '>');
        }
        int p = sp.precision;
        switch (type) {
            case 'f', 'F' -> body = fixed(a, p < 0 ? 6 : p, sp.alt);
            case '%' -> body = fixed(a * 100.0 == a * 100.0 ? new BigDecimal(a).multiply(BigDecimal.valueOf(100))
                    : BigDecimal.ZERO, p < 0 ? 6 : p, sp.alt) + "%";
            case 'e', 'E' -> {
                body = sci(new BigDecimal(a), p < 0 ? 6 : p, sp.alt);
                body = type == 'E' ? body.toUpperCase(java.util.Locale.ROOT) : body;
            }
            case 'g', 'G', 'n' -> {
                body = general(a, p < 0 ? 6 : p == 0 ? 1 : p, sp.alt, false);
                body = type == 'G' ? body.toUpperCase(java.util.Locale.ROOT) : body;
            }
            case 0 -> body = p < 0 ? PyFloat.reprPython(a) : general(a, p == 0 ? 1 : p, sp.alt, true);
            default -> throw PyError.of("ValueError", "Unknown format code '" + type + "' for object of type 'float'");
        }
        if (sp.z && neg && body.chars().noneMatch(ch -> ch >= '1' && ch <= '9')) {
            neg = false;
        }
        if (sp.grouping != 0) {
            int dot = body.indexOf('.');
            int end = dot >= 0 ? dot : body.indexOf('e') >= 0 ? body.indexOf('e') : body.indexOf('%') >= 0
                    ? body.indexOf('%') : body.length();
            body = group(body.substring(0, end), sp.grouping, 3) + body.substring(end);
        }
        return padNumber(signOf(neg, sp), body, sp);
    }

    private static String fixed(double a, int p, boolean alt) {
        return fixed(new BigDecimal(a), p, alt);
    }

    private static String fixed(BigDecimal a, int p, boolean alt) {
        String s = a.setScale(p, RoundingMode.HALF_EVEN).toPlainString();
        return p == 0 && alt ? s + "." : s;
    }

    private static String sci(BigDecimal a, int p, boolean alt) {
        if (a.signum() == 0) {
            return "0" + (p > 0 ? "." + "0".repeat(p) : alt ? "." : "") + "e+00";
        }
        BigDecimal r = a.round(new MathContext(p + 1, RoundingMode.HALF_EVEN));
        int exp = r.precision() - r.scale() - 1;
        String digits = r.unscaledValue().abs().toString();
        while (digits.length() < p + 1) {
            digits = digits + "0";
        }
        digits = digits.substring(0, p + 1);
        String mant = digits.charAt(0) + (p > 0 ? "." + digits.substring(1) : alt ? "." : "");
        String e = String.valueOf(Math.abs(exp));
        return mant + "e" + (exp < 0 ? "-" : "+") + (e.length() < 2 ? "0" + e : e);
    }

    private static String general(double a, int p, boolean alt, boolean noType) {
        if (a == 0.0) {
            return noType ? "0.0" : alt ? "0." + "0".repeat(Math.max(0, p - 1)) : "0";
        }
        BigDecimal r = new BigDecimal(a).round(new MathContext(p, RoundingMode.HALF_EVEN));
        int exp = r.precision() - r.scale() - 1;
        String out;
        if (exp >= -4 && exp < p) {
            out = r.setScale(Math.max(0, p - 1 - exp), RoundingMode.HALF_EVEN).toPlainString();
            if (!alt && out.indexOf('.') >= 0) {
                out = out.replaceAll("0+$", "");
                out = out.endsWith(".") ? (noType ? out + "0" : out.substring(0, out.length() - 1)) : out;
            }
            if (noType && out.indexOf('.') < 0) {
                out = out + ".0";
            }
        } else {
            out = sci(new BigDecimal(a), p - 1, alt);
            if (!alt) {
                int e = out.indexOf('e');
                String m = out.substring(0, e);
                if (m.indexOf('.') >= 0) {
                    m = m.replaceAll("0+$", "");
                    m = m.endsWith(".") ? m.substring(0, m.length() - 1) : m;
                }
                out = m + out.substring(e);
            }
        }
        return out;
    }

    /** @return {@code template.format(*args, **named)} for plain fields ({@code {}}, {@code {0}}, {@code {name}}) */
    public static String strFormat(String template, Map<String, Object> named, Object... args) {
        StringBuilder out = new StringBuilder();
        int auto = 0;
        int i = 0;
        while (i < template.length()) {
            char c = template.charAt(i);
            if (c == '{' && i + 1 < template.length() && template.charAt(i + 1) == '{') {
                out.append('{');
                i += 2;
                continue;
            }
            if (c == '}' && i + 1 < template.length() && template.charAt(i + 1) == '}') {
                out.append('}');
                i += 2;
                continue;
            }
            if (c != '{') {
                out.append(c);
                i++;
                continue;
            }
            int close = template.indexOf('}', i);
            String field = template.substring(i + 1, close);
            i = close + 1;
            String spec = "";
            char conv = 0;
            int colon = field.indexOf(':');
            if (colon >= 0) {
                spec = field.substring(colon + 1);
                field = field.substring(0, colon);
            }
            int bang = field.indexOf('!');
            if (bang >= 0) {
                conv = field.charAt(bang + 1);
                field = field.substring(0, bang);
            }
            Object v;
            if (field.isEmpty()) {
                v = args[auto++];
            } else if (field.chars().allMatch(Character::isDigit)) {
                v = args[Integer.parseInt(field)];
            } else if (named.containsKey(field)) {
                v = named.get(field);
            } else {
                throw PyError.of("KeyError", PyStr.repr(field));
            }
            if (conv == 'r') {
                v = Py.repr(v);
            } else if (conv == 's') {
                v = Py.str(v);
            }
            out.append(format(v, spec));
        }
        return out.toString();
    }

    /** @return {@code fmt % args} ({@code args}: one value, or a tuple's items) */
    public static String percent(String fmt, Object args) {
        List<Object> items = args instanceof List<?> l && args instanceof PyTuple ? List.copyOf(l)
                : args instanceof PyTuple t ? t.items() : java.util.Collections.singletonList(args);
        StringBuilder out = new StringBuilder();
        int k = 0;
        for (int i = 0; i < fmt.length(); i++) {
            char c = fmt.charAt(i);
            if (c != '%') {
                out.append(c);
                continue;
            }
            int j = i + 1;
            StringBuilder flags = new StringBuilder();
            while (j < fmt.length() && "-+ #0".indexOf(fmt.charAt(j)) >= 0) {
                flags.append(fmt.charAt(j++));
            }
            int ws = j;
            while (j < fmt.length() && Character.isDigit(fmt.charAt(j))) {
                j++;
            }
            String width = fmt.substring(ws, j);
            String prec = "";
            if (j < fmt.length() && fmt.charAt(j) == '.') {
                int ps = ++j;
                while (j < fmt.length() && Character.isDigit(fmt.charAt(j))) {
                    j++;
                }
                prec = "." + (j > ps ? fmt.substring(ps, j) : "0");
            }
            char type = fmt.charAt(j);
            i = j;
            if (type == '%') {
                out.append('%');
                continue;
            }
            Object v = items.get(k++);
            String align = flags.indexOf("-") >= 0 ? "<" : ">";
            String sign = flags.indexOf("+") >= 0 ? "+" : flags.indexOf(" ") >= 0 ? " " : "";
            String zero = flags.indexOf("0") >= 0 && flags.indexOf("-") < 0 ? "0" : "";
            String alt = flags.indexOf("#") >= 0 ? "#" : "";
            switch (type) {
                case 's' -> out.append(format(Py.str(v), align + width + prec));
                case 'r' -> out.append(format(Py.repr(v), align + width + prec));
                case 'd', 'i', 'u' -> out.append(format(v instanceof Double d ? (Object) PyMath.trunc(d) : v,
                        (zero.isEmpty() ? align : "") + sign + alt + zero + width + "d"));
                default -> out.append(format(v instanceof Double ? v : (Object) Py.toDouble(v),
                        (zero.isEmpty() ? align : "") + sign + alt + zero + width + (prec.isEmpty() && "fFeEgG".indexOf(type) >= 0
                        ? ".6" : prec) + type));
            }
        }
        if (k < items.size()) {
            throw PyError.of("TypeError", "not all arguments converted during string formatting");
        }
        return out.toString();
    }
}
