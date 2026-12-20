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
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 */

/*
 * @test
 * @summary The M3 classes of java.lang use no lambdas, method references, indy string
 *          concatenation or pattern switches: they run while java.lang.invoke is still
 *          being initialized. With system assertions on, InvokerBytecodeGenerator's
 *          initializer joins strings, and a lambda there made M3 mode fail at startup.
 * @run main/othervm -esa M3StartupWithoutLambdas
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage -esa
 *      M3StartupWithoutLambdas
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3StartupWithoutLambdas
 */

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class M3StartupWithoutLambdas {

    /** Bootstrap owners whose presence in a class file means it links an invokedynamic site. */
    private static final String[] FORBIDDEN = {
        "java/lang/invoke/LambdaMetafactory",
        "java/lang/invoke/StringConcatFactory",
        "java/lang/runtime/SwitchBootstraps",
    };

    public static void main(String[] args) throws IOException {
        // Reaching main proves the VM started. Join and replace strings, as the class loader
        // and InvokerBytecodeGenerator do, then link a first lambda of this test.
        String joined = "java.lang.".concat("invoke.").concat("LambdaForm");
        String replaced = joined.replace('.', '/');
        Supplier<String> lambda = () -> replaced + ".class";
        if (!lambda.get().equals("java/lang/invoke/LambdaForm.class")) {
            throw new AssertionError("wrong text: " + lambda.get());
        }

        List<String> failures = new ArrayList<>();
        int scanned = 0;
        FileSystem jrt = FileSystems.getFileSystem(URI.create("jrt:/"));
        Path lang = jrt.getPath("/modules/java.base/java/lang");
        try (DirectoryStream<Path> classes = Files.newDirectoryStream(lang, "M3*.class")) {
            for (Path file : classes) {
                scanned++;
                for (String owner : bootstrapOwners(Files.readAllBytes(file))) {
                    failures.add(file.getFileName() + " links " + owner);
                }
            }
        }
        if (scanned == 0) {
            throw new AssertionError("no java/lang/M3*.class found in the runtime image");
        }
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " forbidden bootstrap references in "
                    + scanned + " classes:\n  " + String.join("\n  ", failures));
        }
        System.out.println("PASS: " + scanned + " java/lang/M3*.class without lambdas");
    }

    /** The forbidden bootstrap owners named in the constant pool of one class file. */
    private static List<String> bootstrapOwners(byte[] bytes) throws IOException {
        List<String> found = new ArrayList<>();
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
        if (in.readInt() != 0xCAFEBABE) throw new IOException("not a class file");
        in.readUnsignedShort();
        in.readUnsignedShort();
        int count = in.readUnsignedShort();
        for (int index = 1; index < count; index++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1 -> {
                    String text = in.readUTF();
                    for (String owner : FORBIDDEN) {
                        if (owner.equals(text)) found.add(owner);
                    }
                }
                case 3, 4, 9, 10, 11, 12, 17, 18 -> in.skipBytes(4);
                case 5, 6 -> {
                    in.skipBytes(8);
                    index++;
                }
                case 7, 8, 16, 19, 20 -> in.skipBytes(2);
                case 15 -> in.skipBytes(3);
                default -> throw new IOException("constant pool tag " + tag + " at " + index);
            }
        }
        return found;
    }
}
