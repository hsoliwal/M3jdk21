/*
 * @test
 * @summary Sorted mask views use the packaged range JNI ABI across native-produced slices
 * @requires (os.family == "linux" | os.family == "mac" | os.family == "windows")
 * @modules jdk.m3.collections/jdk.m3.collections
 * @run main/othervm LongLongIndexedSortedNativeRouteTest
 */
/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;
import jdk.m3.collections.IndexMaskCompactor;
import jdk.m3.collections.LongLongIndexedSortedView;

public final class LongLongIndexedSortedNativeRouteTest {
    private static final String NAME = LongLongIndexedSortedNativeRouteTest.class.getName();
    private static final String RANGE = "jdk.m3.collections.IndexMaskCompactor.selectRangeNative";
    private static final String COPY = "jdk.m3.collections.IndexMaskCompactor.selectNative";
    private static final String RESOLVE = "Dynamic-linking native method ";
    private static final String OK = "SORTED_NATIVE_COMPOSITION_PASS";
    private static final IndexMaskCompactor.Backend NATIVE = IndexMaskCompactor.Backend.NATIVE_REQUIRED;

    public static void main(String[] args) throws Exception {
        if (Arrays.equals(args, new String[] {"child"})) {
            runComposition();
            return;
        }
        check(args.length == 0, "unexpected arguments");
        final Path jdk = Path.of(System.getProperty("test.jdk", System.getProperty("java.home")));
        final Path java = jdk.resolve("bin").resolve(System.getProperty("os.name").startsWith("Windows")
                ? "java.exe" : "java");
        final String lib = System.mapLibraryName("m3_collections_mask");
        final Path library = jdk.resolve(System.getProperty("os.name").startsWith("Windows") ? "bin" : "lib")
                .resolve(lib);
        check(Files.isRegularFile(library), "packaged JNI library is absent: " + library);
        String digest = sha256(library);
        System.out.println("packaged-mask-library " + library + " SHA-256=" + digest);
        for (boolean interpreted : new boolean[] {false, true}) {
            String mode = interpreted ? "interpreted" : "default";
            List<String> command = new ArrayList<>(List.of(java.toString(), "-Xcheck:jni",
                    "-Xlog:jni+resolve=debug,library=debug", "--add-modules=jdk.m3.collections"));
            if (interpreted) command.add("-Xint");
            command.addAll(List.of("-cp", System.getProperty("test.classes",
                    System.getProperty("java.class.path")), NAME, "child"));
            Path log = Files.createTempFile(Path.of("."), "sorted-mask-" + mode, ".log");
            Process p = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
            try {
                if (!p.waitFor(60, TimeUnit.SECONDS)) {
                    p.destroyForcibly().waitFor();
                    throw new AssertionError("JNI route child timed out: " + mode);
                }
                List<String> lines = Files.readAllLines(log);
                String handle = null;
                for (String line : lines) {
                    String found = loadedImageLibrary(line, lib, library);
                    if (found != null) {
                        check(handle == null, "duplicate packaged library load");
                        System.out.println(line);
                        handle = found;
                    }
                }
                final String export = "Found Java_jdk_m3_collections_IndexMaskCompactor_selectRangeNative"
                        + " in library with handle " + handle;
                boolean load = handle != null;
                boolean fromImage = load && lines.stream().anyMatch(l -> libraryLog(l, export));
                boolean range = lines.stream().anyMatch(s -> resolved(s, RANGE));
                boolean copy = lines.stream().anyMatch(s -> resolved(s, COPY));
                boolean values = lines.stream().anyMatch(s -> s.startsWith(OK + " "));
                if (p.exitValue() != 0 || !fromImage || !range || copy || !values) {
                    throw new AssertionError(mode + " exact wrapper route failed: exit=" + p.exitValue()
                            + " packaged=" + load + " imageExport=" + fromImage
                            + " range=" + range + " copied=" + copy
                            + " values=" + values + "\n" + String.join("\n", lines));
                }
                lines.stream().filter(s -> libraryLog(s, export) || resolved(s, RANGE) || s.startsWith(OK + " "))
                        .forEach(System.out::println);
                check(digest.equals(sha256(library)), mode + " packaged library changed");
                System.out.println("SORTED_NATIVE_ROUTE_PASS " + mode);
            } finally {
                Files.deleteIfExists(log);
            }
        }
    }

