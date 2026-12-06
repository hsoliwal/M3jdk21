/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * HotSpot fatal error log ({@code hs_err_pid*.log}) header lines, all starting with {@code #}: crash
 * categories become {@code rule} values with tool {@code hotspot} and severity FATAL; the native frame
 * line after {@code Problematic frame:} is kept with its offset masked.
 */
final class HsErr {
    private record Category(String marker, Pattern pattern, String rule) {
    }

    private static final List<Category> CATEGORIES = List.of(
            cat("A fatal error has been detected", "^#\\s*(A fatal error has been detected).*$", "HS_ERR_FATAL_DETECTED"),
            cat("There is insufficient memory", "^#\\s*(There is insufficient memory).*$", "HS_ERR_INSUFFICIENT_MEMORY"),
            cat("Native memory allocation (malloc)", "^#\\s*Native memory allocation \\(malloc\\) failed to allocate"
                    + " \\d+ bytes (?:for |\\. Error detail: )?(.*)$", "HS_ERR_NATIVE_MALLOC_FAILED"),
            cat("Native memory allocation (mmap)", "^#\\s*Native memory allocation \\(mmap\\) failed to map"
                    + " \\d+ bytes(?: for |\\. Error detail: )?(.*)$", "HS_ERR_NATIVE_MMAP_FAILED"),
            cat("Out of Memory Error", "^#\\s*Out of Memory Error \\(([^)]*)\\).*$", "HS_ERR_OOM_ERROR"),
            cat("Internal Error", "^#\\s*Internal Error \\(([^)]*)\\).*$", "HS_ERR_INTERNAL_ERROR"),
            cat("EXCEPTION_", "^#\\s*(EXCEPTION_\\w+) \\(0x[0-9a-fA-F]+\\).*$", "HS_ERR_WINDOWS_EXCEPTION"),
            cat("SIG", "^#\\s*(SIG[A-Z]+) \\(0x[0-9a-fA-F]+\\).*$", "HS_ERR_SIGNAL"),
            cat("[", "^#\\s+([CVJjv])\\s+\\[([^+\\]]+)(?:\\+0x[0-9a-fA-F]+)?\\].*$", "HS_ERR_FRAME"));
    private static final Pattern GENERIC_DETAIL = Pattern.compile("\\d+");

    private HsErr() {
    }

    private static Category cat(String marker, String regex, String rule) {
        return new Category(marker, Pattern.compile(regex), rule);
    }

    static Optional<LogRecord> parse(String s, String kind) {
        return !s.startsWith("#") || !("hs_err".equals(kind) || s.contains("memory") || s.contains("EXCEPTION_")
                || s.contains("Internal Error") || s.contains("fatal error")) ? Optional.empty()
                : CATEGORIES.stream().filter(c -> s.contains(c.marker()))
                .flatMap(c -> LineClassifier.find(c.pattern(), s).map(m -> record(c, m.group(1),
                        m.groupCount() > 1 ? m.group(2) : "", s)).stream()).findFirst();
    }

    private static LogRecord record(Category c, String detail, String frameLib, String line) {
        String what = frameLib.isEmpty() ? GENERIC_DETAIL.matcher(detail).replaceAll("#") : detail + " " + frameLib;
        String message = c.rule() + ": " + what.strip();
        return new LogRecord("FATAL", "hotspot", c.rule(), "", -1, -1, message, Signature.of(message), -1);
    }
}
