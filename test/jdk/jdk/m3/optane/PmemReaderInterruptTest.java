/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The interrupt of one thread does not close a file region for all of them, and the
 *          region never goes on with another file of the same name
 * @modules jdk.m3.io/jdk.m3.optane:+open
 * @run main PmemReaderInterruptTest
 */

import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

import jdk.m3.optane.PmemAccess;
import jdk.m3.optane.PmemBackend;
import jdk.m3.optane.PmemRegion;
import jdk.m3.optane.PmemSdk;

public class PmemReaderInterruptTest {
    private static final int SIZE = 1 << 20;

    public static void main(String[] args) throws Exception {
        replacedFile(false);
        if (!replacedFile(true)) return; // no file keys here, as on Windows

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

    /** Replaces the file of a region after its channel is lost; true if files have keys here. */
    private static boolean replacedFile(boolean withKey) throws Exception {
        Class<?> mapping = Class.forName("jdk.m3.optane.PmemMapping");
        Method identity = mapping.getDeclaredMethod("readFileIdentity", Path.class);
        identity.setAccessible(true);
        Constructor<?> maker = Arrays.stream(mapping.getDeclaredConstructors())
                .filter(c -> c.getParameterTypes()[4] == FileChannel.class).findFirst().get();
        maker.setAccessible(true);

        Path file = Files.write(Path.of("replaced.bin"), new byte[64]);
        Object key = withKey ? identity.invoke(null, file) : null;
        FileChannel channel =
                FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE);
        try (PmemRegion region = (PmemRegion) maker.newInstance(
                file, 0L, 64L, PmemAccess.READ_WRITE, channel, key)) {
            channel.close(); // what the interrupt of a thread does
            Path other = Files.write(Path.of("other.bin"), new byte[64]);
            Files.move(other, file, StandardCopyOption.REPLACE_EXISTING);
            try {
                region.write(0, new byte[] {1}, 0, 1);
                throw new AssertionError("the region took another file");
            } catch (UncheckedIOException expected) {
                String message = expected.getCause().getMessage();
                check(message.contains(key == null ? "no file key" : "identity changed"), message);
            }
            check(region.isOpen(), "a refused reopen closed the region before its close()");
        }
        check(Files.readAllBytes(file)[0] == 0, "the other file was changed");
        return key != null;
    }

    private static void check(boolean right, String what) {
        if (!right) throw new AssertionError(what);
    }
}