    private static String loadedImageLibrary(String line, String name, Path expected) throws IOException {
        String prefix = "Loaded library ";
        int start = line.indexOf(prefix);
        if (start < 0 || !line.substring(0, start).matches(".*\\[library\\s*]\\s*")) return null;
        int end = line.indexOf(", handle", start);
        if (end < 0) return null;
        String value = line.substring(start + prefix.length(), end);
        if (!value.endsWith(name)) return null;
        Path loaded = Path.of(value);
        String handle = line.substring(end + ", handle".length()).strip();
        return loaded.isAbsolute() && Files.isSameFile(loaded, expected)
                && handle.matches("0[xX][0-9a-fA-F]+") ? handle : null;
    }

    private static boolean libraryLog(String line, String message) {
        int at = line.indexOf(message);
        return at >= 0 && line.substring(0, at).matches(".*\\[library\\s*]\\s*")
                && line.substring(at).strip().equals(message);
    }

    private static boolean resolved(String line, String method) {
        int at = line.indexOf(RESOLVE);
        if (at < 0 || !line.substring(0, at).contains("[jni,resolve]")) return false;
        String name = line.substring(at + RESOLVE.length()).split("\\s+", 2)[0];
        return name.equals(method);
    }

    private static String sha256(Path path) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)));
    }

    private static void runComposition() {
        check(IndexMaskCompactor.nativeAvailable(), "native library is required");
        final int n = 521;
        long[] keys = new long[n];
        long[] values = new long[n];
        Integer[] reference = new Integer[n];
        for (int row = 0; row < n; row++) {
            int order = row * 79 % n;
            keys[row] = order == 0 ? Long.MIN_VALUE : order == n - 1 ? Long.MAX_VALUE : 9L * order - 2300L;
            values[row] = -37L * row - 101;
            reference[row] = row;
        }
        Arrays.sort(reference, Comparator.comparingLong(row -> keys[row]));
        int[] physical = Arrays.stream(reference).mapToInt(Integer::intValue).toArray();
        var root = LongLongIndexedSortedView.snapshot(keys, values);
        int first = 11;
        int length = 500;
        byte[] flags = new byte[length];
        for (int i = 0; i < flags.length; i++) flags[i] = (byte) (i % 4 == 0 ? 0x02 : 0x83);
        var parentInput = root.slice(first, length);
        var parent = parentInput.filtered(flags, 0x82, NATIVE);
        int[] expectedParent = select(physical, first, flags, 0x82);
        check(parent != parentInput && expectedParent.length > 256, "native parent detached, spans a chunk");
        checkView(parent, expectedParent, keys, values);

        int offset = 7;
        byte[] nestedFlags = new byte[expectedParent.length - offset - 6];
        for (int i = 0; i < nestedFlags.length; i++) nestedFlags[i] = (byte) (i % 5 == 2 ? 0x40 : 0xc1);
        var nestedInput = parent.slice(offset, nestedFlags.length);
        var nested = nestedInput.filtered(nestedFlags, 0x81, NATIVE);
        int[] expectedNested = select(expectedParent, offset, nestedFlags, 0x81);
        check(nested != nestedInput && expectedNested.length > 256, "native child detached, spans a chunk");
        checkView(nested, expectedNested, keys, values);
        checkView(parent, expectedParent, keys, values);
        check(Arrays.equals(physical, root.physicalIndices()), "original directory changed");
        System.out.println(OK + " parent=" + expectedParent.length + " nested=" + expectedNested.length);
    }

    private static int[] select(int[] order, int start, byte[] flags, int required) {
        int[] selected = new int[flags.length];
        int count = 0;
        for (int i = 0; i < flags.length; i++) {
            if ((Byte.toUnsignedInt(flags[i]) & required) == required) selected[count++] = order[start + i];
        }
        return Arrays.copyOf(selected, count);
    }

    private static void checkView(LongLongIndexedSortedView view, int[] expected, long[] keys, long[] values) {
        check(view.size() == expected.length && Arrays.equals(view.physicalIndices(), expected), "physical order");
        for (int i = 0; i < expected.length; i++) {
            int row = expected[i];
            check(view.keyAt(i) == keys[row] && view.valueAt(i) == values[row]
                    && view.rank(keys[row]) == i && view.indexOfKey(keys[row]) == i, "row identity " + i);
        }
        check(view.retainedPrimitiveBytes() == 2L * keys.length * Long.BYTES
                + (long) expected.length * Integer.BYTES, "detached output sizing");
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
