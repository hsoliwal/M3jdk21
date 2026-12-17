/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The shape of a text with a very long quoted part is found without a stack overflow
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main QuotedTextShapeTest
 */

import jdk.internal.m3.paradigm.context.ToStringShape;

public class QuotedTextShapeTest {
    public static void main(String[] args) {
        String text = "some text ".repeat(20_000) + "\\\"quoted\\\" part";
        equal("\"*\"", ToStringShape.shape("\"" + text + "\""));
        equal("{\"*\": \"*\"}", ToStringShape.shape("{\"" + text + "\" : \"" + text + "\"}"));
        equal("{\"*\":#, \"*\":\"*\"}", ToStringShape.shape("{\"a\":12, \"b\":\"x\\\\\"}"));
        equal("@=# \"", ToStringShape.shape("size=3 \""));
        equal("@ \"*\" @", ToStringShape.shape("x \"\" y"));
    }

    private static void equal(String wanted, String got) {
        if (!wanted.equals(got)) throw new AssertionError("wanted " + wanted + ", got " + got);
    }
}
