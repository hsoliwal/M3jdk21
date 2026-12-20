/*
 * Copyright (c) 2026, Oracle and/or its affiliates. All rights reserved.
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
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

import java.io.IOException;
import java.lang.module.ModuleFinder;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import jtreg.SkippedException;

/*
 * @test
 * @summary The legal directory of the image has the notices of the bundled code
 * @library /test/lib
 * @run main BundledNoticesTest
 */
public class BundledNoticesTest {
    private static final List<String> missing = new ArrayList<>();

    public static void main(String[] args) throws IOException {
        Path legal = Path.of(System.getProperty("test.jdk"), "legal");
        if (!Files.isDirectory(legal)) {
            throw new SkippedException("This JDK has no legal directory");
        }
        // jdk.internal.mindex has classes that come from Lucene and dk.brics.automaton.
        check(legal, "java.base", "Apache Lucene");
        check(legal, "java.base", "Copyright (c) 2001-2009 Anders Moeller");
        // The module is under the Apache License, not under the JDK's own LICENSE.
        check(legal, "jdk.m3.llm", "TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION");
        // Skia links SPIRV-Cross on Windows.
        check(legal, "jdk.m3.graphics", "third_party/externals/spirv-cross/LICENSE");
        check(legal, "jdk.m3.graphics", "Copyright 2016-2021 Robert Konrad");
        if (!missing.isEmpty()) {
            throw new AssertionError("Not in " + legal + ": " + missing);
        }
    }

    private static void check(Path legal, String module, String text) throws IOException {
        if (ModuleFinder.ofSystem().find(module).isEmpty()) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(legal.resolve(module))) {
            for (Path file : files) {
                if (Files.readString(file, StandardCharsets.ISO_8859_1).contains(text)) {
                    return;
                }
            }
        }
        missing.add(module + ": " + text);
    }
}
