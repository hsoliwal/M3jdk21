/*
 * Copyright (c) 2026, Hitesh Soliwal. All rights reserved.
 * GPLv2 with the Classpath exception.
 *
 * @test
 * @summary Writing a partial final window near the maximum String offset must terminate
 * @requires os.maxMemory >= 8g & vm.bits == 64
 * @run main/othervm -Xmx4g -XX:+CompactStrings WriteStringTail
 */

import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

public class WriteStringTail {
    public static void main(String[] args) throws Exception {
        // One full window followed by one unit. Adding a second full stride would wrap.
        int count = 8192 + 1;
        String text = "x".repeat(Integer.MAX_VALUE - 32);
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (OutputStreamWriter writer = new OutputStreamWriter(sink, StandardCharsets.UTF_8)) {
            writer.write(text, text.length() - count, count);
        }
        if (!sink.toString(StandardCharsets.UTF_8).equals("x".repeat(count))) {
            throw new AssertionError("Incorrect suffix, byte count " + sink.size());
        }
    }
}
