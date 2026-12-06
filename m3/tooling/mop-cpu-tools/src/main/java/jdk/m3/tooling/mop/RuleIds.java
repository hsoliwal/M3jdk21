// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Deterministic rule identifiers for diagnostics. A rule the tool printed wins; then a javac lint key such as
 * {@code [removal]}; then the dialect's fixed rule; otherwise a slug of the message head (the text before the first
 * {@code ": "}, at most {@value #MAX_WORDS} words), for example {@code module not found: m} gives
 * {@code module-not-found}. The same message head therefore always yields the same rule. A printed doclint rule
 * ending in {@code .proc.messager} also gets the first {@code dc.*} key found in the message, after a {@code /}, for
 * example {@code compiler.warn.proc.messager/dc.missing.comment}.
 */
public final class RuleIds {
    private static final int MAX_WORDS = 6;
    private static final String DOCLINT_RULE = ".proc.messager";
    private static final Pattern DOCLINT_KEY = Pattern.compile("(?<![\\w.])dc(?:\\.\\w+)+");
    private static final Pattern LINT_KEY = Pattern.compile("^\\[([\\w.-]+)\\].*");
    private static final Pattern NON_WORD = Pattern.compile("[^a-z0-9]+");

    private RuleIds() {
    }

    /**
     * Chooses the rule identifier.
     *
     * @param printed   the rule the tool printed, or empty
     * @param fixedRule the dialect's fixed rule, or empty
     * @param message   the message text
     * @return a non-empty identifier
     */
    public static String of(String printed, String fixedRule, String message) {
        if (!printed.isEmpty()) {
            return printed + docLintKey(printed, message);
        }
        Matcher lint = LINT_KEY.matcher(message);
        if (lint.matches()) {
            return lint.group(1);
        }
        return fixedRule.isEmpty() ? slug(message) : fixedRule;
    }

    private static String docLintKey(String printed, String message) {
        Matcher key = DOCLINT_KEY.matcher(message);
        return printed.endsWith(DOCLINT_RULE) && key.find() ? "/" + key.group() : "";
    }

    /**
     * Slugs the head of a message: lower case, words joined by {@code -}.
     *
     * @param message the message text
     * @return the slug, or {@code unspecified} when the head has no letters or digits
     */
    public static String slug(String message) {
        int colon = message.indexOf(": ");
        String head = colon < 0 ? message : message.substring(0, colon);
        String words = Arrays.stream(NON_WORD.split(head.toLowerCase(Locale.ROOT)))
                .filter(w -> !w.isEmpty()).limit(MAX_WORDS).collect(Collectors.joining("-"));
        return words.isEmpty() ? "unspecified" : words;
    }
}
