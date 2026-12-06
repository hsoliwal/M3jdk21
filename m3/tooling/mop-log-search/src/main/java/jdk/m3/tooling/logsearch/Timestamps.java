/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.TextStyle;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Timestamp extraction from one line: ISO-8601 date-time (zone optional), compact
 * {@code yyyyMMddTHHmmss[Z]}, and the HotSpot {@code Time: EEE MMM d HH:mm:ss yyyy} line. A missing zone
 * means the machine's zone ({@link #ZONE}). Date-only values are not timestamps. Returns -1 when absent.
 */
final class Timestamps {
    static final ZoneId ZONE = ZoneId.systemDefault();
    private static final Pattern ISO = Pattern.compile("(?<!\\d)((?:19|20)\\d{2})-(\\d{2})-(\\d{2})[T ]"
            + "(\\d{2}):(\\d{2})(?::(\\d{2})(?:[.,](\\d{1,9}))?)?(?:\\s?(Z|[+-]\\d{2}:?\\d{2})(?!\\d))?");
    private static final Pattern COMPACT =
            Pattern.compile("(?<!\\d)((?:19|20)\\d{2})(\\d{2})(\\d{2})T(\\d{2})(\\d{2})(\\d{2})(Z?)(?!\\d)");
    private static final Pattern HOTSPOT =
            Pattern.compile("^Time: \\w{3} (\\w{3}) +(\\d{1,2}) (\\d{2}):(\\d{2}):(\\d{2}) (\\d{4})");
    private static final Map<String, Integer> MONTHS = Arrays.stream(Month.values()).collect(
            Collectors.toMap(m -> m.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), Month::getValue));

    private Timestamps() {
    }

    static long find(String line) {
        if (line.length() < 15 || (line.indexOf("20") < 0 && line.indexOf("19") < 0)) {
            return -1;
        }
        long t = line.indexOf(':') > 0 && line.indexOf('-') > 0 ? match(ISO, line, Timestamps::iso) : -1;
        t = t >= 0 || !digitTDigit(line) ? t : match(COMPACT, line, Timestamps::compact);
        return t >= 0 || !line.startsWith("Time: ") ? t : match(HOTSPOT, line, Timestamps::hotspot);
    }

    private static boolean digitTDigit(String s) {
        int i = s.indexOf('T', 1);
        return i > 0 && IntStream.range(i, s.length() - 1).anyMatch(
                k -> s.charAt(k) == 'T' && Character.isDigit(s.charAt(k - 1)) && Character.isDigit(s.charAt(k + 1)));
    }

    private static long match(Pattern p, String line, Function<Matcher, Long> f) {
        Matcher m = p.matcher(line);
        try {
            return m.find() ? f.apply(m) : -1;
        } catch (DateTimeException | NumberFormatException e) {
            return -1;
        }
    }

    private static long iso(Matcher m) {
        LocalDateTime t = LocalDateTime.of(i(m, 1), i(m, 2), i(m, 3), i(m, 4), i(m, 5),
                m.group(6) == null ? 0 : i(m, 6), nanos(m.group(7)));
        ZoneId z = m.group(8) == null ? ZONE : ZoneOffset.of(offset(m.group(8)));
        return t.atZone(z).toInstant().toEpochMilli();
    }

    private static long compact(Matcher m) {
        LocalDateTime t = LocalDateTime.of(i(m, 1), i(m, 2), i(m, 3), i(m, 4), i(m, 5), i(m, 6));
        return t.atZone(m.group(7).isEmpty() ? ZONE : ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    private static long hotspot(Matcher m) {
        LocalDateTime t = LocalDateTime.of(i(m, 6), MONTHS.getOrDefault(m.group(1), 0), i(m, 2), i(m, 3),
                i(m, 4), i(m, 5));
        return t.atZone(ZONE).toInstant().toEpochMilli();
    }

    private static int i(Matcher m, int g) {
        return Integer.parseInt(m.group(g));
    }

    private static int nanos(String frac) {
        return frac == null ? 0 : Integer.parseInt((frac + "000000000").substring(0, 9));
    }

    private static String offset(String z) {
        return "Z".equals(z) ? "Z" : z.length() == 5 ? z.substring(0, 3) + ":" + z.substring(3) : z;
    }
}
