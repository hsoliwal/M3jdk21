/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and contributors
 */

/*
 * @test
 * @summary M3Codec.isAnimated returns null, as documented, when the codec cannot tell yet
 * @modules jdk.m3.graphics
 * @run main/othervm/native -Xcheck:jni M3CodecIsAnimated
 */

import java.io.File;
import jdk.m3.graphics.M3Codec;
import jdk.m3.graphics.impl.M3Library;

public class M3CodecIsAnimated {
    public static void main(String[] args) {
        // A stub in place of libm3graphics: it answers n for a codec at address 100 + n.
        M3Library._loadFromFile(new File(System.getProperty("test.nativepath"),
                System.mapLibraryName("M3CodecIsAnimatedStub")));
        check(100, Boolean.TRUE);  // SkCodec::IsAnimated::kYes
        check(101, Boolean.FALSE); // kNo
        check(102, null);          // kUnknown: a GIF whose frames have not all arrived
        System.out.println("PASS: isAnimated maps kYes, kNo and kUnknown");
    }

    private static void check(long address, Boolean expected) {
        M3Codec codec = new M3Codec(address);
        try {
            Boolean actual = codec.isAnimated();
            if (actual != expected) {
                throw new AssertionError("codec " + address + ": " + actual + ", expected "
                        + expected);
            }
        } finally {
            codec.close();
        }
    }
}
