/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A course text that fits several subjects gets the first listed one in every run, and
 *          a course code without a number gives no subject
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.contract
 * @run main/othervm CourseOrderTest
 */

import java.util.Map;
import java.util.TreeMap;

import jdk.internal.m3.paradigm.contract.CourseClassifier;

public class CourseOrderTest {
    public static void main(String[] args) {
        Map<String, String> wanted = new TreeMap<>(Map.of(
                "quantum chemistry", "PHYSICS",
                "history of art", "HISTORY",
                "software engineering", "ENGINEERING",
                "neural networks and algorithms", "COGNITIVE_SCIENCE",
                "cultural history", "ANTHROPOLOGY",
                "design of language", "LINGUISTICS",
                "analysis of market behavior", "MATHEMATICS",
                "ancient philosophy", "HISTORY",
                "literature and music", "LITERATURE"));
        Map<String, String> got = new TreeMap<>(wanted);
        got.replaceAll((text, subject) -> CourseClassifier.classifyByText(text)
                .orElseThrow().name());
        if (!got.equals(wanted)) throw new AssertionError(got + ", not " + wanted);

        for (String code : new String[] {".", "..", ".01", " . "}) {
            if (CourseClassifier.classifyMIT(code).isPresent()) throw new AssertionError(code);
        }
        if (!CourseClassifier.classifyMIT("18.01.2").orElseThrow().name().equals("MATHEMATICS")) {
            throw new AssertionError("18.01.2");
        }
    }
}
