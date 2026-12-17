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
 * @summary A type, static method or static field that this JDK adds to a package or class of
 *          Java 21 does not change a name that Java 21 finds through another import on demand
 * @modules jdk.compiler java.desktop
 * @run main/othervm -Xmx1g TypesAddedToJava21
 */

import com.sun.source.util.JavacTask;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.ModuleElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/**
 * Finds the added types and members by comparison with the API of release 20, which every JDK
 * carries for {@code --release 20}. What JDK 21 itself added after release 20 is a closed list.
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

    private static final Set<String> MEMBERS_NEW_IN_JDK_21 = names("""
            com.sun.source.doctree.DocTree$Kind ESCAPE
            com.sun.source.tree.Tree$Kind ANY_PATTERN TEMPLATE
            java.lang.Character isEmoji isEmojiComponent isEmojiModifier isEmojiModifierBase
            java.lang.Character isEmojiPresentation isExtendedPictographic
            java.lang.Math clamp
            java.lang.StrictMath clamp
            java.lang.constant.ConstantDescs BSM_CLASS_DATA BSM_CLASS_DATA_AT CLASS_INIT_NAME
            java.lang.constant.ConstantDescs INIT_NAME MTD_void
            java.lang.constant.MethodTypeDesc of
            java.lang.foreign.Arena global ofAuto ofConfined ofShared
            java.lang.foreign.Linker$Option captureStateLayout isTrivial
            java.lang.foreign.MemoryLayout$PathElement dereferenceElement groupElement
            java.lang.foreign.SymbolLookup libraryLookup
            java.lang.invoke.StringConcatFactory MAX_INDY_CONCAT_ARG_SLOTS
            java.lang.invoke.StringConcatFactory makeConcatWithTemplate
            java.lang.invoke.StringConcatFactory makeConcatWithTemplateCluster
            java.lang.invoke.StringConcatFactory makeConcatWithTemplateGetters
            java.lang.reflect.ClassFileFormatVersion RELEASE_21
            java.util.Collections newSequencedSetFromMap shuffle
            java.util.Collections unmodifiableSequencedCollection unmodifiableSequencedMap
            java.util.Collections unmodifiableSequencedSet
            java.util.Locale availableLocales caseFoldLanguageTag
            javax.lang.model.SourceVersion RELEASE_21
            javax.xml.crypto.dsig.SignatureMethod ED25519 ED448
            """);

    /** A static method or field; the parameters of a field are null. */
    private record Member(String owner, String name, List<String> parameters) {
        String qualifiedName() {
            return owner + '.' + name;
        }

        /** An expression that uses the member by its simple name. */
        String use() {
            return parameters == null ? name : parameters.stream()
                    .map(type -> type.equals("boolean") ? "false" : "(" + type + ") null")
                    .collect(Collectors.joining(", ", name + "(", ")"));
        }

        /** A class of a library with a member of this name, which has another type. */
        String declaration(String className, boolean sameParameters) {
            String rest = " = 1;";
            if (parameters != null) {
                rest = "(" + (!sameParameters ? "Object... p"
                        : IntStream.range(0, parameters.size())
                                .mapToObj(i -> parameters.get(i) + " p" + i)
                                .collect(Collectors.joining(", "))) + ") { return 1; }";
            }
            return "public class " + className + " { public static Integer " + name + rest + " }";
        }
    }

    /** The names of packages and types, and the static members of the types. */
    private record Api(Set<String> types, Set<Member> members) {
        Api() {
            this(new TreeSet<>(), new HashSet<>());
        }
    }

    public static void main(String[] args) throws Exception {
        Api release20 = new Api();
        findTypes(release20, null, "--release", "20");
        Api added = new Api();
        findTypes(added, release20.types());
        added.types().removeAll(release20.types());
        added.types().removeAll(NEW_IN_JDK_21);
        added.members().removeAll(release20.members());
        added.members().removeIf(m -> MEMBERS_NEW_IN_JDK_21.contains(m.qualifiedName()));
        System.out.println(added);
        for (String name : List.of("java.util.concurrent.ProgressMonitor", "java.util.Strings",
                "java.util.stream.Gatherer", "java.lang.String$XmlVersion")) {
            check(added.types().contains(name), name + " not found");
        }
        Set<String> names = added.members().stream().map(Member::qualifiedName)
                .collect(Collectors.toSet());
        for (String name : List.of("java.lang.String.stripToNull",
                "java.util.Collections.sortedList",
                "java.security.spec.NamedParameterSpec.ML_KEM_512")) {
            check(names.contains(name), name + " not found");
        }
        // Resolve knows the members by name, so no method of Java 21 can have the same name.
        for (Member member : release20.members()) {
            check(!names.contains(member.qualifiedName()), "Added overload: " + member);
        }
        otherTypeIsFound(added.types());
        otherMemberIsFound(added.members());
        realProgramsCompile();
        compiledMembersRun();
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

    /** The library member is found beside each added member, which is still found alone. */
    private static void otherMemberIsFound(Set<Member> added) throws IOException {
        List<JavaFileObject> units = new ArrayList<>();
        int i = 0;
        for (Member member : added) {
            i++;
            String owner = member.owner().replace('$', '.');
            for (String library : List.of("Same", "General")) {
                units.add(source("members" + i + "." + library, "package members" + i + "; "
                        + member.declaration(library, library.equals("Same"))));
                String program = """
                        import static %s.*;
                        import static %s.*;
                        class %s%d { Integer field = %s; }
                        """;
                String type = "members" + i + "." + library;
                units.add(source(library + "Last" + i,
                        program.formatted(owner, type, library + "Last", i, member.use())));
                units.add(source(library + "First" + i,
                        program.formatted(type, owner, library + "First", i, member.use())));
            }
            units.add(source("Alone" + i, """
                    import static %s.*;
                    class Alone%d { Object field = %s; }
                    """.formatted(owner, i, member.use())));
        }
        List<String> errors = compile(units);
        check(errors.isEmpty(), "Add a new member to Resolve.isMemberAddedToJava21: " + errors);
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
        check(compile(List.of(source("Types", """
                import static java.security.spec.NamedParameterSpec.*;
                class Types { int size = ML_KEM_512.size() + ML_DSA_44.getName().length(); }
                class ML_KEM_512 { static int size() { return 512; } }
                """))).isEmpty(), "type with the name of an added field");
    }

    private static void compiledMembersRun() throws Exception {
        Path classes = Files.createDirectories(Path.of("classes"));
        check(compile(List.of(source("library.Util", """
                package library;
                public class Util {
                    public static final String ML_KEM_512 = " library ";
                    public static String stripToNull(Object... values) {
                        return "library" + values.length;
                    }
                    public static String firstNonBlank(int value) { return "library"; }
                }
                """), source("Main", """
                import static java.lang.String.*;
                import static java.security.spec.NamedParameterSpec.*;
                import static library.Util.*;
                public class Main {
                    public static final String TEXT = stripToNull(" a ") + ML_KEM_512
                            + firstNonBlank("", "b") + trimToNull(" c ") + ML_DSA_44.getName();
                }
                """)), "-d", classes.toString()).isEmpty(), "Main");
        try (var loader = new URLClassLoader(new URL[] {classes.toUri().toURL()})) {
            Object text = loader.loadClass("Main").getField("TEXT").get(null);
            // the added methods are used where the library has none for the arguments
            check(text.equals("library1 library bcML-DSA-44"), text.toString());
        }
    }

    private static void otherClashesRemain() throws IOException {
        checkAmbiguous("java.util.List and java.awt.List", source("Lists", """
                import java.awt.*;
                import java.util.*;
                class Lists { List list; }
                """));
        JavaFileObject first = source("first.Strings", "package first; public class Strings {}");
        JavaFileObject second = source("second.Strings", "package second; public class Strings {}");
        JavaFileObject map = source("first.SequencedMap",
                "package first; public class SequencedMap {}");
        for (String order : List.of("first second java.util", "first java.util second",
                "java.util first second")) {
            String imports = "import " + order.replace(" ", ".*; import ") + ".*; ";
            checkAmbiguous(order, first, second, source("Libraries",
                    imports + "class Libraries { Strings strings; }"));
        }
        checkAmbiguous("a type of JDK 21", map, source("Maps", """
                import first.*;
                import java.util.*;
                class Maps { SequencedMap map; }
                """));

        String util = """
                package %s;
                public class Util {
                    public static final String ML_KEM_512 = "";
                    public static String stripToNull(String text) { return text; }
                }
                """;
        JavaFileObject firstUtil = source("first.Util", util.formatted("first"));
        JavaFileObject secondUtil = source("second.Util", util.formatted("second"));
        for (String use : List.of("ML_KEM_512", "stripToNull(\"\")")) {
            String program = "import static first.Util.*; import static second.Util.*; %s"
                    + "class Libraries { Object field = " + use + "; }";
            String plain = checkAmbiguous(use, firstUtil, secondUtil,
                    source("Libraries", program.formatted("")));
            String added = checkAmbiguous(use, firstUtil, secondUtil,
                    source("Libraries", program.formatted("import static java.lang.String.*; "
                            + "import static java.security.spec.NamedParameterSpec.*; ")));
            check(added.equals(plain), added + " instead of " + plain);
        }
    }

    /** Returns the message. */
    private static String checkAmbiguous(String name, JavaFileObject... units) throws IOException {
        List<String> errors = compile(List.of(units));
        check(errors.size() == 1 && errors.get(0).startsWith("compiler.err.ref.ambiguous"), name);
        return errors.get(0);
    }

    private static Set<String> names(String table) {
        Set<String> names = new HashSet<>();
        for (String line : table.lines().toList()) {
            String[] words = line.split(" ");
            for (int i = 1; i < words.length; i++) {
                names.add(words[0] + '.' + words[i]);
            }
        }
        return names;
    }

    /** Finds the API; if known is not null, only types and members in known packages and types. */
    private static void findTypes(Api found, Set<String> known, String... options)
            throws IOException {
        JavacTask task = (JavacTask) ToolProvider.getSystemJavaCompiler().getTask(null, null, null,
                List.of(options), null, List.of(source("Empty", "class Empty {}")));
        task.analyze();
        Elements elements = task.getElements();
        Types types = task.getTypes();
        for (ModuleElement module : elements.getAllModuleElements()) {
            for (var exports : ElementFilter.exportsIn(module.getDirectives())) {
                String name = exports.getPackage().getQualifiedName().toString();
                if (exports.getTargetModules() != null || known != null && !known.contains(name)) {
                    continue;
                }
                found.types().add(name);
                for (var type : ElementFilter.typesIn(exports.getPackage().getEnclosedElements())) {
                    addType(found, known, elements, types, type);
                }
            }
        }
    }

    private static void addType(Api found, Set<String> known, Elements elements, Types types,
            TypeElement type) {
        if (!isPublicOrProtected(type)) {
            return;
        }
        String name = elements.getBinaryName(type).toString();
        found.types().add(name);
        if (known != null && !known.contains(name)) {
            return;
        }
        for (Element member : type.getEnclosedElements()) {
            if (member instanceof TypeElement nested) {
                addType(found, known, elements, types, nested);
            } else if (isPublicOrProtected(member)
                    && member.getModifiers().contains(Modifier.STATIC)) {
                List<String> parameters = member instanceof ExecutableElement method
                        ? method.getParameters().stream()
                                .map(p -> types.erasure(p.asType()).toString()).toList()
                        : null;
                found.members().add(
                        new Member(name, member.getSimpleName().toString(), parameters));
            }
        }
    }

    private static boolean isPublicOrProtected(Element element) {
        Set<Modifier> modifiers = element.getModifiers();
        return modifiers.contains(Modifier.PUBLIC) || modifiers.contains(Modifier.PROTECTED);
    }

    /** Returns the codes and messages of the errors. */
    private static List<String> compile(List<JavaFileObject> units, String... output)
            throws IOException {
        List<String> options = new ArrayList<>(
                List.of("-proc:none", "-Xdoclint:reference", "-Xmaxerrs", "1000"));
        options.addAll(List.of(output));
        List<String> errors = new ArrayList<>();
        JavacTask task = (JavacTask) ToolProvider.getSystemJavaCompiler().getTask(null, null,
                diagnostic -> {
                    if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                        System.out.println(diagnostic);
                        errors.add(diagnostic.getCode() + " " + diagnostic.getMessage(Locale.ROOT));
                    }
                }, options, null, units);
        if (output.length == 0) {
            task.analyze();
        } else {
            task.call();
        }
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
