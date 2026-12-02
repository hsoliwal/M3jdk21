// SPDX-License-Identifier: Apache-2.0
/*
 * @test
 * @summary Source mode preserves Java 21 main validation and constructs the selected program class
 * @enablePreview
 * @modules jdk.compiler/com.sun.tools.javac.launcher
 * @run junit SourceLaunchSelectionTest
 */

import java.nio.file.Files;
import java.nio.file.Path;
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
