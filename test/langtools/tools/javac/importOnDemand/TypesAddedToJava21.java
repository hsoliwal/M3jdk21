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
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @summary A type that this JDK adds to a package or class of Java 21 does not make a name
 *          ambiguous that Java 21 finds through another import on demand
 * @modules jdk.compiler java.desktop
 * @run main/othervm -Xmx1g TypesAddedToJava21
 */

import com.sun.source.util.JavacTask;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.ModuleElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/**
 * Finds the added types by comparison with the API of release 20, which every JDK carries for
 * {@code --release 20}. The types that JDK 21 itself added after release 20 are a closed list.
 */
public class TypesAddedToJava21 {
    private static final Set<String> NEW_IN_JDK_21 = Set.of(
            "com.sun.source.doctree.EscapeTree",
            "com.sun.source.tree.AnyPatternTree",
            "com.sun.source.tree.StringTemplateTree",
            "java.lang.ScopedValue",
            "java.lang.StringTemplate",
            "java.lang.constant.ModuleDesc",
            "java.lang.constant.PackageDesc",
            "java.lang.foreign.AddressLayout",
            "java.lang.foreign.MemorySegment$Scope",
            "java.lang.runtime.TemplateRuntime",
            "java.util.FormatProcessor",
            "java.util.SequencedCollection",
            "java.util.SequencedMap",
            "java.util.SequencedSet",
            "java.util.concurrent.StructureViolationException",
            "java.util.concurrent.StructuredTaskScope",
            "javax.crypto.DecapsulateException",
            "javax.crypto.KEM",
            "javax.crypto.KEMSpi",
            "jdk.jshell.JShellConsole");

    public static void main(String[] args) throws IOException {
        Set<String> added = findAddedTypes();
        System.out.println(added);
        for (String name : List.of("java.util.concurrent.ProgressMonitor", "java.util.Strings",
                "java.util.stream.Gatherer", "java.lang.String$XmlVersion")) {
            check(added.contains(name), name + " not found");
        }
        otherTypeIsFound(added);
        realProgramsCompile();
        otherClashesRemain();
    }

    /** The library type is found beside each added type, which is still found elsewhere. */
    private static void otherTypeIsFound(Set<String> added) throws IOException {
        List<JavaFileObject> units = new ArrayList<>();
        int i = 0;
        for (String name : added) {
            int dot = Math.max(name.lastIndexOf('.'), name.lastIndexOf('$'));
            String simple = name.substring(dot + 1);
            String owner = name.substring(0, dot);
            String type = owner + '.' + simple;
            String importAdded = "import " + (name.indexOf('$') < 0 ? "" : "static ") + owner;
            i++;
            units.add(source("library" + i + "." + simple,
                    "package library%d; public class %s {}".formatted(i, simple)));
            units.add(source("Before" + i, """
                    %s.*;
                    import library%d.*;
                    /** {@link %s} */
                    class Before%d { library%d.%s field = new %s(); }
                    """.formatted(importAdded, i, simple, i, i, simple, simple)));
            units.add(source("After" + i, """
                    import library%d.*;
                    %s.*;
                    class After%d { library%d.%s field = new %s(); }
                    """.formatted(i, importAdded, i, i, simple, simple)));
            units.add(source("Only" + i, """
                    %s.*;
                    class Only%d { Class<%s> field = %s.class; }
                    """.formatted(importAdded, i, type, simple)));
            units.add(source("Named" + i, """
                    %s.%s;
                    import library%d.*;
                    class Named%d { Class<%s> field = %s.class; }
                    """.formatted(importAdded, simple, i, i, type, simple)));
        }
        List<String> errors = compile(units);
        check(errors.isEmpty(), "Add a new type to Resolve.isAddedToJava21: " + errors);
    }

    private static void realProgramsCompile() throws IOException {
        String swing = """
                import %s.*;
                import %s.*;
                class Swing {
                    ExecutorService pool;
                    Class<javax.swing.ProgressMonitor> monitor = ProgressMonitor.class;
                }
                """;
        check(compile(List.of(source("Swing",
                swing.formatted("java.util.concurrent", "javax.swing")))).isEmpty(), "Swing last");
        check(compile(List.of(source("Swing",
                swing.formatted("javax.swing", "java.util.concurrent")))).isEmpty(), "Swing first");
        check(compile(List.of(source("library.Types", """
                package library;
                public class Types { public static class Strings {} }
                """), source("Nested", """
                import java.util.*;
                import static library.Types.*;
                class Nested { library.Types.Strings field = new Strings(); }
                """))).isEmpty(), "type imported by a static import on demand");
    }

