// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.ProtectionDomain;

/**
 * The agent of GrammarLongNullableProductionTest. When GrammarSpecification is loaded, it
 * points the constant of Arrays.binarySearch(long[], long), the table lookups of that class,
 * at GrammarLongNullableProductionTest.binarySearch, which counts them and makes the same
 * call. It appends two constants, the test class and its name, and changes the class index of
 * that one constant; the code and every other byte of the class stay as they are. It needs no
 * internal API, so it also compiles where the folder is built without jtreg. The system
 * property GrammarTableLookupAgent tells the test what it did.
 */
public class GrammarTableLookupAgent implements ClassFileTransformer {
    private static final String STATE = "GrammarTableLookupAgent";
    private static final String GRAMMAR = "jdk/m3/regexcursor/GrammarSpecification";
    private static final String TEST = "jdk/m3/regexcursor/GrammarLongNullableProductionTest";

    public static void premain(String options, Instrumentation instrumentation) {
        System.setProperty(STATE, "installed");
        instrumentation.addTransformer(new GrammarTableLookupAgent());
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> redefined,
            ProtectionDomain domain, byte[] bytes) {
        if (!GRAMMAR.equals(name)) return null;
        try {
            byte[] redirected = redirect(bytes);
            System.setProperty(STATE, redirected == null ? "no lookup" : "redirected");
            return redirected;
        } catch (RuntimeException | IOException failure) {
            System.setProperty(STATE, "failed: " + failure);
            return null;
        }
    }

    /** The class with its binarySearch(long[], long) constant on TEST, or null if none. */
    private static byte[] redirect(byte[] bytes) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(bytes);
        in.position(8);
        int count = in.getShort() & 0xffff;
        int[] tag = new int[count];
        int[] start = new int[count]; // where the constant starts, at its tag
        int[] first = new int[count]; // its first index, if it has one
        int[] second = new int[count]; // its second index, if it has one
        String[] text = new String[count];
        for (int i = 1; i < count; i++) {
            start[i] = in.position();
            tag[i] = in.get() & 0xff;
            switch (tag[i]) {
                case 1 -> {
                    byte[] units = new byte[in.getShort() & 0xffff];
                    in.get(units);
                    text[i] = new String(units, StandardCharsets.ISO_8859_1);
                }
                case 7, 8, 16, 19, 20 -> first[i] = in.getShort() & 0xffff;
                case 3, 4 -> in.getInt();
                case 5, 6 -> {
                    in.getLong();
                    i++;
                }
                case 9, 10, 11, 12, 17, 18 -> {
                    first[i] = in.getShort() & 0xffff;
                    second[i] = in.getShort() & 0xffff;
                }
                case 15 -> {
                    in.get();
                    first[i] = in.getShort() & 0xffff;
                }
                default -> throw new IllegalArgumentException("constant tag " + tag[i]);
            }
        }
        int end = in.position();
        int lookup = 0;
        for (int i = 1; i < count; i++) {
            if (tag[i] == 10 && "java/util/Arrays".equals(text[first[first[i]]])
                    && "binarySearch".equals(text[first[second[i]]])
                    && "([JJ)I".equals(text[second[second[i]]])) {
                lookup = i;
            }
        }
        if (lookup == 0) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length + TEST.length() + 6);
        DataOutputStream data = new DataOutputStream(out);
        data.write(bytes, 0, 8);
        data.writeShort(count + 2);
        data.write(bytes, 10, end - 10);
        data.writeByte(7); // the class, constant count
        data.writeShort(count + 1);
        data.writeByte(1); // its name, constant count + 1
        data.writeUTF(TEST);
        data.write(bytes, end, bytes.length - end);
        byte[] redirected = out.toByteArray();
        redirected[start[lookup] + 1] = (byte) (count >>> 8);
        redirected[start[lookup] + 2] = (byte) count;
        return redirected;
    }
}
