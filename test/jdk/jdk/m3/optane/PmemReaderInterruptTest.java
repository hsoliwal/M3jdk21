/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The interrupt of one thread does not close a file region for all of them
 * @modules jdk.m3.io/jdk.m3.optane
 * @run main PmemReaderInterruptTest
 */

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import jdk.m3.optane.PmemAccess;
import jdk.m3.optane.PmemBackend;
import jdk.m3.optane.PmemRegion;
import jdk.m3.optane.PmemSdk;

public class PmemReaderInterruptTest {
    private static final int SIZE = 1 << 20;

    public static void main(String[] args) throws Exception {
        byte[] content = new byte[SIZE];
        for (int i = 0; i < SIZE; i++) content[i] = (byte) (i * 31);
        Path file = Files.write(Path.of("region.bin"), content);
        PmemRegion region = PmemSdk.open(file, 0, SIZE, PmemAccess.READ_WRITE, PmemBackend.FILE);

        // A thread that is interrupted already: the calls do their work, the status stays.
        byte[] target = new byte[SIZE];
        Thread.currentThread().interrupt();
        region.read(0, target, 0, SIZE);
        region.write(7, content, 7, 100);
        region.persist(0, SIZE);
        check(Thread.interrupted(), "the interrupt status was lost");
        check(Arrays.equals(content, target), "wrong bytes");
        check(region.isOpen(), "the region was closed");

        // A thread that is interrupted again and again while two threads read.
        Throwable[] failure = new Throwable[1];
        Thread[] readers = new Thread[2];
        for (int t = 0; t < readers.length; t++) {
            readers[t] = new Thread(() -> {
                byte[] bytes = new byte[SIZE];
                try {
                    for (int n = 0; n < 200; n++) {
                        Arrays.fill(bytes, (byte) 0);
                        region.read(0, bytes, 0, SIZE);
                        check(Arrays.equals(content, bytes), "wrong bytes in round " + n);
                    }
                } catch (Throwable wrong) {
                    failure[0] = wrong;
                }
            });
            readers[t].start();
        }
        while (readers[0].isAlive()) {
            readers[0].interrupt();
            Thread.sleep(0, 200_000);
        }
        for (Thread reader : readers) reader.join();
        if (failure[0] != null) throw new AssertionError(failure[0]);

        region.close();
        region.close();
        check(!region.isOpen(), "the region is open after close");
        try {
            region.read(0, target, 0, 1);
            throw new AssertionError("read after close");
        } catch (IllegalStateException expected) {
            // closed
        }
    }

    private static void check(boolean right, String what) {
        if (!right) throw new AssertionError(what);
    }
}
