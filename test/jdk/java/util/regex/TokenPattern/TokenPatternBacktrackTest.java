/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 */

/*
 * @test
 * @summary A greedy repetition of tokens that fails does not try the same positions again in
 *          every combination, and finds the same matches and groups as a text pattern
 * @run main TokenPatternBacktrackTest
 */

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.TokenMatcher;
import java.util.regex.TokenPattern;

public class TokenPatternBacktrackTest {
    private static final int TOKENS = 60;
    private static final long LIMIT = 500_000;

    private static long evaluations;

    private record Case(String regex, TokenPattern<Character> pattern) {}

    public static void main(String[] args) {
        for (Case each : cases()) {
            boundedEvaluations(each);
            sameMatches(each);
        }
    }

    private static List<Case> cases() {
        TokenPattern<Character> x = token('x');
        TokenPattern<Character> y = token('y');
        TokenPattern<Character> z = token('z');
        TokenPattern<Character> either = x.or(x);
        TokenPattern<Character> pair = x.oneOrMore().capture().then(x.oneOrMore().capture());
        return List.of(
                new Case("(?:x|x)*y", either.zeroOrMore().then(y)),
                new Case("(?:x|x){3,}y", either.repeat(3, Integer.MAX_VALUE).then(y)),
                new Case("((x+)(x+))+y", pair.capture().oneOrMore().then(y)),
                new Case("(?:x|xx)*(?:x|xz)*y", x.or(x.then(x)).zeroOrMore()
                        .then(x.or(x.then(z)).zeroOrMore()).then(y)),
                new Case("(?:(?:x|x)*+z?)*y", either.zeroOrMore(TokenPattern.Quantifier.POSSESSIVE)
                        .then(z.optional()).zeroOrMore().then(y)),
                new Case("z?(?:(x|x)*y|(xx|x)*z)", z.optional().then(either.capture().zeroOrMore()
                        .then(y).or(x.then(x).or(x).capture().zeroOrMore().then(z)))));
    }

    private static TokenPattern<Character> token(char value) {
        return TokenPattern.token(token -> {
            if (++evaluations > LIMIT) {
                throw new AssertionError("more than " + LIMIT + " evaluations of a token");
            }
            return token == value;
        });
    }

    private static void boundedEvaluations(Case each) {
        TokenMatcher<Character> matcher = each.pattern.matcher(tokens("x".repeat(TOKENS)));
        evaluations = 0;
        check(matcher.matches(), false, each.regex + " matches");
        evaluations = 0;
        check(matcher.reset().lookingAt(), false, each.regex + " looking at");
        evaluations = 0;
        check(matcher.reset().find(), false, each.regex + " find");
        evaluations = 0;
        check(matcher.reset(tokens("x".repeat(TOKENS) + "y")).matches(), true, each.regex);
    }

    /** Compares all inputs of up to seven tokens; every matcher is used for several operations. */
    private static void sameMatches(Case each) {
        for (int length = 0, inputs = 1; length <= 7; length++, inputs *= 3) {
            for (int number = 0; number < inputs; number++) {
                StringBuilder input = new StringBuilder();
                for (int rest = number; input.length() < length; rest /= 3) {
                    input.append("xyz".charAt(rest % 3));
                }
                String what = each.regex + " in " + input;
                Matcher expected = Pattern.compile(each.regex).matcher(input);
                TokenMatcher<Character> actual = each.pattern.matcher(tokens(input));
                evaluations = 0;
                same(actual.matches(), expected.matches(), actual, expected, what);
                same(actual.reset().lookingAt(), expected.reset().lookingAt(),
                        actual, expected, what);
                actual.reset();
                expected.reset();
                boolean found;
                do {
                    found = expected.find();
                    same(actual.find(), found, actual, expected, what);
                } while (found);
            }
        }
    }

    private static void same(boolean result, boolean expectedResult, TokenMatcher<Character> actual,
                             Matcher expected, String what) {
        check(result, expectedResult, what);
        if (!result) return;
        check(actual.groupCount(), expected.groupCount(), "groups of " + what);
        for (int group = 0; group <= expected.groupCount(); group++) {
            check(actual.start(group), expected.start(group), "start " + group + " of " + what);
            check(actual.end(group), expected.end(group), "end " + group + " of " + what);
        }
    }

    private static List<Character> tokens(CharSequence text) {
        List<Character> tokens = new ArrayList<>();
        for (int i = 0; i < text.length(); i++) tokens.add(text.charAt(i));
        return tokens;
    }

    private static void check(Object actual, Object expected, String what) {
        if (!actual.equals(expected)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}
