// Modified 2026 by Hitesh Soliwal and Synexia contributors: _extract deletes its temporary file
// when the copy or the move fails.
// Modified 2026 by Hitesh Soliwal and Synexia contributors: load takes the m3graphics library
// of the runtime image (the library path only when asked) and marks it loaded after _nAfterLoad.
package jdk.m3.graphics.impl;

import java.io.*;
import java.net.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;

public class M3Library {
    public static volatile boolean _loaded = false;
    public static final String LIBRARY_NAME = "skija";
    private static final String NATIVE_LIBRARY_NAME = "m3graphics";
    private static boolean loading;

    /**
     * Loads the native library from a static initializer or before a native call. The classes
     * that {@link #_nAfterLoad} looks up must not call this from their static initializer, nor
     * may their superclasses: another thread could hold the initialization of such a class and
     * wait here, while the loading thread waits for that class.
     */
    public static void staticLoad() {
        if (!_loaded && !"false".equals(property("staticLoad"))) load();
    }

    public static String readResource(URL url) {
        try (Reader reader = new InputStreamReader(url.openStream(), StandardCharsets.UTF_8)) {
            StringBuilder builder = new StringBuilder();
            int ch;
            while ((ch = reader.read()) >= 0) {
                builder.append((char) ch);
            }
            return builder.toString().trim();
        } catch (IOException e) {
            return null;
        }
    }

    public static synchronized void load() {
        // FindClass during native initialization can initialize another graphics class.
        // Preserve the original reentrant bootstrap behavior.
        if (_loaded || loading) return;
        if ("true".equals(property("loadFromLibraryPath"))) {
            _loadFromLibraryPath();
            return;
        }
        String libraryPath = property("library.path");
        if (libraryPath != null) {
            _loadFromDir(new File(libraryPath));
            return;
        }
        File runtimeDir = new File(System.getProperty("java.home"),
                M3OperatingSystem.CURRENT == M3OperatingSystem.WINDOWS ? "bin" : "lib");
        File installed = new File(runtimeDir, System.mapLibraryName(NATIVE_LIBRARY_NAME));
        if (!installed.isFile()) {
            throw new UnsatisfiedLinkError("jdk.m3.graphics native library is not installed: " + installed);
        }
        _loadFromFile(installed);
    }

    public static void _loadFromLibraryPath() {
        loadNative(() -> {
            M3Log.debug("Loading jdk.m3.graphics native library from library path");
            try {
                System.loadLibrary(NATIVE_LIBRARY_NAME);
            } catch (UnsatisfiedLinkError missing) {
                // Preserve explicitly requested installations using the historic filename.
                // Their JNI exports must still implement this module's descriptors.
                try {
                    System.loadLibrary(LIBRARY_NAME);
                } catch (UnsatisfiedLinkError legacyMissing) {
                    missing.addSuppressed(legacyMissing);
                    throw missing;
                }
            }
        });
    }

    public static void _loadFromDir(File dir) {
        File library = new File(dir, System.mapLibraryName(NATIVE_LIBRARY_NAME));
        if (!library.isFile()) {
            File legacy = new File(dir, System.mapLibraryName(LIBRARY_NAME));
            if (legacy.isFile()) library = legacy;
        }
        _loadFromFile(library);
    }

    public static void _loadFromFile(File file) {
        String libPath = file.getAbsolutePath();
        loadNative(() -> {
            M3Log.debug("Loading " + libPath);
            System.load(libPath);
        });
    }

    private static String property(String suffix) {
        String value = System.getProperty("m3.graphics." + suffix);
        return value != null ? value : System.getProperty("skija." + suffix);
    }

    private static synchronized void loadNative(Runnable loader) {
        if (_loaded || loading) return;
        loading = true;
        try {
            loader.run();
            // Other threads wait for the end of this call: the library is not usable before.
            _nAfterLoad();
            _loaded = true;
        } finally {
            loading = false;
        }
    }

    public static File _extract(M3ResourceFinder finder, String resourcePath, String fileName, File tempDir) {
        try {
            File file;
            URL url = finder.findResource(resourcePath + fileName);
            if (url == null) {
                file = new File(fileName);
                if (!file.exists()) throw new UnsatisfiedLinkError("Library file " + fileName + " not found in " + resourcePath);
            } else if ("file".equals(url.getProtocol())) {
                file = new File(url.toURI());
            } else {
                file = new File(tempDir, fileName);
                try (InputStream is = url.openStream()) {
                    if (file.exists() && file.length() != is.available()) {
                        file.delete();
                    }
                    if (!file.exists()) {
                        if (!tempDir.exists()) {
                            tempDir.mkdirs();
                        }
                        File fileTmp = File.createTempFile(fileName, "tmp", tempDir);
                        try {
                            M3Log.debug("Extracting " + fileName + " to " + file + " via "
                                    + fileTmp);
                            Files.copy(is, fileTmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
                            Files.move(fileTmp.toPath(), file.toPath(),
                                    StandardCopyOption.ATOMIC_MOVE,
                                    StandardCopyOption.REPLACE_EXISTING);
                        } catch (IOException | RuntimeException | Error failure) {
                            // The temporary file goes with a failed extraction; the failure stays
                            // the one thrown, and a failed delete is added to it.
                            try {
                                Files.deleteIfExists(fileTmp.toPath());
                            } catch (IOException | RuntimeException deleteFailure) {
                                failure.addSuppressed(deleteFailure);
                            }
                            throw failure;
                        }
                    }
                }
            }
            return file;
        } catch (final java.lang.Throwable $ex) {
            throw M3SneakyThrow.sneakyThrow($ex);
        }
    }

    public static native void _nAfterLoad();
}
