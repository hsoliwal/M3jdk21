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
 * @summary transferTo to the same channel copies the original bytes when the
 *          source and the target range overlap
 * @run main TransferToSelf
 */

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

import static java.nio.file.StandardOpenOption.READ;
import static java.nio.file.StandardOpenOption.WRITE;

public class TransferToSelf {
    private static final int SIZE = 6000;

    public static void main(String[] args) throws IOException {
        Path file = Files.createTempFile(Path.of("."), "self", null);
        for (int distance : new int[] {1, 100, 2999, -1, -100, -2999, 3000}) {
            transfer(file, distance);
        }
        Files.delete(file);
    }

    private static void transfer(Path file, int distance) throws IOException {
        byte[] expected = new byte[SIZE];
        new Random(distance).nextBytes(expected);
        Files.write(file, expected);
        int source = distance < 0 ? -distance : 0;
        int target = source + distance;
        long count;
        try (FileChannel channel = FileChannel.open(file, READ, WRITE)) {
            channel.position(target);
            count = channel.transferTo(source, SIZE / 2, channel);
        }
        if (count <= 0) {
            throw new RuntimeException("distance " + distance + ": copied " + count);
        }
        System.arraycopy(expected, source, expected, target, (int) count);
        if (!Arrays.equals(expected, Files.readAllBytes(file))) {
            throw new RuntimeException("distance " + distance + ": wrong bytes");
        }
    }
}
