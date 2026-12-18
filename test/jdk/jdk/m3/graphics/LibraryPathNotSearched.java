/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and contributors
 */

/*
 * @test
 * @summary A JDK without the graphics library says so and does not search the library path
 * @modules jdk.m3.graphics
 * @run main/othervm -Djava.library.path=foreign LibraryPathNotSearched
 */

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import jdk.m3.graphics.impl.M3Library;

public class LibraryPathNotSearched {
    public static void main(String[] args) throws Exception {
        Path foreign = Files.createDirectory(Path.of("foreign"));
        Files.writeString(foreign.resolve(System.mapLibraryName("m3graphics")), "not a library");
        // The class loader of jdk.m3.graphics reads the classes of the module from the runtime
        // image, and the image reader takes java.home/lib/modules the first time it is used.
        // Read from the image once while java.home still names this JDK. M3Library.load() reads
        // java.home when it is called, so it still looks for the library in the changed one.
        Module graphics = M3Library.class.getModule();
        try (InputStream in = graphics.getResourceAsStream("module-info.class")) {
            if (in == null) throw new AssertionError("no module-info.class in " + graphics);
        }
        // A directory that stands for a JDK that was built without the graphics library.
        System.setProperty("java.home", Path.of("jdk").toAbsolutePath().toString());
        try {
            M3Library.load();
            throw new AssertionError("loaded");
        } catch (UnsatisfiedLinkError expected) {
            if (!expected.getMessage().contains("is not installed")) throw expected;
        }
    }
}
