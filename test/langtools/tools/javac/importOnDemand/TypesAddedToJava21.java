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
 *          Java 21 does not change a name that Java 21 finds through another import on demand,
 *          and an added instance method does not clash with a method of Java 21 code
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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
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

    private static final Set<String> INSTANCE_METHODS_NEW_IN_JDK_21 = names("""
            com.sun.management.ThreadMXBean getTotalThreadAllocatedBytes
            com.sun.source.doctree.DocTreeVisitor visitEscape
            com.sun.source.tree.CaseTree getGuard
            com.sun.source.tree.TreeVisitor visitAnyPattern visitStringTemplate
            com.sun.source.util.DocTreeFactory newEscapeTree
            com.sun.source.util.DocTreeScanner visitEscape
            com.sun.source.util.SimpleDocTreeVisitor visitEscape
            com.sun.source.util.SimpleTreeVisitor visitAnyPattern visitStringTemplate
            com.sun.source.util.TreeScanner visitAnyPattern visitStringTemplate
            java.lang.foreign.SymbolLookup or
            java.net.http.HttpClient awaitTermination close isTerminated shutdown shutdownNow
            java.util.ArrayList addFirst addLast getFirst getLast removeFirst removeLast
            java.util.Deque reversed
            java.util.LinkedHashMap putFirst putLast reversed sequencedEntrySet sequencedKeySet
            java.util.LinkedHashMap sequencedValues
            java.util.LinkedHashSet addFirst addLast getFirst getLast removeFirst removeLast
            java.util.LinkedHashSet reversed
            java.util.LinkedList reversed
            java.util.List addFirst addLast getFirst getLast removeFirst removeLast reversed
            java.util.NavigableMap reversed
            java.util.NavigableSet removeFirst removeLast reversed
            java.util.SortedMap putFirst putLast reversed
            java.util.SortedSet addFirst addLast getFirst getLast removeFirst removeLast reversed
            java.util.TreeMap putFirst putLast
            java.util.TreeSet addFirst addLast
            java.util.concurrent.ConcurrentSkipListMap putFirst putLast
            java.util.concurrent.ConcurrentSkipListSet addFirst addLast
            java.util.concurrent.CopyOnWriteArrayList addFirst addLast getFirst getLast removeFirst
            java.util.concurrent.CopyOnWriteArrayList removeLast reversed
            javax.lang.model.element.TypeElement isUnnamed
            javax.lang.model.element.VariableElement isUnnamed
            jdk.jshell.spi.ExecutionEnv console
            """);

    /** A method or static field; the parameters of a field are null. */
    private record Member(String owner, String name, List<String> parameters) {
        String qualifiedName() {
            return owner + '.' + name;
        }

        /** An expression that uses the member by its simple name. */
        String use() {
            return parameters == null ? name : parameters.stream()
                    .map(type -> type.equals("boolean") ? "false"
                            : "(" + type + (type.matches("[a-z]+") ? ") 0" : ") null"))
                    .collect(Collectors.joining(", ", name + "(", ")"));
        }

        /** A class of a library with a member of this name, which has another type. */
        String declaration(String className, boolean sameParameters) {
            String rest = " = 1;";
            if (parameters != null) {
                rest = "(" + (!sameParameters ? "Object... p" : declaredParameters())
                        + ") { return 1; }";
            }
            return "public class " + className + " { public static Integer " + name + rest + " }";
        }

        String declaredParameters() {
            return IntStream.range(0, parameters.size())
                    .mapToObj(i -> parameters.get(i) + " p" + i)
                    .collect(Collectors.joining(", "));
        }
    }

    /** The names of packages and types, the static members of the types, and the instance methods
     *  that a class can inherit, each with the start of a class that inherits it.
     */
    private record Api(Set<String> types, Set<Member> members, Map<Member, String> inherited) {
        Api() {
            this(new TreeSet<>(), new HashSet<>(), new HashMap<>());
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
        System.out.println(added.types() + " " + added.members());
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

        Set<String> known = release20.inherited().keySet().stream().map(Member::qualifiedName)
                .collect(Collectors.toSet());
        added.inherited().keySet().removeIf(m -> known.contains(m.qualifiedName())
                || INSTANCE_METHODS_NEW_IN_JDK_21.contains(m.qualifiedName()));
        System.out.println(added.inherited().keySet());
        inheritedMethodsGiveWay(added.inherited());
        methodsOfJava21CodeRun();
        addedMethodsAreUsable();
        sameDescriptorInInterfaceFails();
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
        check(errors.isEmpty(), "Add a new member to Resolve.addedMembers: " + errors);
    }

    /** A method of an enclosing or of the same class is found, not the added method. */
    private static void inheritedMethodsGiveWay(Map<Member, String> added) throws IOException {
        Set<String> names = added.keySet().stream().map(Member::qualifiedName)
                .collect(Collectors.toSet());
        for (String name : List.of("java.lang.Object.toAdapter",
                "java.lang.Runnable.progressMonitor", "java.util.ArrayList.copyRangeToArray")) {
            check(names.contains(name), name + " not found");
        }
        List<JavaFileObject> units = new ArrayList<>();
        int i = 0;
        for (Member member : added.keySet()) {
            i++;
            units.add(source("Outer" + i, """
                    class Outer%d {
                        static Integer %s(Object... p) { return 1; }
                        %s
                        Integer field = %s; }
                    }
                    """.formatted(i, member.name(), added.get(member), member.use())));
            for (String modifier : List.of("private ", "", "static ")) {
                String type = "Same" + ++i;
                units.add(source(type, """
                        class %s {
                            %s
                            %sInteger %s(%s) throws Exception { return 1; }
                            Integer use() throws Exception { return %s; } }
                        }
                        """.formatted(type, added.get(member), modifier, member.name(),
                                member.declaredParameters(), member.use())));
            }
        }
        List<String> errors = compile(units);
        check(errors.isEmpty(), "Add a new method to Resolve.addedMembers: " + errors);
    }

    /** Programs that a compiler for Java 21 accepts; each prints only what its own method gives. */
    private static void methodsOfJava21CodeRun() throws Exception {
        List<JavaFileObject> units = List.of(source("library.Adapters", """
                package library;
                public class Adapters {
                    public static String toAdapter(Object type) { return "library"; }
                }
                """), source("Main", """
                import static library.Adapters.toAdapter;
                import java.io.IOException;
                import java.security.spec.NamedParameterSpec;
                import java.util.ArrayList;
                import java.util.List;
                import java.util.function.Consumer;
                import java.util.function.Function;
                public class Main {
                    public static final List<Object> RESULTS = new ArrayList<>();
                    static final int ML_KEM_512 = 512;
                    static String progressMonitor() { return "outer"; }
                    interface Monitored { default String progressMonitor() { return "default"; } }
                    interface Progress { String progressMonitor(); }
                    @FunctionalInterface interface Adapter { <T> T toAdapter(Class<T> type); }
                    @FunctionalInterface interface Wild { Object toAdapter(Class<?> type); }
                    interface Named { default String toAdapter(Class<?> type) { return "named"; } }
                    static class Base { public String progressMonitor() { return "base"; } }
                    static class Nested implements Runnable {
                        public void run() { Object o = progressMonitor(); RESULTS.add(o); }
                    }
                    static class Own implements Runnable {
                        public void run() { RESULTS.add(progressMonitor()); }
                        private Object progressMonitor() { return "own"; }
                    }
                    static class Thrower implements Runnable {
                        public void run() {
                            try { RESULTS.add(progressMonitor()); } catch (IOException e) { }
                        }
                        public Object progressMonitor() throws IOException { return "thrower"; }
                    }
                    static class Both implements Runnable, Monitored {
                        public void run() { RESULTS.add(progressMonitor()); }
                    }
                    static class Inherited extends Base implements Runnable, Progress {
                        public void run() { RESULTS.add(progressMonitor()); }
                    }
                    static class Wide {
                        Object toAdapter(Object type) { return "wide"; }
                        Object toAdpater(Object type) { return "wider"; }
                    }
                    static class Same {
                        private <T> T toAdapter(Class<T> type) { return type.cast("same"); }
                    }
                    static class Static {
                        static String toAdapter(Class<?> type) { return "static"; }
                    }
                    static class Default implements Named { }
                    static class Spec extends NamedParameterSpec {
                        Spec() { super(""); }
                        static Object size() { return ML_KEM_512; }
                    }
                    static class Imported { static Object adapt() { return toAdapter("x"); } }
                    static <T> T cast(Class<T> type) { return type.cast("cast"); }
                    static Object apply(Function<Object, Object> f) { return f.apply("x"); }
                    static Object apply(Consumer<Object> c) { return "wrong"; }
                    static {
                        new Runnable() {
                            public void run() { Object o = progressMonitor(); RESULTS.add(o); }
                        }.run();
                        List.of(new Nested(), new Own(), new Thrower(), new Both(),
                                new Inherited()).forEach(Runnable::run);
                        RESULTS.add(new Wide().toAdapter(String.class));
                        RESULTS.add(apply(new Wide()::toAdpater));
                        RESULTS.add(new Same().toAdapter(String.class));
                        RESULTS.add(Static.toAdapter(String.class));
                        RESULTS.add(new Default().toAdapter(String.class));
                        RESULTS.add(Imported.adapt());
                        RESULTS.add(Spec.size());
                        Adapter adapter = Main::cast;
                        Wild wild = type -> "wild";
                        RESULTS.add(adapter.toAdapter(String.class));
                        RESULTS.add(wild.toAdapter(String.class));
                    }
                }
                """));
        Object results = run(units, "RESULTS");
        check(results.toString().equals("[outer, outer, own, thrower, default, base, wide, wider, "
                + "same, static, named, library, 512, cast, wild]"), results.toString());
    }

    /** Code for this JDK can call and override the added methods. */
    private static void addedMethodsAreUsable() throws Exception {
        Object results = run(List.of(source("Main", """
                import java.util.ArrayList;
                import java.util.List;
                import java.util.concurrent.ProgressMonitor;
                import java.util.concurrent.ProgressMonitors;
                import java.util.function.Supplier;
                public class Main {
                    public static final List<Object> RESULTS = new ArrayList<>();
                    static class Task implements Runnable {
                        final ProgressMonitor monitor = ProgressMonitors.current();
                        public void run() { }
                        @Override public ProgressMonitor progressMonitor() { return monitor; }
                        @Override public <T> T toAdapter(Class<T> type) { return type.cast("t"); }
                    }
                    static {
                        Task task = new Task();
                        Runnable runnable = task;
                        Supplier<ProgressMonitor> monitor = runnable::progressMonitor;
                        RESULTS.add(monitor.get() == task.monitor);
                        RESULTS.add(((Runnable) () -> { }).progressMonitor() != null);
                        RESULTS.add(task.toAdpater(String.class));
                        RESULTS.add("text".toAdapter(CharSequence.class));
                    }
                }
                """)), "RESULTS");
        check(results.toString().equals("[true, true, t, text]"), results.toString());
        List<String> errors = compile(List.of(source("Wrong", """
                class Wrong implements Runnable {
                    public void run() { }
                    @Override public String progressMonitor() { return ""; }
                }
                """)));
        check(errors.size() == 2 && errors.get(0)
                .startsWith("compiler.err.override.incompatible.ret"), errors.toString());
    }

    /** The JVM would call the method of Object, so this remains an error. */
    private static void sameDescriptorInInterfaceFails() throws IOException {
        for (String method : List.of("<T> T toAdapter(Class<T> type)",
                "Object toAdapter(Class<?> type)")) {
            check(compile(List.of(source("Adapter", "interface Adapter { default " + method
                    + " { return null; } }"))).size() == 1, method);
        }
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
        Object text = run(List.of(source("library.Util", """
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
                """)), "TEXT");
        // the added methods are used where the library has none for the arguments
        check(text.equals("library1 library bcML-DSA-44"), text.toString());
    }

    /** Compiles the sources and returns the value of a field of the class Main. */
    private static Object run(List<JavaFileObject> units, String field) throws Exception {
        Path classes = Files.createDirectories(Path.of("classes" + field));
        check(compile(units, "-d", classes.toString()).isEmpty(), "Main");
        try (var loader = new URLClassLoader(new URL[] {classes.toUri().toURL()})) {
            return loader.loadClass("Main").getField(field).get(null);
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
                found.members().add(member(name, member, types));
            }
        }
        String subclass = subclass(type, types);
        if (subclass != null) {
            // an override is not an addition, so release 20 counts with all it inherits
            for (Element member : known == null ? elements.getAllMembers(type)
                    : type.getEnclosedElements()) {
                if (member.getKind() == ElementKind.METHOD && isPublicOrProtected(member)
                        && !member.getModifiers().contains(Modifier.STATIC)) {
                    found.inherited().put(member(name, member, types), subclass);
                }
            }
        }
    }

    private static Member member(String owner, Element member, Types types) {
        return new Member(owner, member.getSimpleName().toString(),
                member instanceof ExecutableElement method ? parameters(method, types) : null);
    }

    private static List<String> parameters(ExecutableElement method, Types types) {
        return method.getParameters().stream()
                .map(p -> types.erasure(p.asType()).toString()).toList();
    }

    /** Returns the start of an abstract class that extends or implements the type, or null. */
    private static String subclass(TypeElement type, Types types) {
        if (type.getModifiers().contains(Modifier.FINAL)
                || type.getModifiers().contains(Modifier.SEALED)) {
            return null;
        }
        String start = "static abstract class Inner "
                + (type.getKind().isInterface() ? "implements " : "extends ")
                + type.getQualifiedName() + " { ";
        if (type.getKind().isInterface()) {
            return start;
        }
        return ElementFilter.constructorsIn(type.getEnclosedElements()).stream()
                .filter(TypesAddedToJava21::isPublicOrProtected)
                .map(c -> new Member("", "super", parameters(c, types)).use())
                .min(Comparator.comparing(String::length).thenComparing(String::toString))
                .map(use -> start + "Inner() throws Throwable { " + use + "; } ")
                .orElse(null);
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
