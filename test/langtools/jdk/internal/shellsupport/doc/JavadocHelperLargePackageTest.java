/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * The run time depends on the collector, not on the test logic: with -Xmx128m the
 * slower collectors spend most of it collecting. On a loaded host Serial took 498 s
 * and Parallel 534 s, too close to the earlier 600 s limit for a lane that runs jtreg
 * with timeout factor 1, so the limit is 1800 s. Epsilon never reclaims memory, so the
 * soft references could not be cleared and the test cannot pass under it.
 */

/*
 * @test
 * @summary JavadocHelper must resolve every doc comment of a package with many
 *          top-level types without pinning one JavacTask per source file, must
 *          return identical results after all soft references have been cleared, and
 *          must still resolve every type and method from source
 * @requires vm.gc != "Epsilon"
 * @modules jdk.compiler/jdk.internal.shellsupport.doc
 * @run main/othervm/timeout=1800 -Xmx128m JavadocHelperLargePackageTest
 */

import java.io.IOException;
import java.lang.ref.SoftReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticListener;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

import com.sun.source.util.JavacTask;
import jdk.internal.shellsupport.doc.JavadocHelper;

/**
 * The helper keeps one JavacTask per resolved source file. jshell and
 * JavadocHelperTest.testAllDocs use one helper for a whole package, so a strongly
 * retained cache grows with the number of top-level types in that package and
 * exhausted the 1024m testAllDocs heap on the M3 JDK image. Retaining every task for
 * this package needs more than 256m, so with a 128m heap the per-source entries must
 * be reclaimable. Before the second pass the test exhausts the heap, which clears every
 * soft reference, so the second pass re-parses reclaimed files and must observe exactly the
 * same doc comments. Element identity is not compared across passes: a re-parse yields new
 * javac objects for the same declarations.
 */
public class JavadocHelperLargePackageTest {
    private static final int TYPES = 300;
    private static final String BASE_DOC = "Base doc for n.\n @param p base parameter\n @return base result";

    public static void main(String[] args) throws Exception {
        Path root = Path.of("large-package").toAbsolutePath();
        Path sources = root.resolve("src");
        Path classes = Files.createDirectories(root.resolve("classes"));
        List<Path> files = writeSources(sources.resolve("big"));
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticListener<JavaFileObject> noErrors = d -> {
            if (d.getKind() == Diagnostic.Kind.ERROR) {
                throw new AssertionError(d.getMessage(null));
            }
        };
        try (StandardJavaFileManager fm = compiler.getStandardFileManager(null, null, null)) {
            boolean compiled = compiler.getTask(null, fm, noErrors, List.of("-d", classes.toString()), null,
                    fm.getJavaFileObjectsFromPaths(files)).call();
            check(compiled, "generated package did not compile");
        }
        try (StandardJavaFileManager fm = compiler.getStandardFileManager(null, null, null)) {
            fm.setLocationFromPaths(StandardLocation.CLASS_PATH, List.of(classes));
            JavacTask task = (JavacTask) compiler.getTask(null, fm, noErrors, null, null, null);
            List<TypeElement> types = new ArrayList<>(ElementFilter.typesIn(
                    task.getElements().getPackageElement("big").getEnclosedElements()));
            check(types.size() == TYPES + 1, "unexpected generated type count " + types.size());
            try (JavadocHelper helper = JavadocHelper.create(task, List.of(sources))) {
                Map<String, String> first = resolveAll(helper, types);
                check(first.size() == 2 * TYPES + 1, "unexpected resolved method count " + first.size());
                for (int i = 0; i < TYPES; i++) {
                    check(("Own doc for T" + i + ".m.\n @param p own parameter\n @return own result")
                            .equals(first.get("big.T" + i + ".m")), "own doc of T" + i + ".m: "
                            + first.get("big.T" + i + ".m"));
                    check(BASE_DOC.equals(first.get("big.T" + i + ".n")), "inherited doc of T" + i + ".n: "
                            + first.get("big.T" + i + ".n"));
                }
                check(BASE_DOC.equals(first.get("big.Base.n")), "Base.n doc: " + first.get("big.Base.n"));
                int cleared = reclaimSoftReferences();
                Map<String, String> second = resolveAll(helper, types);
                check(first.equals(second), "doc comments changed after cache reclamation");
                reclaimSoftReferences();
                checkSourceElements(helper, types);
                System.out.println("PASS: resolved " + (2 * TYPES + 1) + " doc comments twice under "
                        + (Runtime.getRuntime().maxMemory() >> 20) + "m; soft references cleared after "
                        + cleared + " MiB of pressure");
            }
        }
    }