    private static void otherClashesRemain() throws IOException {
        String ambiguous = "compiler.err.ref.ambiguous";
        check(compile(List.of(source("Lists", """
                import java.awt.*;
                import java.util.*;
                class Lists { List list; }
                """))).equals(List.of(ambiguous)), "java.util.List and java.awt.List");
        JavaFileObject first = source("first.Strings", "package first; public class Strings {}");
        JavaFileObject second = source("second.Strings", "package second; public class Strings {}");
        JavaFileObject map = source("first.SequencedMap",
                "package first; public class SequencedMap {}");
        for (String order : List.of("first second java.util", "first java.util second",
                "java.util first second")) {
            String imports = "import " + order.replace(" ", ".*; import ") + ".*; ";
            check(compile(List.of(first, second, source("Libraries",
                    imports + "class Libraries { Strings strings; }")))
                    .equals(List.of(ambiguous)), order);
        }
        check(compile(List.of(map, source("Maps", """
                import first.*;
                import java.util.*;
                class Maps { SequencedMap map; }
                """))).equals(List.of(ambiguous)), "a type of JDK 21");
    }

    /** Returns the types with an owner in Java 21 that Java 21 does not have. */
    private static Set<String> findAddedTypes() throws IOException {
        Set<String> release20 = new HashSet<>();
        findTypes(release20, null, "--release", "20");
        Set<String> added = new TreeSet<>();
        findTypes(added, release20);
        added.removeAll(release20);
        added.removeAll(NEW_IN_JDK_21);
        return added;
    }

    /** Finds packages and types; if known is not null, only types in known packages and types. */
    private static void findTypes(Set<String> found, Set<String> known, String... options)
            throws IOException {
        JavacTask task = (JavacTask) ToolProvider.getSystemJavaCompiler().getTask(null, null, null,
                List.of(options), null, List.of(source("Empty", "class Empty {}")));
        task.analyze();
        Elements elements = task.getElements();
        for (ModuleElement module : elements.getAllModuleElements()) {
            for (var exports : ElementFilter.exportsIn(module.getDirectives())) {
                String name = exports.getPackage().getQualifiedName().toString();
                if (exports.getTargetModules() != null || known != null && !known.contains(name)) {
                    continue;
                }
                found.add(name);
                for (var type : ElementFilter.typesIn(exports.getPackage().getEnclosedElements())) {
                    addType(found, known, elements, type);
                }
            }
        }
    }

    private static void addType(Set<String> found, Set<String> known, Elements elements,
            TypeElement type) {
        Set<Modifier> modifiers = type.getModifiers();
        if (modifiers.contains(Modifier.PUBLIC) || modifiers.contains(Modifier.PROTECTED)) {
            String name = elements.getBinaryName(type).toString();
            found.add(name);
            if (known == null || known.contains(name)) {
                for (TypeElement member : ElementFilter.typesIn(type.getEnclosedElements())) {
                    addType(found, known, elements, member);
                }
            }
        }
    }

    /** Returns the codes of the errors. */
    private static List<String> compile(List<JavaFileObject> units) throws IOException {
        List<String> errors = new ArrayList<>();
        JavacTask task = (JavacTask) ToolProvider.getSystemJavaCompiler().getTask(null, null,
                diagnostic -> {
                    if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                        System.out.println(diagnostic);
                        errors.add(diagnostic.getCode());
                    }
                }, List.of("-proc:none", "-Xdoclint:reference", "-Xmaxerrs", "1000"), null, units);
        task.analyze();
        return errors;
    }

    private static JavaFileObject source(String name, String text) {
        URI uri = URI.create("memory:///" + name.replace('.', '/') + ".java");
        return new SimpleJavaFileObject(uri, JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return text;
            }
        };
    }

    private static void check(boolean passed, String message) {
        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
