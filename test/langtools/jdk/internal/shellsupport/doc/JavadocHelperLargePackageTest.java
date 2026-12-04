/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary JavadocHelper must resolve every doc comment of a package with many
 *          top-level types without pinning one JavacTask per source file, and must
 *          return identical results after its per-source cache entries are reclaimed
 * @modules jdk.compiler/jdk.internal.shellsupport.doc
 * @run main/othervm/timeout=600 -Xmx128m JavadocHelperLargePackageTest
 */

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.Element;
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
 * be reclaimable; the second pass then re-resolves reclaimed entries and must observe
 * exactly the same doc comments.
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
                Map<String, String> second = resolveAll(helper, types);
                check(first.equals(second), "doc comments changed after cache reclamation");
                for (TypeElement type : types) {
                    for (Element member : type.getEnclosedElements()) {
                        Element source = helper.getSourceElement(member);
                        check(source.getKind() == member.getKind()
                                && source.getSimpleName().contentEquals(member.getSimpleName()),
                                "source element mismatch for " + type + "." + member);
                    }
                }
            }
        }
        System.out.println("PASS: resolved " + (2 * TYPES + 1) + " doc comments twice under "
                + (Runtime.getRuntime().maxMemory() >> 20) + "m");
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
