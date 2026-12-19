/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and contributors
 */

/*
 * @test
 * @summary An extraction whose move fails throws that failure and leaves no temporary file in
 *          the directory it was given
 * @modules jdk.m3.graphics
 * @run main ExtractFailureLeavesNoTemporaryFile
 */

import java.net.URL;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Arrays;

import jdk.m3.graphics.impl.M3Library;
import jdk.m3.graphics.impl.M3ResourceFinder;

public class ExtractFailureLeavesNoTemporaryFile {
    public static void main(String[] args) throws Exception {
        Path directory = Files.createDirectory(Path.of("extract")).toAbsolutePath();
        // The file name "lang/Object.class" has a directory part that does not exist in the
        // directory: the temporary file is made there under the last part of the name, and its
        // move to directory/lang/Object.class fails.
        Path target = directory.resolve("lang").resolve("Object.class");
        try (M3ResourceFinder finder = new M3ResourceFinder("java.base")) {
            // Only a resource that is not a file is copied through a temporary file.
            URL url = finder.findResource("java/lang/Object.class");
            if (url == null || "file".equals(url.getProtocol())) {
                throw new AssertionError("not a resource of the runtime image: " + url);
            }
            Throwable thrown = null;
            try {
                M3Library._extract(finder, "java/", "lang/Object.class", directory.toFile());
            } catch (Throwable t) {
                thrown = t;
            }
            if (!(thrown instanceof NoSuchFileException failure)
                    || !target.toString().equals(failure.getOtherFile())) {
                throw new AssertionError("expected the failed move to " + target, thrown);
            }
            if (failure.getSuppressed().length != 0) {
                throw new AssertionError("the delete of the temporary file failed", failure);
            }
        }
        String[] left = directory.toFile().list();
        if (left == null || left.length != 0) {
            throw new AssertionError("left in the directory: " + Arrays.toString(left));
        }
    }
}