    /**
     * getSourceElement returns its argument when no source is found, so a kind and name
     * comparison alone cannot fail. The generated classes are compiled without -parameters,
     * so a class-file parameter is named arg0; only an element resolved from source has the
     * declared name p.
     */
    private static void checkSourceElements(JavadocHelper helper, List<TypeElement> types)
            throws IOException {
        for (TypeElement type : types) {
            Element sourceType = helper.getSourceElement(type);
            check(sourceType != type && sourceType.getKind() == type.getKind()
                    && ((TypeElement) sourceType).getQualifiedName().contentEquals(type.getQualifiedName()),
                    "type " + type + " was not resolved from source");
            for (ExecutableElement method : ElementFilter.methodsIn(type.getEnclosedElements())) {
                String classFileName = method.getParameters().get(0).getSimpleName().toString();
                check(!"p".equals(classFileName), "class-file parameter of " + type + "." + method
                        + " already has the source name, so the check below would be vacuous");
                Element source = helper.getSourceElement(method);
                check(source != method && source.getKind() == ElementKind.METHOD
                        && source.getSimpleName().contentEquals(method.getSimpleName()),
                        "method " + type + "." + method + " was not resolved from source");
                String sourceName = ((ExecutableElement) source).getParameters().get(0).getSimpleName().toString();
                check("p".equals(sourceName), "source parameter of " + type + "." + method + ": " + sourceName);
            }
            for (Element member : type.getEnclosedElements()) {
                Element source = helper.getSourceElement(member);
                check(source.getKind() == member.getKind()
                        && source.getSimpleName().contentEquals(member.getSimpleName()),
                        "source element mismatch for " + type + "." + member);
            }
        }
    }

    /**
     * Allocates until the heap is exhausted. All softly reachable objects are cleared before
     * an OutOfMemoryError is thrown (java.lang.ref.SoftReference), so afterwards the helper
     * keeps only the source files it holds strongly. A sentinel soft reference confirms it.
     *
     * @return the number of MiB allocated
     */
    private static int reclaimSoftReferences() {
        SoftReference<Object> sentinel = new SoftReference<>(new Object());
        List<byte[]> pressure = new ArrayList<>();
        int allocated = 0;
        try {
            while (true) {
                pressure.add(new byte[1 << 20]);
                allocated++;
            }
        } catch (OutOfMemoryError expected) {
            // Every soft reference was cleared before this error was thrown.
        } finally {
            pressure.clear();
        }
        check(sentinel.get() == null, "sentinel soft reference was not cleared");
        return allocated;
    }

    private static Map<String, String> resolveAll(JavadocHelper helper, List<TypeElement> types)
            throws IOException {
        Map<String, String> docs = new HashMap<>();
        for (TypeElement type : types) {
            for (Element member : ElementFilter.methodsIn(type.getEnclosedElements())) {
                String doc = helper.getResolvedDocComment(member);
                check(doc != null, "missing doc for " + type + "." + member);
                docs.put(type.getQualifiedName() + "." + member.getSimpleName(), doc.strip());
            }
        }
        return docs;
    }

    private static List<Path> writeSources(Path directory) throws IOException {
        Files.createDirectories(directory);
        List<Path> files = new ArrayList<>();
        files.add(Files.writeString(directory.resolve("Base.java"), """
                package big;
                /** Base type. */
                public class Base {
                    /**
                     * Base doc for n.
                     * @param p base parameter
                     * @return base result
                     */
                    public String n(int p) { return null; }
                }
                """));
        for (int i = 0; i < TYPES; i++) {
            files.add(Files.writeString(directory.resolve("T" + i + ".java"), """
                    package big;
                    /** Type %1$d. */
                    public class T%1$d extends Base {
                        /**
                         * Own doc for T%1$d.m.
                         * @param p own parameter
                         * @return own result
                         */
                        public String m(int p) { return null; }
                        @Override
                        public String n(int p) { return null; }
                    }
                    """.formatted(i)));
        }
        return files;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
