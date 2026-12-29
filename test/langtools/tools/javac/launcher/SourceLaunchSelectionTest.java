// SPDX-License-Identifier: Apache-2.0
/*
 * @test
 * @summary Source mode preserves Java 21 main validation and constructs the selected program class;
 *          neighbouring files take part only in a program that does not compile without them
 * @enablePreview
 * @modules jdk.compiler/com.sun.tools.javac.launcher
 * @run junit SourceLaunchSelectionTest
 */

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.spi.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SourceLaunchSelectionTest {
    @Test
    void inheritedInstanceMainInNamedModule(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("module-info.java"), "module launch.example {}");
        var parent = Files.createDirectories(root.resolve("parent")).resolve("Base.java");
        Files.writeString(parent, """
                package parent;
                public abstract class Base {
                    protected void main(String[] args) {
                        System.out.print(getClass().getName() + ":" + String.join(",", args));
                    }
                }
                """);
        var entry = Files.createDirectories(root.resolve("app")).resolve("Entry.java");
        Files.writeString(entry, """
                package app;
                class Helper {}
                class Entry extends parent.Base {}
                """);
        var run = Run.of(entry);
        assertNull(run.exception(), run::toString);
        assertEquals("app.Entry:1,2,3", run.stdOut());
        assertEquals("app.Entry", run.result().programClass().getName());
    }

    @Test
    void firstClassWithMainKeepsPriority(@TempDir Path root) throws Exception {
        var file = Files.createDirectories(root.resolve("p")).resolve("Entry.java");
        Files.writeString(file, """
                package p;
                class First {
                    public static void main(String[] args) { System.out.print("first"); }
                }
                class Entry {
                    public static void main(String[] args) { System.out.print("second"); }
                }
                """);
        var run = Run.of(file);
        assertNull(run.exception(), run::toString);
        assertEquals("first", run.stdOut());
        assertEquals("p.First", run.result().programClass().getName());
    }

    @Test
    void invalidFirstMainAllowsFilenameFallback(@TempDir Path root) throws Exception {
        var file = Files.createDirectories(root.resolve("p")).resolve("Entry.java");
        var source = """
                package p;
                class Helper { %s }
                class Entry { public static void main(String[] args) { System.out.print("entry"); } }
                """;
        Files.writeString(file, source.formatted("public static int main(String[] args) { return 7; }"));
        var preview = Run.of(file);
        assertNull(preview.exception(), preview::toString);
        assertEquals("entry", preview.stdOut());
        assertEquals("p.Entry", preview.result().programClass().getName());

        // A public instance main with String[] is eligible only when preview is enabled.
        Files.writeString(file, source.formatted("public void main(String[] args) { System.out.print(\"helper\"); }"));
        var launcher = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java");
        var process = new ProcessBuilder(launcher.toString(), file.toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), output);
        assertEquals("entry", output);
    }

    @Test
    void directoryOtherThanPackageRunsFileAlone(@TempDir Path root) throws Exception {
        // JDK 21 runs the one file, whatever its directory and its neighbours are.
        Files.writeString(root.resolve("Helper.java"), "not a Java file");
        var file = Files.writeString(root.resolve("Entry.java"), """
                package com.acme;
                class Entry {
                    public static void main(String[] args) {
                        System.out.print(Helper.class.getName() + args[0]);
                    }
                }
                class Helper {}
                """);
        assertEquals("com.acme.Helper!", launch(file, "!"));
    }

    @Test
    void unnamedPackageNextToModuleRunsFileAlone(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("module-info.java"), "module m { requires missing; }");
        var file = Files.writeString(root.resolve("Entry.java"), """
                class Entry {
                    public static void main(String[] args) {
                        System.out.print(Entry.class.getModule().isNamed() + args[0]);
                    }
                }
                """);
        assertEquals("false!", launch(file, "!"));
    }

    @Test
    void exceptionOfFileRunAloneIsNotUnwrapped(@TempDir Path root) throws Exception {
        var file = Files.writeString(root.resolve("Entry.java"), """
                package com.acme;
                class Entry {
                    public static void main(String[] args) throws Exception {
                        Thread.setDefaultUncaughtExceptionHandler((thread, e) ->
                                System.out.print(e + " " + e.getStackTrace().length));
                        throw new java.lang.reflect.InvocationTargetException(null);
                    }
                }
                """);
        assertEquals("java.lang.reflect.InvocationTargetException 1", launch(file));
    }

    @Test
    void classPathComesBeforeNeighbours(@TempDir Path root) throws Exception {
        var helper = """
                public class %s {
                    public static String text = "%s ";
                }
                """;
        var library = Files.createDirectories(root.resolve("library"));
        var files = new ArrayList<>(List.of("-d", library.toString()));
        for (var name : List.of("Used", "Named")) {
            Files.writeString(root.resolve(name + ".java"), helper.formatted(name, "neighbour"));
            files.add(Files.writeString(library.resolve(name + ".java"),
                    helper.formatted(name, "library")).toString());
        }
        assertEquals(0, ToolProvider.findFirst("javac").orElseThrow()
                .run(System.out, System.err, files.toArray(String[]::new)));
        var file = Files.writeString(root.resolve("Entry.java"), """
                class Entry {
                    public static void main(String[] args) throws Exception {
                        System.out.print(Used.text);
                        System.out.print(Class.forName("Named").getField("text").get(null));
                    }
                }
                """);
        assertEquals("library library ",
                launch(List.of("-cp", library.toString()), file));
        assertEquals("neighbour neighbour ", launch(file));
    }

    @Test
    void unrelatedNeighbourIsNotSeen(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("List.java"), "class List {}");
        Files.writeString(root.resolve("Map.java"), "not a Java file");
        var source = """
                import java.util.*;
                class Entry {
                    public static void main(String[] args) {
                        List<String> list = new ArrayList<>(List.of(args));
                        Map<String, Integer> map = %s;
                        System.out.print(list);
                        try {
                            Class.forName("Map");
                        } catch (ClassNotFoundException e) {
                            System.out.print(e.getMessage());
                        }
                    }
                }
                """;
        var file = root.resolve("Entry.java");
        Files.writeString(file, source.formatted("new HashMap<>()"));
        var run = Run.of(file);
        assertNull(run.exception(), run::toString);
        assertEquals("[1, 2, 3]Map", run.stdOut());

        // The errors are those of the file alone, too.
        for (var value : List.of("1", "missing")) {
            Files.writeString(file, source.formatted(value));
            run = Run.of(file);
            assertInstanceOf(com.sun.tools.javac.launcher.Fault.class, run.exception());
            assertTrue(run.stdErr().contains("Entry.java:5: error: "), run::toString);
            assertTrue(run.stdErr().endsWith("1 error" + System.lineSeparator()), run::toString);
        }
    }

    @Test
    void fileRunsAloneIfItsModuleDoesNotCompile(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("module-info.java"), "module m {}");
        var file = Files.createDirectories(root.resolve("p")).resolve("Entry.java");
        Files.writeString(file, """
                package p;
                class Entry {
                    public static void main(String[] args) {
                        System.out.print(Entry.class.getModule().isNamed());
                        System.out.print(new java.sql.Date(0).getTime());
                    }
                }
                """);
        assertEquals("false0", launch(file));
    }

    @Test
    void classFileInSourceRootOfModule(@TempDir Path root) throws Exception {
        // For example left there by "javac Other.java"; JDK 21 does not look at it.
        Files.writeString(root.resolve("module-info.java"), "module m {}");
        Files.write(root.resolve("Other.class"), new byte[] {1, 2, 3});
        var file = Files.createDirectories(root.resolve("p")).resolve("Entry.java");
        Files.writeString(file, """
                package p;
                class Entry {
                    public static void main(String[] args) { System.out.print("entry" + args[0]); }
                }
                """);
        assertEquals("entry!", launch(file, "!"));
    }

    @Test
    void resourcesOnClassPathKeepOrder(@TempDir Path root) throws Exception {
        var conf = Files.createDirectories(root.resolve("conf"));
        Files.writeString(conf.resolve("both.txt"), "conf");
        Files.writeString(root.resolve("both.txt"), "root");
        Files.writeString(root.resolve("one.txt"), "one");
        var file = Files.writeString(root.resolve("Entry.java"), """
                import java.net.URL;
                import java.util.Collections;
                class Entry {
                    public static void main(String[] args) throws Exception {
                        var loader = Entry.class.getClassLoader();
                        for (var name : args) {
                            System.out.print("[" + text(loader.getResource(name)));
                            for (var url : Collections.list(loader.getResources(name))) {
                                System.out.print(" " + text(url));
                            }
                            System.out.print("]");
                        }
                    }
                    static String text(URL url) throws java.io.IOException {
                        try (var in = url.openStream()) {
                            return new String(in.readAllBytes());
                        }
                    }
                }
                """);
        // JDK 21 prints this with both directories on the class path, each file once.
        var expected = "[conf conf root][one one]";
        assertEquals(expected, launch(List.of("-cp", conf + File.pathSeparator + root),
                file, "both.txt", "one.txt"));
        // The source root is searched in any case, after the class path.
        assertEquals(expected, launch(List.of("-cp", conf.toString()),
                file, "both.txt", "one.txt"));
    }

    private static String launch(Path file, String... args) throws Exception {
        return launch(List.of(), file, args);
    }

    private static String launch(List<String> options, Path file, String... args)
            throws Exception {
        var command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString()));
        command.addAll(options);
        command.add(file.toString());
        command.addAll(List.of(args));
        var process = new ProcessBuilder(command)
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        process.waitFor();
        return output;
    }

    @Test
    void privateConstructorCannotLaunch(@TempDir Path root) throws Exception {
        var file = Files.writeString(root.resolve("Private.java"), """
                class Private {
                    private Private() { System.out.print("constructed"); }
                    void main() { System.out.print("invoked"); }
                }
                """);
        var run = Run.of(file);
        assertInstanceOf(com.sun.tools.javac.launcher.Fault.class, run.exception());
        assertEquals("", run.stdOut());
    }

    @Test
    void previewMainMustAlsoReturnVoid(@TempDir Path root) throws Exception {
        var file = Files.writeString(root.resolve("Invalid.java"), """
                class Invalid {
                    public static int main(String[] args) {
                        System.out.print("invoked");
                        return 1;
                    }
                }
                """);
        var run = Run.of(file);
        assertInstanceOf(com.sun.tools.javac.launcher.Fault.class, run.exception());
        assertEquals("", run.stdOut());
    }
}
