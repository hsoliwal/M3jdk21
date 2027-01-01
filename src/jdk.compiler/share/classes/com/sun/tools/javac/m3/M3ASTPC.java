/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * Copyright (c) 2000, 2022, Oracle and/or its affiliates. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation. Oracle designates this
 * particular file as subject to the "Classpath" exception as provided
 * by Oracle in the LICENSE file that accompanied this code.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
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
package com.sun.tools.javac.m3;

/*
 * Modified 2026-10-21 by Synexia (Hitesh Soliwal and contributors): added
 * shared partial build facts and bounded receipt transport in this javac owner.
 * Modified 2026-10-22: added the memoized typed method-facts projection.
 * Modified 2026-11-02: added attributed relationships and success-only transport.
 */

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.M3AST;
import com.sun.source.util.Plugin;
import com.sun.source.util.TaskEvent;
import com.sun.source.util.TaskListener;
import com.sun.source.util.Trees;
import com.sun.tools.javac.api.BasicJavacTask;
import com.sun.tools.javac.api.MultiTaskListener;
import com.sun.tools.javac.code.Kinds;
import com.sun.tools.javac.code.Flags;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.code.TypeTag;
import com.sun.tools.javac.code.Types;
import com.sun.tools.javac.tree.JCTree;
import com.sun.tools.javac.tree.TreeInfo;
import com.sun.tools.javac.tree.TreeScanner;
import com.sun.tools.javac.main.Arguments;
import com.sun.tools.javac.main.JavaCompiler;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;
import com.sun.tools.javac.util.Context;
import com.sun.tools.javac.util.ClientCodeException;
import com.sun.tools.javac.util.Log;
import com.sun.tools.javac.util.Options;
import com.sun.tools.javac.util.Names;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.WeakReference;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.HashMap;
import javax.tools.JavaFileObject;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import javax.lang.model.element.TypeElement;

import static com.sun.source.util.M3AST.MethodFacts.*;

/** The existing javac task owns M3 capture; no global parser or AST cache. */
public final class M3ASTPC implements Plugin {
    private static final Context.Key<Session> KEY = new Context.Key<>();
    private static final M3AST.Projection<M3AST.BuildFacts> BUILD_FACTS =
            new M3AST.Projection<>("javac-build-facts-v1", M3ASTPC::captureBuildFacts);
    private static final M3AST.Projection<M3AST.MethodFacts> METHOD_FACTS =
            new M3AST.Projection<>("javac-method-facts-v1", M3ASTPC::captureMethodFacts);
    private static final M3AST.Projection<M3AST.RelationshipFacts> RELATIONSHIP_FACTS =
            new M3AST.Projection<>("javac-relationship-facts-v1", M3ASTPC::captureRelationshipFacts);

    public M3ASTPC() { }

    @Override public String getName() { return "M3AST"; }

    @Override public void init(JavacTask task, String... args) {
        boolean retainSyntax = false;
        Path trace = null;
        Path image = null;
        Path slots = null;
        Path facts = null;
        UUID factsId = null;
        M3CompilerPatternHints.Mode hintsMode = null;
        Path hintFile = null;
        Path relations = null;
        String relationContext = null;
        boolean fold = false;
        String sourceScope = null;
        String interpret = null;
        String interpretArgs = null;
        for (String arg : args) {
            if (arg.equals("lossless") && !retainSyntax) retainSyntax = true;
            else if (arg.equals("fold-expressions") && !fold) fold = true;
            else if (arg.startsWith("trace=") && trace == null)
                trace = Path.of(arg.substring("trace=".length()));
            else if (arg.startsWith("image=") && image == null)
                image = Path.of(arg.substring("image=".length()));
            else if (arg.startsWith("slots=") && slots == null)
                slots = Path.of(arg.substring("slots=".length()));
            else if (arg.startsWith("relationOut=") && relations == null) {
                String path = arg.substring("relationOut=".length());
                if (path.isEmpty()) throw new IllegalArgumentException("empty M3AST relationOut");
                relations = Path.of(path).toAbsolutePath().normalize();
                if (relations.getFileName() == null)
                    throw new IllegalArgumentException("M3AST relationOut requires a file");
            }
            else if (arg.startsWith("relationContext=") && relationContext == null) {
                relationContext = arg.substring("relationContext=".length());
                if (!relationContext.equals("UNKNOWN")) {
                    if (relationContext.length() != 64
                            || !HexFormat.of().formatHex(HexFormat.of().parseHex(relationContext))
                                    .equals(relationContext))
                        throw new IllegalArgumentException("M3AST relationContext requires lowercase SHA-256 or UNKNOWN");
                }
            }
            else if (arg.startsWith("facts64=") && facts == null)
                facts = factsPath(arg.substring("facts64=".length()));
            else if (arg.startsWith("hints=") && hintsMode == null)
                hintsMode = M3CompilerPatternHints.Mode.parse(arg.substring("hints=".length()));
            else if (arg.startsWith("hintfile=") && hintFile == null
                    && arg.length() > "hintfile=".length())
                hintFile = Path.of(arg.substring("hintfile=".length())).toAbsolutePath().normalize();
            else if (arg.startsWith("factsid=") && factsId == null) {
                String text = arg.substring("factsid=".length());
                factsId = UUID.fromString(text);
                if (!factsId.toString().equals(text))
                    throw new IllegalArgumentException("M3AST factsid requires a canonical UUID");
            }
            else if (arg.startsWith("scope=") && sourceScope == null)
                sourceScope = arg.substring("scope=".length());
            else if (arg.startsWith("interpret=") && interpret == null)
                interpret = arg.substring("interpret=".length());
            else if (arg.startsWith("interpretArgs=") && interpretArgs == null)
                interpretArgs = arg.substring("interpretArgs=".length());
            else throw new IllegalArgumentException("unknown or duplicate M3AST option: " + arg);
        }
        if (interpretArgs != null && interpret == null)
            throw new IllegalArgumentException("M3AST interpretArgs requires interpret");
        if (image == null && (slots != null || fold))
            throw new IllegalArgumentException("M3AST slots/fold-expressions require image");
        if (trace != null && (sameOutput(trace, image) || sameOutput(trace, slots)))
            throw new IllegalArgumentException("M3AST trace must differ from image and slots");
        if ((facts == null) != (factsId == null))
            throw new IllegalArgumentException("M3AST facts64 and factsid must be selected together");
        if (facts != null && (sameOutput(facts, trace) || sameOutput(facts, image)
                || sameOutput(facts, slots)))
            throw new IllegalArgumentException("M3AST facts output must differ from trace, image and slots");
        if (hintsMode == null && hintFile != null
                || hintsMode != null && hintsMode.receipts() != (hintFile != null))
            throw new IllegalArgumentException("M3AST hintfile requires hints=receipts or hints=both");
        if (hintFile != null && (sameOutput(hintFile, trace) || sameOutput(hintFile, image)
                || sameOutput(hintFile, slots) || sameOutput(hintFile, facts)))
            throw new IllegalArgumentException("M3AST hintfile collides with another output");
        if (relations == null && relationContext != null)
            throw new IllegalArgumentException("M3AST relationContext requires relationOut");
        if (relations != null && (sameOutput(relations, trace) || sameOutput(relations, image)
                || sameOutput(relations, slots) || sameOutput(relations, facts)))
            throw new IllegalArgumentException("M3AST relationship output must differ from all other outputs");
        Session session = (Session) (sourceScope == null ? open(task, retainSyntax || relations != null)
                : open(task, retainSyntax || relations != null, sourceScope(task, sourceScope)));
        try {
            if (interpret != null) {
                if (!Options.instance(session.context).isSet(com.sun.tools.javac.main.Option.
                    PROC, "none"))
                    throw new
                        IllegalArgumentException("M3AST interpret requires explicit -proc:none");
                if (session.interpretPreview != null)
                    throw new
                        IllegalArgumentException("M3AST interpret already selected for this task");
                var inputSources = Arguments.instance(session.context).getFileObjects();
                session.interpretPreview = interpretArgs == null
                        ? new M3InterpretPreview(interpret, inputSources)
                        : new M3InterpretInputs(interpret, interpretArgs, inputSources);
                session.addConsumer(session.interpretPreview);
            }
            if (relations != null) {
                if (session.relationshipReceipt != null)
                    throw new IllegalArgumentException("M3AST relationship output already selected for this task");
                RelationshipReceipt receipt = new RelationshipReceipt(relations,
                        relationContext == null ? "UNKNOWN" : relationContext,
                        Arguments.instance(session.context).getFileObjects(), trace, image, slots, facts);
                session.addConsumer(receipt);
                session.relationshipReceipt = receipt;
            }
            // Reuse javac's actual processor/plugin loader, including module paths.
            var loader = JavacProcessingEnvironment.instance(session.context)
                    .getServiceLoader(M3AST.Consumer.class);
            for (M3AST.Consumer consumer : loader) session.addConsumer(consumer);
            if (image != null)
                session.addConsumer(M3PrimitiveImageCompiler.consumer(image, slots, fold));
            if (trace != null) session.addConsumer(new Trace(trace));
            if (facts != null) {
                if (session.factsReceipt != null)
                    throw new IllegalArgumentException("M3AST facts output already selected for this task");
                FactsReceipt receipt = new FactsReceipt(facts, factsId);
                session.addConsumer(receipt);
                session.factsReceipt = receipt;
            }
            // The original javac ANALYZE event and memoized M3AST.MethodFacts supply
            // compiler-wide MOP hints. No @Sortable annotation or second parser needed.
            if (hintsMode != null)
                session.addConsumer(new M3CompilerPatternHints(hintsMode, hintFile));
        } catch (IOException failure) {
            session.abort(failure);
            throw new UncheckedIOException(failure);
        } catch (RuntimeException | Error failure) {
            session.abort(failure);
            throw failure;
        }
    }

    private static boolean sameOutput(Path left, Path right) {
        return right != null && left.toAbsolutePath().normalize()
                .equals(right.toAbsolutePath().normalize());
    }

    private static Path factsPath(String encoded) {
        if (encoded.isEmpty() || encoded.length() > 65_536)
            throw new IllegalArgumentException("invalid M3AST facts64 path length");
        byte[] bytes = Base64.getUrlDecoder().decode(encoded);
        if (!Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(encoded))
            throw new IllegalArgumentException("M3AST facts64 requires unpadded canonical base64url");
        try {
            String decoded = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
            Path path = Path.of(decoded).toAbsolutePath().normalize();
            if (decoded.isEmpty() || path.getFileName() == null)
                throw new IllegalArgumentException("M3AST facts64 requires an output file path");
            return path;
        } catch (CharacterCodingException failure) {
            throw new IllegalArgumentException("M3AST facts64 path is not UTF-8", failure);
        }
    }

    //FLLDCIM: MRL - merge-loss leaf 103 (origin 6f151d7ad124, dropped by retain merge 4c9dc30c47e4): scope= plugin option, scoped open, source/declaration admission
    /** Build tools keep their original source selection, task and compiler arguments. */
    private static M3AST.Scope sourceScope(JavacTask task, String selection) {
        Objects.requireNonNull(task, "task");
        if (!(task instanceof BasicJavacTask javac))
            throw new IllegalArgumentException("M3AST requires the active javac task");
        Context context = javac.getContext();
        if (context == null) throw new IllegalStateException("closed javac context");
        Arguments arguments = context.get(Arguments.argsKey);
        if (arguments == null) throw new IllegalStateException("javac arguments not initialized");
        ArrayList<URI> sources = new ArrayList<>();
        for (JavaFileObject source : arguments.getFileObjects()) sources.add(source.toUri());
        if (selection.equals("file")) {
            if (sources.size() != 1)
                throw new IllegalArgumentException("M3AST file scope requires one original source input");
            return M3AST.Scope.file(sources.get(0));
        }
        if (selection.startsWith("package:"))
            return M3AST.Scope.packageSources(selection.substring("package:".length()), sources);
        if (selection.startsWith("module:"))
            return M3AST.Scope.moduleSources(selection.substring("module:".length()), sources);
        if (selection.equals("project")) return M3AST.Scope.projectSources(sources);
        throw new IllegalArgumentException("unknown M3AST source scope: " + selection);
    }

    /**
     * Internal, version-bound bridge for converters using javac internals.
     * Public consumers use Unit.tree()/trees(); this requires an explicit
     * jdk.compiler export and the converter must use the same compiler loader.
     */
    public static Context contextOf(M3AST.Unit unit) {
        if (!(unit instanceof LiveUnit live))
            throw new IllegalArgumentException("foreign M3AST unit implementation");
        live.check();
        return live.session.context;
    }

    /**
     * Public API delegation; one existing event projection owns the detached result.
     *
     * @throws Exception if the projection that computes the facts throws
     */
    public static M3AST.BuildFacts buildFacts(M3AST.Unit unit) throws Exception {
        if (!(unit instanceof LiveUnit live))
            throw new IllegalArgumentException("foreign M3AST unit implementation");
        live.check();
        if (live.phase != M3AST.Phase.ANALYZED)
            throw new IllegalStateException("M3AST build facts require an ANALYZED event");
        return unit.project(BUILD_FACTS);
    }

    private static M3AST.BuildFacts captureBuildFacts(M3AST.Unit unit) throws IOException {
        LiveUnit live = (LiveUnit) unit;
        live.check();
        if (!(live.type instanceof ClassSymbol analyzed)
                || !(live.tree instanceof JCTree.JCCompilationUnit compilation))
            throw new IOException("M3AST build facts require an original analyzed class");
        JCTree.JCClassDecl declaration = analyzedDeclaration(live);
        if (declaration == null)
            throw new IOException("M3AST build facts require an analyzed top-level declaration");
        URI uri = compilation.sourcefile.toUri();
        Seal seal = live.session.seals.get(uri);
        if (seal == null)
            throw new IOException("M3AST parsed-source seal unavailable: " + uri);
        BuildCollector collector = new BuildCollector();
        collector.scan(declaration);
        String[] declared = collector.declared.sorted();
        String[] referenced = collector.referenced.sorted();
        int used = 0;
        for (String name : referenced) {
            if (Arrays.binarySearch(declared, name) < 0) referenced[used++] = name;
        }
        return new M3AST.BuildFacts(uri, seal.length(), seal.digest(), analyzed.flatName().toString(),
                declared, Arrays.copyOf(referenced, used), collector.unresolved);
    }

    private static JCTree.JCClassDecl analyzedDeclaration(LiveUnit live) {
        if (!(live.type instanceof ClassSymbol analyzed)
                || !(live.tree instanceof JCTree.JCCompilationUnit compilation)) return null;
        for (JCTree tree : compilation.defs) {
            if (tree instanceof JCTree.JCClassDecl declaration && declaration.sym == analyzed)
                return declaration;
        }
        return null;
    }

    /**
     * Public API delegation through the existing event-owned projection cache.
     *
     * @throws Exception if the projection that computes the facts throws
     */
    public static M3AST.MethodFacts methodFacts(M3AST.Unit unit) throws Exception {
        if (!(unit instanceof LiveUnit live))
            throw new IllegalArgumentException("foreign M3AST unit implementation");
        live.check();
        if (live.phase != M3AST.Phase.ANALYZED)
            throw new IllegalStateException("M3AST method facts require an ANALYZED event");
        return unit.project(METHOD_FACTS);
    }

    private static M3AST.MethodFacts captureMethodFacts(M3AST.Unit unit) throws IOException {
        LiveUnit live = (LiveUnit) unit;
        live.check();
        JCTree.JCClassDecl declaration = analyzedDeclaration(live);
        if (declaration == null || !(live.tree instanceof JCTree.JCCompilationUnit compilation))
            throw new IOException("M3AST method facts require an analyzed top-level declaration");
        URI uri = compilation.sourcefile.toUri();
        Seal seal = live.session.seals.get(uri);
        if (seal == null) throw new IOException("M3AST parsed-source seal unavailable: " + uri);
        MethodCollector collector = new MethodCollector(compilation, seal.length(),
                Types.instance(live.session.context), Names.instance(live.session.context));
        collector.scan(declaration);
        if (live.session.methodFactsContextId == null)
            live.session.methodFactsContextId = UUID.randomUUID().toString();
        return collector.finish(uri, seal.digest(), live.session.methodFactsContextId,
                declaration.sym.flatName().toString());
    }

    /**
     * Event-local columns and site lanes. Compiler objects stay in this
     * temporary scanner; the detached result contains only identities and
     * primitive lanes. No Trees lookup, parser, or second attribution is used.
     */
    private static final class MethodCollector extends TreeScanner {
        private static final int MAX_METHODS = 65_536;
        private static final int MAX_RELATIONS = 1_048_576;
        private static final int MAX_ID_CHARACTERS = 8_388_608;
        private final JCTree.JCCompilationUnit compilation;
        private final int sourceLength;
        private final Types types;
        private final Names names;
        private final BuildNames dictionary = new BuildNames();
        private int identityCharacters;
        private int rows;
        private long[] flags = new long[16];
        private long[] masks = new long[16];
        private int[][] columns = new int[COLUMN_COUNT - 1][16];
        private String[] methodNames = new String[16];
        private String[] ownerNames = new String[16];
        private final int[] edgeCounts = new int[RELATION_COUNT];
        private final int[][] edgeRows = new int[RELATION_COUNT][16];
        private final String[][] edgeNames = new String[RELATION_COUNT][16];
        private final String[][] edgeOwners = new String[RELATION_COUNT][16];
        private int totalEdges;

        MethodCollector(JCTree.JCCompilationUnit compilation, int sourceLength,
                        Types types, Names names) {
            this.compilation = compilation;
            this.sourceLength = sourceLength;
            this.types = types;
            this.names = names;
        }

        @Override public void visitMethodDef(JCTree.JCMethodDecl tree) {
            long compilerFlags = tree.mods.flags | (tree.sym == null ? 0 : tree.sym.flags_field);
            if (tree.pos >= 0 && (compilerFlags
                    & (Flags.SYNTHETIC | Flags.GENERATEDCONSTR | Flags.GENERATED_MEMBER)) == 0) {
                int row = addRow();
                flags[row] = compilerFlags & (FLAG_PUBLIC | FLAG_PRIVATE | FLAG_PROTECTED
                        | FLAG_STATIC | FLAG_FINAL | FLAG_SYNCHRONIZED | FLAG_NATIVE
                        | FLAG_ABSTRACT | FLAG_STRICTFP);
                if ((compilerFlags & Flags.VARARGS) != 0) flags[row] |= FLAG_VARARGS;
                if ((compilerFlags & Flags.DEFAULT) != 0) flags[row] |= FLAG_DEFAULT;
                masks[row] = 1L << DECLARATION_FLAGS;
                put(row, PARAMETER_COUNT, tree.params.size());
                put(row, DECLARED_THROWS_COUNT, tree.thrown.size());
                put(row, UNRESOLVED, 0);
                position(row, SOURCE_START, TreeInfo.getStartPos(tree));
                position(row, SOURCE_END, end(tree));
                methodNames[row] = methodIdentity(tree.sym);
                ownerNames[row] = ownerIdentity(tree.sym);
                if (methodNames[row] == null || ownerNames[row] == null) unresolved(row);

                // Declaration types and annotations are inspected only for
                // unresolved attribution; they are not body effect sites.
                TreeScanner signature = new TreeScanner() {
                    @Override public void scan(JCTree value) {
                        if (value != null && value.type != null && value.type.isErroneous()) unresolved(row);
                        super.scan(value);
                    }
                };
                signature.scan(tree.mods);
                signature.scan(tree.typarams);
                signature.scan(tree.restype);
                signature.scan(tree.recvparam);
                signature.scan(tree.params);
                signature.scan(tree.thrown);
                signature.scan(tree.defaultValue);
                if (tree.body != null) {
                    position(row, BODY_START, TreeInfo.getStartPos(tree.body));
                    position(row, BODY_END, end(tree.body));
                    if (sourceSite(tree.body)) {
                        for (int column = IF_COUNT; column <= MEMBER_REFERENCE_COUNT; column++) put(row, column, 0);
                        new MethodBody(row).scan(tree.body);
                    }
                }
            }
            // This independent declaration traversal discovers explicit
            // methods in nested classes, including classes inside lambdas.
            super.visitMethodDef(tree);
        }

        private int addRow() {
            if (rows == MAX_METHODS) throw new IllegalStateException("M3AST method fact row budget exceeded");
            if (rows == flags.length) {
                int capacity = Math.min(MAX_METHODS, flags.length << 1);
                flags = Arrays.copyOf(flags, capacity);
                masks = Arrays.copyOf(masks, capacity);
                methodNames = Arrays.copyOf(methodNames, capacity);
                ownerNames = Arrays.copyOf(ownerNames, capacity);
                for (int column = 0; column < columns.length; column++)
                    columns[column] = Arrays.copyOf(columns[column], capacity);
            }
            return rows++;
        }

        private void put(int row, int column, int value) {
            columns[column - 1][row] = value;
            masks[row] |= 1L << column;
        }

        private void increment(int row, int column) {
            columns[column - 1][row] = Math.incrementExact(columns[column - 1][row]);
        }

        private void unresolved(int row) { put(row, UNRESOLVED, 1); }

        private void position(int row, int column, int position) {
            if (position >= 0 && position <= sourceLength) put(row, column, position);
        }

        private int end(JCTree tree) {
            // TreeInfo derives ends for source nodes such as if, compound
            // assignment and prefix increment from their original children.
            return TreeInfo.getEndPos(tree, compilation.endPositions);
        }

        private boolean sourceSite(JCTree tree) {
            int start = TreeInfo.getStartPos(tree), end = end(tree);
            return start >= 0 && end > start && end <= sourceLength;
        }

        private String identity(String name) {
            int count = dictionary.count;
            dictionary.add(name);
            if (dictionary.count != count) {
                if (name.length() > MAX_ID_CHARACTERS - identityCharacters)
                    throw new IllegalStateException("M3AST method fact identity-text budget exceeded");
                identityCharacters += name.length();
            }
            return dictionary.entries[BuildNames.slot(name, dictionary.entries)];
        }

        private String ownerIdentity(Symbol symbol) {
            if (symbol == null || !(symbol.owner instanceof ClassSymbol owner)
                    || !(owner.type instanceof Type.ClassType) || !owner.type.hasTag(TypeTag.CLASS)
                    || owner.owner == null || owner.owner.kind == Kinds.Kind.NIL)
                return null;
            String name = owner.flatName().toString();
            return name.isEmpty() ? null : identity(name);
        }

        private String methodIdentity(Symbol symbol) {
            if (!(symbol instanceof Symbol.MethodSymbol) || symbol.kind != Kinds.Kind.MTH
                    || symbol.type == null || symbol.type.isErroneous()) return null;
            String owner = ownerIdentity(symbol);
            if (owner == null) return null;
            Type erased = types.erasure(symbol.type);
            if (!(erased instanceof Type.MethodType method)) return null;
            StringBuilder value = new StringBuilder(owner).append('#').append(symbol.name).append('(');
            for (Type parameter : method.argtypes) if (!descriptor(parameter, value, false)) return null;
            value.append(')');
            if (!descriptor(method.restype, value, true)) return null;
            return identity(value.toString());
        }

        private String fieldIdentity(Symbol.VarSymbol symbol, String owner) {
            if (symbol.type == null || symbol.type.isErroneous()) return null;
            StringBuilder value = new StringBuilder(owner).append('#').append(symbol.name).append(':');
            return descriptor(types.erasure(symbol.type), value, false) ? identity(value.toString()) : null;
        }

        private boolean descriptor(Type type, StringBuilder value, boolean allowVoid) {
            if (type == null || type.isErroneous()) return false;
            while (type.hasTag(TypeTag.ARRAY)) {
                value.append('[');
                type = ((Type.ArrayType) type).elemtype;
                allowVoid = false;
            }
            switch (type.getTag()) {
                case BYTE -> value.append('B');
                case CHAR -> value.append('C');
                case SHORT -> value.append('S');
                case INT -> value.append('I');
                case LONG -> value.append('J');
                case FLOAT -> value.append('F');
                case DOUBLE -> value.append('D');
                case BOOLEAN -> value.append('Z');
                case VOID -> { if (!allowVoid) return false; value.append('V'); }
                case CLASS -> {
                    if (!(type.tsym instanceof ClassSymbol owner) || owner.flatName().isEmpty()) return false;
                    value.append('L').append(owner.flatName().toString().replace('.', '/')).append(';');
                }
                default -> { return false; }
            }
            return true;
        }

        private void edge(int row, int relation, String target, String owner) {
            if (target == null || owner == null) { unresolved(row); return; }
            if (totalEdges == MAX_RELATIONS)
                throw new IllegalStateException("M3AST method fact relation budget exceeded");
            int used = edgeCounts[relation];
            if (used == edgeRows[relation].length) {
                int capacity = Math.min(MAX_RELATIONS, used << 1);
                edgeRows[relation] = Arrays.copyOf(edgeRows[relation], capacity);
                edgeNames[relation] = Arrays.copyOf(edgeNames[relation], capacity);
                edgeOwners[relation] = Arrays.copyOf(edgeOwners[relation], capacity);
            }
            edgeRows[relation][used] = row;
            edgeNames[relation][used] = target;
            edgeOwners[relation][used] = owner;
            edgeCounts[relation]++;
            totalEdges++;
        }

        private M3AST.MethodFacts finish(URI uri, String digest, String contextId, String analyzed) {
            String[] ids = dictionary.sorted();
            for (int row = 0; row < rows; row++) {
                if (methodNames[row] != null) put(row, METHOD_ID, Arrays.binarySearch(ids, methodNames[row]));
                if (ownerNames[row] != null) put(row, OWNER_ID, Arrays.binarySearch(ids, ownerNames[row]));
            }
            int[][] integers = new int[COLUMN_COUNT - 1][];
            for (int column = 0; column < integers.length; column++)
                integers[column] = Arrays.copyOf(columns[column], rows);
            int[][] offsets = new int[RELATION_COUNT][];
            int[][] targets = new int[RELATION_COUNT][];
            int[][] owners = new int[RELATION_COUNT][];
            for (int relation = 0; relation < RELATION_COUNT; relation++) {
                int count = edgeCounts[relation];
                offsets[relation] = new int[rows + 1];
                targets[relation] = new int[count];
                owners[relation] = new int[count];
                for (int site = 0; site < count; site++) offsets[relation][edgeRows[relation][site] + 1]++;
                for (int row = 0; row < rows; row++) offsets[relation][row + 1] += offsets[relation][row];
                int[] next = offsets[relation].clone();
                for (int site = 0; site < count; site++) {
                    int index = next[edgeRows[relation][site]]++;
                    targets[relation][index] = Arrays.binarySearch(ids, edgeNames[relation][site]);
                    owners[relation][index] = Arrays.binarySearch(ids, edgeOwners[relation][site]);
                }
            }
            return new M3AST.MethodFacts(uri, sourceLength, digest, contextId, analyzed, ids,
                    Arrays.copyOf(flags, rows), integers, Arrays.copyOf(masks, rows), offsets, targets, owners);
        }

        /** One body's source-site scan; nested executable bodies are boundaries. */
        private final class MethodBody extends TreeScanner {
            private static final int READ = 1, WRITE = 2;
            private final int row;
            private int depth;

            MethodBody(int row) { this.row = row; }

            @Override public void scan(JCTree tree) {
                if (tree == null) return;
                if (tree.type != null && tree.type.isErroneous()) unresolved(row);
                super.scan(tree);
            }

            private void count(JCTree tree, int column) {
                if (sourceSite(tree)) increment(row, column);
            }

            private void observed(Symbol symbol) {
                if (symbol == null || symbol.kind == Kinds.Kind.ERR
                        || (symbol.type != null && symbol.type.isErroneous())) unresolved(row);
            }

            private void field(JCTree site, Symbol symbol, int mode) {
                observed(symbol);
                if (!sourceSite(site) || !(symbol instanceof Symbol.VarSymbol variable)
                        || symbol.name == names._this || symbol.name == names._super
                        || symbol.name == names._class) return;
                String owner = ownerIdentity(symbol);
                // Local variables and javac's array-length pseudo-field have
                // no binary declaring class and are not source field sites.
                if (owner == null) return;
                String target = fieldIdentity(variable, owner);
                if (target == null) { unresolved(row); return; }
                if ((mode & READ) != 0) { increment(row, FIELD_READ_COUNT); edge(row, FIELD_READ, target, owner); }
                if ((mode & WRITE) != 0) { increment(row, FIELD_WRITE_COUNT); edge(row, FIELD_WRITE, target, owner); }
            }

            private void target(JCTree tree, int mode) {
                if (tree instanceof JCTree.JCParens parens) target(parens.expr, mode);
                else if (tree instanceof JCTree.JCIdent ident) field(ident, ident.sym, mode);
                else if (tree instanceof JCTree.JCFieldAccess select) {
                    field(select, select.sym, mode);
                    scan(select.selected);
                } else {
                    // For array-element stores the array expression and its
                    // index are evaluated reads, not a write to an array field.
                    scan(tree);
                }
            }

            @Override public void visitClassDef(JCTree.JCClassDecl tree) { }
            @Override public void visitMethodDef(JCTree.JCMethodDecl tree) { }
            @Override public void visitAnnotation(JCTree.JCAnnotation tree) { }
            @Override public void visitVarDef(JCTree.JCVariableDecl tree) { scan(tree.init); }
            @Override public void visitLambda(JCTree.JCLambda tree) { count(tree, LAMBDA_COUNT); }

            @Override public void visitBlock(JCTree.JCBlock tree) {
                boolean source = sourceSite(tree);
                if (source) {
                    depth++;
                    columns[MAX_BLOCK_DEPTH - 1][row] = Math.max(columns[MAX_BLOCK_DEPTH - 1][row], depth);
                }
                try { super.visitBlock(tree); }
                finally { if (source) depth--; }
            }

            @Override public void visitIf(JCTree.JCIf tree) { count(tree, IF_COUNT); super.visitIf(tree); }
            @Override public void visitConditional(JCTree.JCConditional tree) {
                count(tree, CONDITIONAL_COUNT); super.visitConditional(tree);
            }
            @Override public void visitSwitch(JCTree.JCSwitch tree) { count(tree, SWITCH_COUNT); super.visitSwitch(tree); }
            @Override public void visitSwitchExpression(JCTree.JCSwitchExpression tree) {
                count(tree, SWITCH_COUNT); super.visitSwitchExpression(tree);
            }
            @Override public void visitForLoop(JCTree.JCForLoop tree) { count(tree, LOOP_COUNT); super.visitForLoop(tree); }
            @Override public void visitForeachLoop(JCTree.JCEnhancedForLoop tree) {
                count(tree, LOOP_COUNT); super.visitForeachLoop(tree);
            }
            @Override public void visitWhileLoop(JCTree.JCWhileLoop tree) { count(tree, LOOP_COUNT); super.visitWhileLoop(tree); }
            @Override public void visitDoLoop(JCTree.JCDoWhileLoop tree) { count(tree, LOOP_COUNT); super.visitDoLoop(tree); }
            @Override public void visitThrow(JCTree.JCThrow tree) { count(tree, THROW_COUNT); super.visitThrow(tree); }
            @Override public void visitSynchronized(JCTree.JCSynchronized tree) {
                count(tree, SYNCHRONIZED_COUNT); super.visitSynchronized(tree);
            }

            @Override public void visitApply(JCTree.JCMethodInvocation tree) {
                // In particular, javac's inserted implicit super() has no
                // parser end position and must not become a source call.
                if (!sourceSite(tree)) return;
                increment(row, INVOCATION_COUNT);
                Symbol symbol = TreeInfo.symbol(tree.meth);
                edge(row, CALL, methodIdentity(symbol), ownerIdentity(symbol));
                super.visitApply(tree);
            }

            @Override public void visitNewClass(JCTree.JCNewClass tree) {
                if (sourceSite(tree)) {
                    increment(row, NEW_CLASS_COUNT);
                    edge(row, CALL, methodIdentity(tree.constructor), ownerIdentity(tree.constructor));
                }
                scan(tree.encl);
                scan(tree.typeargs);
                scan(tree.clazz);
                scan(tree.args);
                // tree.def belongs to an anonymous class, not this body.
            }

            @Override public void visitNewArray(JCTree.JCNewArray tree) {
                count(tree, NEW_ARRAY_COUNT);
                scan(tree.dims);
                scan(tree.elems);
            }

            @Override public void visitReference(JCTree.JCMemberReference tree) {
                if (sourceSite(tree)) {
                    increment(row, MEMBER_REFERENCE_COUNT);
                    edge(row, MEMBER_REFERENCE, methodIdentity(tree.sym), ownerIdentity(tree.sym));
                }
                scan(tree.expr);
            }

            @Override public void visitIdent(JCTree.JCIdent tree) { field(tree, tree.sym, READ); }
            @Override public void visitSelect(JCTree.JCFieldAccess tree) {
                field(tree, tree.sym, READ);
                scan(tree.selected);
            }
            @Override public void visitAssign(JCTree.JCAssign tree) { target(tree.lhs, WRITE); scan(tree.rhs); }
            @Override public void visitAssignop(JCTree.JCAssignOp tree) { target(tree.lhs, READ | WRITE); scan(tree.rhs); }
            @Override public void visitUnary(JCTree.JCUnary tree) {
                switch (tree.getTag()) {
                    case PREINC, PREDEC, POSTINC, POSTDEC -> target(tree.arg, READ | WRITE);
                    default -> super.visitUnary(tree);
                }
            }
            @Override public void visitErroneous(JCTree.JCErroneous tree) { unresolved(row); }
        }
    }

    /**
     * Shared positive relationship projection from the original attributed tree.
     *
     * @throws Exception if the projection that computes the facts throws
     */
    public static M3AST.RelationshipFacts relationshipFacts(M3AST.Unit unit) throws Exception {
        if (!(unit instanceof LiveUnit live))
            throw new IllegalArgumentException("foreign M3AST unit implementation");
        live.check();
        if (live.phase != M3AST.Phase.ANALYZED)
            throw new IllegalStateException("M3AST relationships require an ANALYZED event");
        return unit.project(RELATIONSHIP_FACTS);
    }

    private static M3AST.RelationshipFacts captureRelationshipFacts(M3AST.Unit unit) throws IOException {
        LiveUnit live = (LiveUnit) unit;
        live.check();
        JCTree.JCClassDecl declaration = analyzedDeclaration(live);
        if (declaration == null || !(live.tree instanceof JCTree.JCCompilationUnit compilation))
            throw new IOException("M3AST relationships require an analyzed top-level declaration");
        URI uri = compilation.sourcefile.toUri();
        Seal seal = live.session.seals.get(uri);
        if (seal == null) throw new IOException("M3AST parsed-source seal unavailable: " + uri);
        RelationshipCollector collector = new RelationshipCollector(compilation, seal.length(),
                Types.instance(live.session.context), Names.instance(live.session.context));
        collector.scan(declaration);
        return collector.finish(uri, seal.digest(), declaration.sym.flatName().toString());
    }

    /**
     * Temporary, bounded observations over already-attributed javac symbols.
     * Identity spelling reuses the existing method-fact owner's descriptor code.
     * Only detached strings and source ranges survive this event.
     */
    private static final class RelationshipCollector extends TreeScanner {
        private final JCTree.JCCompilationUnit compilation;
        private final int sourceLength;
        private final Types types;
        private final MethodCollector identities;
        private final TreeMap<String, M3AST.RelationshipSymbol> symbols = new TreeMap<>();
        private final TreeSet<M3AST.Relationship> relations = new TreeSet<>(Comparator
                .comparing(M3AST.Relationship::relation).thenComparing(M3AST.Relationship::from)
                .thenComparing(M3AST.Relationship::to).thenComparingInt(M3AST.Relationship::start)
                .thenComparingInt(M3AST.Relationship::end));
        private final TreeSet<String> residue = new TreeSet<>();
        private String currentMethod;
        private int overrideVisits;

        RelationshipCollector(JCTree.JCCompilationUnit compilation, int sourceLength,
                              Types types, Names names) {
            this.compilation = compilation;
            this.sourceLength = sourceLength;
            this.types = types;
            identities = new MethodCollector(compilation, sourceLength, types, names);
        }

        @Override public void scan(JCTree tree) {
            if (tree != null && tree.type != null && tree.type.isErroneous())
                residue.add("UNRESOLVED_SYMBOL");
            super.scan(tree);
        }

        private boolean sourceSite(JCTree tree) {
            int start = TreeInfo.getStartPos(tree);
            int end = TreeInfo.getEndPos(tree, compilation.endPositions);
            return start >= 0 && end > start && end <= sourceLength;
        }

        private void relation(String relation, String from, String to, JCTree witness) {
            if (from == null || to == null) { residue.add("UNRESOLVED_SYMBOL"); return; }
            if (!sourceSite(witness)) { residue.add("UNAVAILABLE_SOURCE_RANGE"); return; }
            M3AST.Relationship fact = new M3AST.Relationship(relation, from, to,
                    TreeInfo.getStartPos(witness), TreeInfo.getEndPos(witness, compilation.endPositions));
            if (relations.add(fact) && relations.size() > 1_048_576)
                throw new IllegalStateException("M3AST relationship budget exceeded");
        }

        private void symbol(String kind, String identity, String owner) {
            M3AST.RelationshipSymbol value = new M3AST.RelationshipSymbol(kind, identity, owner);
            M3AST.RelationshipSymbol previous = symbols.putIfAbsent(identity, value);
            if (previous != null && !previous.equals(value))
                throw new IllegalStateException("conflicting M3AST relationship symbol");
            if (symbols.size() > 131_072)
                throw new IllegalStateException("M3AST relationship symbol budget exceeded");
        }

        private String type(ClassSymbol value, JCTree witness) {
            if (value == null || !(value.type instanceof Type.ClassType)
                    || !value.type.hasTag(TypeTag.CLASS) || value.owner == null
                    || value.owner.kind == Kinds.Kind.NIL || value.flatName().isEmpty()) {
                residue.add("UNRESOLVED_SYMBOL");
                return null;
            }
            String identity = identities.identity(value.flatName().toString());
            symbol("TYPE", identity, identity);
            if ((value.flags_field & (Flags.INTERFACE | Flags.ABSTRACT)) != 0)
                relation("ABSTRACT_ROLE", identity, identity, witness);
            return identity;
        }

        private String referenceType(Type value, JCTree witness) {
            if (value == null || value.isErroneous()) {
                residue.add("UNRESOLVED_SYMBOL");
                return null;
            }
            Type erased = types.erasure(value);
            // An array of roles does not assert a direct role reference.
            return erased.hasTag(TypeTag.CLASS) && erased.tsym instanceof ClassSymbol owner
                    ? type(owner, witness) : null;
        }

        private String method(Symbol value, JCTree witness) {
            String identity = identities.methodIdentity(value);
            if (identity == null || !(value.owner instanceof ClassSymbol owner)) {
                residue.add("UNRESOLVED_SYMBOL");
                return null;
            }
            String declaring = type(owner, witness);
            if (declaring == null) return null;
            symbol("METHOD", identity, declaring);
            relation("DECLARES_METHOD", declaring, identity, witness);
            if ((value.flags_field & Flags.ABSTRACT) != 0)
                relation("ABSTRACT_METHOD", identity, identity, witness);
            return identity;
        }

        @Override public void visitClassDef(JCTree.JCClassDecl tree) {
            String previous = currentMethod;
            currentMethod = null;
            try {
                String identity = type(tree.sym, tree);
                if (tree.extending != null)
                    relation("EXTENDS", identity, referenceType(tree.extending.type, tree.extending), tree.extending);
                for (JCTree.JCExpression implemented : tree.implementing)
                    relation(tree.sym != null && (tree.sym.flags_field & Flags.INTERFACE) != 0
                                    ? "EXTENDS" : "IMPLEMENTS",
                            identity, referenceType(implemented.type, implemented), implemented);
                super.visitClassDef(tree);
            } finally { currentMethod = previous; }
        }

        @Override public void visitVarDef(JCTree.JCVariableDecl tree) {
            if (tree.sym != null && tree.sym.owner instanceof ClassSymbol owner
                    && tree.pos >= 0 && (tree.sym.flags_field & (Flags.SYNTHETIC | Flags.GENERATED_MEMBER)) == 0) {
                String declaring = type(owner, tree);
                String identity = declaring == null ? null : identities.fieldIdentity(tree.sym, declaring);
                if (identity == null) residue.add("UNRESOLVED_SYMBOL");
                else {
                    symbol("FIELD", identity, declaring);
                    relation("DECLARES_FIELD", declaring, identity, tree);
                    String target = referenceType(tree.sym.type, tree);
                    if (target != null) relation("FIELD_TYPE", identity, target, tree);
                }
            }
            super.visitVarDef(tree);
        }

        @Override public void visitMethodDef(JCTree.JCMethodDecl tree) {
            String previous = currentMethod;
            currentMethod = null;
            try {
                long flags = tree.mods.flags | (tree.sym == null ? 0 : tree.sym.flags_field);
                if (tree.pos >= 0 && (flags
                        & (Flags.SYNTHETIC | Flags.GENERATEDCONSTR | Flags.GENERATED_MEMBER)) == 0) {
                    currentMethod = method(tree.sym, tree);
                    if (currentMethod != null && tree.sym.owner instanceof ClassSymbol owner
                            && !tree.sym.isConstructor() && (flags & (Flags.STATIC | Flags.PRIVATE)) == 0) {
                        for (Type parent : types.closure(owner.type)) {
                            if (parent.tsym == owner || !(parent.tsym instanceof ClassSymbol inherited)) continue;
                            for (Symbol candidate : inherited.members().getSymbolsByName(tree.sym.name)) {
                                if (++overrideVisits > 1_048_576)
                                    throw new IllegalStateException("M3AST override observation budget exceeded");
                                if (candidate instanceof Symbol.MethodSymbol overridden
                                        && tree.sym.overrides(overridden, owner, types, true))
                                    relation("OVERRIDES", currentMethod, method(overridden, tree), tree);
                            }
                        }
                    }
                }
                super.visitMethodDef(tree);
            } finally { currentMethod = previous; }
        }

        @Override public void visitApply(JCTree.JCMethodInvocation tree) {
            // Generated implicit super() does not have a parser source range.
            if (currentMethod != null && sourceSite(tree))
                relation("INVOKES", currentMethod, method(TreeInfo.symbol(tree.meth), tree), tree);
            super.visitApply(tree);
        }

        @Override public void visitNewClass(JCTree.JCNewClass tree) {
            if (currentMethod != null && sourceSite(tree))
                relation("INVOKES", currentMethod, method(tree.constructor, tree), tree);
            super.visitNewClass(tree);
        }

        @Override public void visitLambda(JCTree.JCLambda tree) {
            String previous = currentMethod;
            currentMethod = null;
            try { super.visitLambda(tree); }
            finally { currentMethod = previous; }
        }

        private M3AST.RelationshipFacts finish(URI uri, String digest, String analyzed) {
            return new M3AST.RelationshipFacts(uri, sourceLength, digest, analyzed,
                    symbols.values().toArray(M3AST.RelationshipSymbol[]::new),
                    relations.toArray(M3AST.Relationship[]::new), residue.toArray(String[]::new));
        }
    }

    /** Read already-attributed symbols directly: no lazy Trees attribution or second frontend. */
    private static final class BuildCollector extends TreeScanner {
        private final BuildNames declared = new BuildNames();
        private final BuildNames referenced = new BuildNames();
        private boolean unresolved;

        @Override public void scan(JCTree tree) {
            if (tree == null) return;
            Type type = tree.type;
            while (type != null && type.hasTag(TypeTag.ARRAY)) type = ((Type.ArrayType) type).elemtype;
            if (type != null) {
                if (type.hasTag(TypeTag.ERROR)) unresolved = true;
                else if (type.hasTag(TypeTag.CLASS) && type.tsym instanceof ClassSymbol owner)
                    referenceClass(owner);
            }
            super.scan(tree);
        }

        private void reference(Symbol symbol) {
            if (symbol == null) { unresolved = true; return; }
            for (Symbol owner = symbol; owner != null; owner = owner.owner) {
                if (owner instanceof ClassSymbol type) {
                    referenceClass(type);
                    return;
                }
            }
        }

        private void referenceClass(ClassSymbol type) {
            // Primitive types also have ClassSymbols; Array/Method/Bound are
            // javac-only classes owned by noSymbol, not binary class identities.
            if (type.type instanceof Type.ClassType && type.type.hasTag(TypeTag.CLASS)
                    && type.owner != null && type.owner.kind != Kinds.Kind.NIL)
                referenced.add(type.flatName().toString());
        }

        @Override public void visitClassDef(JCTree.JCClassDecl tree) {
            if (tree.sym == null) unresolved = true;
            else declared.add(tree.sym.flatName().toString());
            super.visitClassDef(tree);
        }

        @Override public void visitIdent(JCTree.JCIdent tree) {
            reference(tree.sym);
            super.visitIdent(tree);
        }

        @Override public void visitSelect(JCTree.JCFieldAccess tree) {
            reference(tree.sym);
            super.visitSelect(tree);
        }

        @Override public void visitReference(JCTree.JCMemberReference tree) {
            reference(tree.sym);
            super.visitReference(tree);
        }

        @Override public void visitNewClass(JCTree.JCNewClass tree) {
            reference(tree.constructor);
            super.visitNewClass(tree);
        }
    }

    /** Event-local string lanes; no retained per-reference graph or compiler objects. */
    private static final class BuildNames {
        private static final int MAX_NAMES = 131_072;
        private String[] entries = new String[16];
        private int count;

        void add(String name) {
            if (name.isEmpty()) return;
            int slot = slot(name, entries);
            if (entries[slot] != null) return;
            if (count == MAX_NAMES)
                throw new IllegalStateException("M3AST build fact name budget exceeded");
            if ((count + 1) * 2 >= entries.length) {
                String[] enlarged = new String[entries.length << 1];
                for (String value : entries) {
                    if (value != null) enlarged[slot(value, enlarged)] = value;
                }
                entries = enlarged;
                slot = slot(name, entries);
            }
            entries[slot] = name;
            count++;
        }

        private static int slot(String name, String[] entries) {
            int hash = name.hashCode();
            int mask = entries.length - 1;
            int slot = (hash ^ (hash >>> 16)) & mask;
            while (entries[slot] != null && !name.equals(entries[slot])) slot = (slot + 1) & mask;
            return slot;
        }

        String[] sorted() {
            String[] names = new String[count];
            int index = 0;
            for (String value : entries) if (value != null) names[index++] = value;
            Arrays.sort(names);
            return names;
        }
    }

    /** Whether syntax retention was enabled before this task started. */
    public static boolean retainsSyntax(M3AST.Unit unit) {
        if (!(unit instanceof LiveUnit live))
            throw new IllegalArgumentException("foreign M3AST unit implementation");
        live.check();
        return live.session.syntaxRetained;
    }

    /** Refuse unselected source before javac reads characters, even for silent probes. */
    public static void beforeSourceRead(Context context, JavaFileObject file) {
        Session session = context.get(KEY);
        if (session == null || session.closed || session.scope == null) return;
        session.requireSource(file);
    }

    /** Bind M3 source identity to the exact characters handed to javac's parser. */
    public static CharSequence retainSource(Context context, JavaFileObject file, CharSequence text) {
        Session session = context.get(KEY);
        if (session == null || session.closed || text == null) return text;
        try {
            M3AST.Source source = retained(file.toUri(), text.toString());
            Seal seal = new Seal(source);
            Seal previous = session.seals.putIfAbsent(source.uri(), seal);
            if (previous != null && !previous.sameSeal(seal))
                throw new IllegalStateException("M3AST source changed within compilation: " + source.uri());
            session.activeSource = source;
            session.captures++;
            return source.text();
        } catch (RuntimeException | Error failure) {
            // A COMPILATION event can follow this failure from javac's finally block.
            // Close before that event can authorize a consumer's output publication.
            session.abort(failure);
            throw failure;
        }
    }

    /** Verified immutable source may be reused without retaining its payload strongly. */
    private static final class Seal extends WeakReference<String> {
        private final int length;
        private final String digest;

        Seal(M3AST.Source source) {
            super(source.text());
            length = source.text().length();
            digest = source.utf16Sha256();
        }

        int length() { return length; }
        String digest() { return digest; }
        boolean sameSeal(Seal other) {
            return length == other.length && digest.equals(other.digest);
        }
    }

    private static M3AST.Source retained(URI uri, String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            // Encode exact code units, including lone surrogates, in a bounded buffer.
            byte[] block = new byte[Math.min(text.length(), 4096) * 2];
            for (int offset = 0; offset < text.length();) {
                int count = Math.min(text.length() - offset, block.length / 2);
                for (int index = 0; index < count; index++) {
                    char value = text.charAt(offset + index);
                    block[index * 2] = (byte) (value >>> 8);
                    block[index * 2 + 1] = (byte) value;
                }
                digest.update(block, 0, count * 2);
                offset += count;
            }
            return new M3AST.Source(uri, text, HexFormat.of().formatHex(digest.digest()));
        } catch (NoSuchAlgorithmException impossible) {
            throw new InternalError(impossible);
        }
    }

    /** Read plugin selection from the original task without creating compiler owners. */
    public static boolean isPluginSelected(JavacTask task) {
        Objects.requireNonNull(task, "task");
        if (!(task instanceof BasicJavacTask javac))
            throw new IllegalArgumentException("M3AST requires the active javac task");
        Context context = javac.getContext();
        if (context == null) throw new IllegalStateException("closed javac context");
        Arguments arguments = context.get(Arguments.argsKey);
        if (arguments == null) throw new IllegalStateException("javac arguments not initialized");
        for (var plugin : arguments.getPluginOpts()) {
            if ("M3AST".equals(plugin.head)) return true;
        }
        return false;
    }

    public static M3AST open(JavacTask task, boolean retainSyntax) {
        Objects.requireNonNull(task, "task");
        if (!(task instanceof BasicJavacTask javac))
            throw new IllegalArgumentException("M3AST requires the active javac task");
        Context context = javac.getContext();
        if (context == null) throw new IllegalStateException("closed javac context");
        Session session = context.get(KEY);
        if (session == null) {
            session = new Session(task, context);
            context.put(KEY, session);
        }
        if (session.closed) throw new IllegalStateException("M3AST session closed");
        if (retainSyntax) session.retainSyntax();
        return session;
    }

    public static M3AST open(JavacTask task, boolean retainSyntax, M3AST.Scope scope) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(task, "task");
        if (!(task instanceof BasicJavacTask javac))
            throw new IllegalArgumentException("M3AST requires the active javac task");
        Context context = javac.getContext();
        if (context == null) throw new IllegalStateException("closed javac context");
        JavaCompiler compiler = context.get(JavaCompiler.compilerKey);
        if (compiler != null && compiler.hasStartedSourceProcessing())
            throw new IllegalStateException("scope requires an unstarted task");
        Session session = (Session) open(task, false);
        if (session.started) throw new IllegalStateException("scope requires an unstarted task");
        if (session.scope != null && !session.scope.equals(scope)) {
            throw new IllegalArgumentException("M3AST scope is already bound to this task");
        }
        if (retainSyntax) session.retainSyntax();
        session.scope = scope;
        return session;
    }

    private static final class Session implements M3AST, TaskListener {
        private JavacTask task;
        private Context context;
        private Trees trees;
        private final Object identity = new Object();
        private final ArrayList<M3AST.Consumer> consumers = new ArrayList<>();
        private M3AST.Consumer interpretPreview;
        private long parsed, analyzed, captures, reads, computations, hits;
        private final HashMap<URI, Seal> seals = new HashMap<>();
        private M3AST.Source activeSource;
        private String methodFactsContextId;
        private FactsReceipt factsReceipt;
        private RelationshipReceipt relationshipReceipt;
        private M3AST.Scope scope;
        private int errors;
        private boolean started, completed, closed, failed, syntaxRetained;

        Session(JavacTask task, Context context) {
            this.task = task;
            this.context = context;
            task.addTaskListener(this);
        }

        void requireSource(JavaFileObject file) {
            try {
                if (!scope.contains(file.toUri())) {
                    throw new IllegalArgumentException("M3AST source outside " + scope.kind()
                            + " scope: " + file.toUri()
                            + "; supply the unchanged dependency as a binary or entered symbol");
                }
            } catch (RuntimeException | Error failure) {
                abort(failure);
                throw new ClientCodeException(failure);
            }
        }

        private void requireDeclaration(TaskEvent event) {
            if (scope == null || event.getCompilationUnit() == null) return;
            CompilationUnitTree tree = event.getCompilationUnit();
            String actual;
            if (scope.kind() == M3AST.ScopeKind.PACKAGE) {
                actual = tree.getPackageName() == null ? "" : tree.getPackageName().toString();
            } else if (scope.kind() == M3AST.ScopeKind.MODULE) {
                if (tree.getModule() != null) {
                    actual = tree.getModule().getName().toString();
                } else if (event.getKind() == TaskEvent.Kind.ENTER
                        && tree instanceof com.sun.tools.javac.tree.JCTree.JCCompilationUnit unit
                        && unit.modle != null) {
                    actual = unit.modle.name.toString();
                } else {
                    return; // module membership is assigned by the original enter phase
                }
            } else {
                return;
            }
            if (!scope.name().equals(actual)) {
                IllegalArgumentException failure = new IllegalArgumentException(
                        "M3AST declaration outside " + scope.kind() + " scope: " + actual);
                abort(failure);
                throw new ClientCodeException(failure);
            }
        }

        void retainSyntax() {
            if (started) throw new IllegalStateException("syntax policy requires an unstarted task");
            Options.instance(context).put("allowStringFolding", "false");
            var compiler = com.sun.tools.javac.main.JavaCompiler.instance(context);
            compiler.keepComments = true;
            compiler.genEndPos = true;
            syntaxRetained = true;
        }

        @Override public void addConsumer(M3AST.Consumer consumer) {
            Objects.requireNonNull(consumer, "consumer");
            if (closed || started) throw new IllegalStateException("register before compilation");
            for (M3AST.Consumer existing : consumers)
                if (existing == consumer) throw new IllegalArgumentException("duplicate consumer");
            consumers.add(consumer);
        }

        @Override public void started(TaskEvent event) { started = true; }

        @Override public void finished(TaskEvent event) {
            if (closed) return;
            switch (event.getKind()) {
                case PARSE -> {
                    parsed++;
                    try {
                        requireDeclaration(event);
                        dispatch(event, M3AST.Phase.PARSED);
                    }
                    finally { activeSource = null; }
                }
                case ENTER -> requireDeclaration(event);
                case ANALYZE -> { analyzed++; dispatch(event, M3AST.Phase.ANALYZED); }
                case COMPILATION -> {
                    completed = true;
                    try { close(); }
                    catch (Throwable failure) { throw new ClientCodeException(failure); }
                }
                default -> { }
            }
        }

        private void dispatch(TaskEvent event, M3AST.Phase phase) {
            if (consumers.isEmpty()) return;
            if (trees == null) trees = Trees.instance(task);
            LiveUnit unit = new LiveUnit(this, event.getCompilationUnit(),
                    event.getTypeElement(), phase);
            try {
                for (int index = 0; index < consumers.size() && !closed; index++) {
                    M3AST.Consumer consumer = consumers.get(index);
                    if (phase == M3AST.Phase.PARSED) consumer.parsed(unit);
                    else consumer.analyzed(unit);
                }
            } catch (Throwable failure) {
                abort(failure);
                // Preserve javac's normal user TaskListener exception path.
                // This owner lives in a trusted compiler package, so its own
                // callback is not wrapped by ClientCodeWrapper automatically.
                throw new ClientCodeException(failure);
            } finally {
                unit.release();
            }
        }

        @Override public M3AST.Summary summary() {
            int currentErrors = context == null ? errors : Log.instance(context).nerrors;
            return new M3AST.Summary(parsed, analyzed, captures, reads, computations, hits,
                    currentErrors, completed, closed, failed);
        }

        void abort(Throwable original) {
            failed = true;
            try { close(); }
            catch (Throwable cleanup) { if (cleanup != original) original.addSuppressed(cleanup); }
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            errors = Log.instance(context).nerrors;
            // JavacTaskImpl.generate() can release its context before an
            // explicit client close. The retained owner is still valid here.
            MultiTaskListener.instance(context).remove(this);
            // The context may outlive this handle; the handle must not retain it.
            task = null;
            trees = null;
            context = null;
            seals.clear();
            activeSource = null;
            methodFactsContextId = null;
            scope = null;
            Throwable first = null;
            try {
                for (M3AST.Consumer consumer : consumers) {
                    if (consumer instanceof M3PrimitiveImageCompiler.ImageConsumer
                            || consumer == interpretPreview) continue;
                    try { consumer.finished(summary()); }
                    catch (Throwable failure) {
                        failed = true;
                        if (first == null) first = failure;
                        else if (failure != first) first.addSuppressed(failure);
                    }
                }
                // Image publication, like facts, must observe every ordinary
                // consumer's completion result. Failed completion still clears
                // each image consumer's detached values exactly once.
                for (M3AST.Consumer consumer : consumers) {
                    if (!(consumer instanceof M3PrimitiveImageCompiler.ImageConsumer)) continue;
                    try { consumer.finished(summary()); }
                    catch (Throwable failure) {
                        failed = true;
                        if (first == null) first = failure;
                        else if (failure != first) first.addSuppressed(failure);
                    }
                }
                // All M3 consumers must finish before a current invocation can publish facts.
                if (relationshipReceipt != null) {
                    try { relationshipReceipt.publish(summary()); }
                    catch (Throwable failure) {
                        failed = true;
                        if (first == null) first = failure;
                        else if (failure != first) first.addSuppressed(failure);
                    }
                }
                if (factsReceipt != null) {
                    try { factsReceipt.publish(summary()); }
                    catch (Throwable failure) {
                        failed = true;
                        if (first == null) first = failure;
                        else if (failure != first) first.addSuppressed(failure);
                    }
                }
                // Advisory preview emits only after all existing owners complete.
                if (interpretPreview != null) {
                    try { interpretPreview.finished(summary()); }
                    catch (Throwable failure) {
                        failed = true;
                        if (first == null) first = failure;
                        else if (failure != first) first.addSuppressed(failure);
                    }
                }
                // Keep legacy facts last, and roll back only this invocation's
                // new relationship export if a later owned publisher failed.
                if (failed && relationshipReceipt != null) {
                    try { relationshipReceipt.discardPublished(); }
                    catch (Throwable failure) {
                        if (first == null) first = failure;
                        else if (failure != first) first.addSuppressed(failure);
                    }
                }
            } finally {
                if (relationshipReceipt != null) relationshipReceipt.clear();
                relationshipReceipt = null;
                if (factsReceipt != null) factsReceipt.clear();
                factsReceipt = null;
                consumers.clear();
                interpretPreview = null;
            }
            if (first != null) throw propagate(first);
        }
    }

    private static RuntimeException propagate(Throwable failure) {
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException runtime) return runtime;
        if (failure instanceof IOException io) return new UncheckedIOException(io);
        return new IllegalStateException("M3AST consumer failed", failure);
    }

    private static final class LiveUnit implements M3AST.Unit {
        private static final byte COMPUTING = 1;
        private static final byte COMPLETED = 2;
        private static final byte FAILED = 4;
        private Session session;
        private CompilationUnitTree tree;
        private TypeElement type;
        private final M3AST.Phase phase;
        private final Thread thread = Thread.currentThread();
        // IdentityHashMap's paired-slot probing, specialized to this event's state.
        // No null key, removal, entry object, failure wrapper, or global owner.
        private Object[] projections;
        private byte[] projectionStates;
        private int projectionCount;
        private M3AST.Source source;
        private IOException sourceFailure;

        LiveUnit(Session session, CompilationUnitTree tree, TypeElement type, M3AST.Phase phase) {
            this.session = session;
            this.tree = Objects.requireNonNull(tree, "event compilation unit");
            this.type = type;
            this.phase = phase;
        }

        private void check() {
            if (session == null || session.closed || Thread.currentThread() != thread)
                throw new IllegalStateException("M3AST view is valid only during its callback");
        }

        @Override public M3AST.Phase phase() { check(); return phase; }
        @Override public CompilationUnitTree tree() { check(); return tree; }
        @Override public Trees trees() { check(); return session.trees; }
        @Override public TypeElement analyzedType() { check(); return type; }
        @Override public Object contextIdentity() { check(); return session.identity; }

        @Override public M3AST.Source source() throws IOException {
            check();
            if (sourceFailure != null) throw sourceFailure;
            if (source == null) {
                URI uri = tree.getSourceFile().toUri();
                try {
                    if (phase == M3AST.Phase.PARSED && session.activeSource != null
                            && uri.equals(session.activeSource.uri())) {
                        source = session.activeSource;
                    } else {
                        Seal seal = session.seals.get(uri);
                        if (seal == null) throw new IOException("M3AST parsed-source seal unavailable: " + uri);
                        session.reads++;
                        String text = tree.getSourceFile().getCharContent(false).toString();
                        if (text.length() != seal.length())
                            throw new IOException("M3AST source changed since parsing: " + uri);
                        String verified = seal.get();
                        if (text.equals(verified)) {
                            source = new M3AST.Source(uri, text, seal.digest());
                        } else {
                            M3AST.Source candidate = retained(uri, text);
                            if (!candidate.utf16Sha256().equals(seal.digest()))
                                throw new IOException("M3AST source changed since parsing: " + uri);
                            session.seals.put(uri, new Seal(candidate));
                            source = candidate;
                        }
                    }
                } catch (IOException failure) {
                    sourceFailure = failure;
                    throw failure;
                }
            }
            return source;
        }

        @Override @SuppressWarnings("unchecked")
        public <T> T project(M3AST.Projection<T> projection) throws Exception {
            check();
            Objects.requireNonNull(projection, "projection");
            if (projections == null) {
                Object[] entries = new Object[16];
                byte[] states = new byte[8];
                projections = entries;
                projectionStates = states;
            }
            int slot = projectionSlot(projection, projections);
            if ((projectionStates[slot >>> 1] & COMPUTING) != 0)
                throw new IllegalStateException("recursive M3AST projection: " + projection.name());
            if (projections[slot] == null) {
                if (3L * (projectionCount + 1) > projections.length) {
                    growProjections();
                    slot = projectionSlot(projection, projections);
                }
                projections[slot] = projection;
                projectionStates[slot >>> 1] = COMPUTING;
                projectionCount++;
                session.computations++;
                Object result;
                byte state = COMPLETED;
                try {
                    result = projection.create(this);
                } catch (Throwable failure) {
                    result = failure;
                    state |= FAILED;
                }
                // Nested factories can grow and rehash this same event's arrays.
                slot = projectionSlot(projection, projections);
                projections[slot + 1] = result;
                projectionStates[slot >>> 1] = state;
            } else session.hits++;
            Object result = projections[slot + 1];
            if ((projectionStates[slot >>> 1] & FAILED) != 0) {
                if (result instanceof Error error) throw error;
                throw (Exception) result;
            }
            return (T) result;
        }

        /** Adapted from java.util.IdentityHashMap's identity hash and paired-slot probe. */
        private static int projectionSlot(Object key, Object[] entries) {
            int hash = System.identityHashCode(key);
            int mask = entries.length - 1;
            int slot = ((hash << 1) - (hash << 8)) & mask;
            while (entries[slot] != null && entries[slot] != key) slot = (slot + 2) & mask;
            return slot;
        }

        private void growProjections() {
            int length = projections.length;
            // As in IdentityHashMap, retain a vacant key slot at maximum capacity.
            if (length == 1 << 30) {
                if (projectionCount == (length >>> 1) - 1)
                    throw new IllegalStateException("Capacity exhausted.");
                return;
            }
            Object[] entries = new Object[length << 1];
            byte[] states = new byte[length];
            for (int old = 0; old < length; old += 2) {
                Object key = projections[old];
                if (key != null) {
                    int slot = projectionSlot(key, entries);
                    entries[slot] = key;
                    entries[slot + 1] = projections[old + 1];
                    states[slot >>> 1] = projectionStates[old >>> 1];
                }
            }
            projections = entries;
            projectionStates = states;
        }

        void release() {
            session = null;
            tree = null;
            type = null;
            source = null;
            sourceFailure = null;
            projections = null;
            projectionStates = null;
            projectionCount = 0;
        }
    }

    /**
     * Invocation-owned relation transport. This is a source-observation wire,
     * not a pattern catalogue, recipe engine or cross-build cache. The caller
     * owns semantic-context construction and exclusive output-path ownership.
     * A recognized prior export is invalidated before this invocation starts.
     * Unrelated files and source/output aliases are refused intact. Callers
     * still require compiler success and independently validate source/context
     * seals; a payload digest is integrity evidence, not compiler authentication.
     * Binary identities are scoped to one source module. Until a module-qualified
     * wire schema is available, mixing source modules refuses the whole export;
     * ordinary compilation without relationOut retains its existing behavior.
     */
    private static final class RelationshipReceipt implements M3AST.Consumer {
        private static final long MAX_BYTES = 67_108_864;
        private final Path output;
        private final String context;
        private final TreeSet<String> sources = new TreeSet<>();
        private final TreeSet<String> symbols = new TreeSet<>();
        private final TreeSet<String> relations = new TreeSet<>();
        private final TreeSet<String> unresolved = new TreeSet<>();
        private final TreeMap<String, M3AST.RelationshipSymbol> identities = new TreeMap<>();
        private final TreeMap<URI, String> sourceSeals = new TreeMap<>();
        private long bytes;
        private int rows;
        private boolean published;
        private String sourceModule;

        RelationshipReceipt(Path output, String context, Iterable<? extends JavaFileObject> inputs,
                            Path... otherOutputs) throws IOException {
            this.output = checkedOutput(output);
            this.context = context;
            bytes = M3AST.RelationshipFacts.SCHEMA.length() + context.length() + 73L;
            for (JavaFileObject input : inputs) checkSource(input.toUri());
            for (Path other : otherOutputs) {
                if (other == null) continue;
                // An absent leaf can still alias through a symlinked parent.
                checkedOutput(other);
                if (sameOutput(this.output, other)
                        || Files.exists(this.output) && Files.exists(other)
                        && Files.isSameFile(this.output, other))
                    throw new IOException("M3AST relationship output aliases another output: " + other);
            }
            invalidateOwnedExport();
        }

        private void invalidateOwnedExport() throws IOException {
            if (!Files.exists(output)) return;
            byte[] previous;
            try (var input = Files.newInputStream(output, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                previous = input.readNBytes((int) MAX_BYTES + 1);
            }
            byte[] header = (M3AST.RelationshipFacts.SCHEMA + "\nC\t").getBytes(StandardCharsets.US_ASCII);
            int trailer = previous.length - 69; // END, tab, 64 lowercase hex digits, LF.
            if (previous.length > MAX_BYTES || trailer < header.length
                    || !Arrays.equals(previous, 0, header.length, header, 0, header.length))
                throw new IOException("refusing unrelated existing M3AST relationship output: " + output);
            MessageDigest digest;
            try { digest = MessageDigest.getInstance("SHA-256"); }
            catch (NoSuchAlgorithmException impossible) { throw new InternalError(impossible); }
            digest.update(previous, 0, trailer);
            String expected = "END\t" + HexFormat.of().formatHex(digest.digest()) + "\n";
            if (!new String(previous, trailer, 69, StandardCharsets.US_ASCII).equals(expected))
                throw new IOException("refusing unsealed existing M3AST relationship output: " + output);
            Files.delete(output);
        }

        private static Path checkedOutput(Path path) throws IOException {
            Path target = path.toAbsolutePath().normalize();
            for (Path at = target; at != null; at = at.getParent()) {
                if (isLinkOrJunction(at))
                    throw new IOException("refusing M3AST relationship output symlink: " + at);
                if (Files.exists(at) && (at.equals(target)
                        ? !Files.isRegularFile(at) : !Files.isDirectory(at)))
                    throw new IOException("invalid M3AST relationship output: " + at);
            }
            return target;
        }

        /** A junction of Windows is no symbolic link, but it leads elsewhere as well. */
        private static boolean isLinkOrJunction(Path path) {
            try {
                var attributes = Files.readAttributes(path,
                        java.nio.file.attribute.BasicFileAttributes.class,
                        java.nio.file.LinkOption.NOFOLLOW_LINKS);
                return attributes.isSymbolicLink() || attributes.isOther();
            } catch (IOException absent) {
                return false;
            }
        }

        @Override public void parsed(M3AST.Unit unit) throws IOException {
            checkSource(unit.tree().getSourceFile().toUri());
        }

        private void checkSource(URI uri) throws IOException {
            if ("file".equalsIgnoreCase(uri.getScheme())) {
                Path source = Path.of(uri).toAbsolutePath().normalize();
                if (output.equals(source) || Files.exists(output) && Files.exists(source)
                        && Files.isSameFile(output, source))
                    throw new IOException("M3AST relationship output aliases source: " + source);
            }
        }

        private void row(TreeSet<String> group, String line) throws IOException {
            if (!group.add(line)) return;
            if (++rows > 1_048_576 || line.length() + 1L > MAX_BYTES - bytes)
                throw new IOException("M3AST relationship transport budget exceeded");
            bytes += line.length() + 1L;
        }

        @Override public void analyzed(M3AST.Unit unit) throws Exception {
            JCTree.JCClassDecl declaration = analyzedDeclaration((LiveUnit) unit);
            if (declaration == null) return;
            Symbol.PackageSymbol location = declaration.sym.packge();
            if (location == null || location.modle == null)
                throw new IOException("M3AST relationships require a known source module");
            String module = location.modle.name.toString();
            if (sourceModule == null) sourceModule = module;
            else if (!sourceModule.equals(module))
                throw new IOException("M3AST relationships require one source module; compile modules separately");
            M3AST.RelationshipFacts facts = M3AST.relationshipFacts(unit);
            String uri = FactsReceipt.encoded(facts.sourceUri().toASCIIString());
            String source = "S\t" + uri + "\t" + facts.sourceUtf16Sha256() + "\t" + facts.sourceLength();
            String previous = sourceSeals.putIfAbsent(facts.sourceUri(), source);
            if (previous != null && !previous.equals(source))
                throw new IOException("M3AST relationship source generation changed");
            if (sourceSeals.size() > 65_536)
                throw new IOException("M3AST relationship source budget exceeded");
            row(sources, source);
            for (M3AST.RelationshipSymbol symbol : facts.symbols()) {
                M3AST.RelationshipSymbol prior = identities.putIfAbsent(symbol.identity(), symbol);
                if (prior != null && !prior.equals(symbol))
                    throw new IOException("M3AST relationship symbol conflicts across source units");
                row(symbols, "Y\t" + symbol.kind() + "\t" + FactsReceipt.encoded(symbol.identity())
                        + "\t" + FactsReceipt.encoded(symbol.owner()));
            }
            for (M3AST.Relationship relation : facts.relations())
                row(relations, "F\t" + relation.relation() + "\t" + FactsReceipt.encoded(relation.from())
                        + "\t" + FactsReceipt.encoded(relation.to()) + "\t" + uri
                        + "\t" + relation.start() + "\t" + relation.end());
            for (String reason : facts.unresolvedReasons())
                row(unresolved, "U\t" + uri + "\t" + FactsReceipt.encoded(reason));
        }

        void publish(M3AST.Summary summary) throws IOException {
            if (!summary.completed() || !summary.closed() || summary.compilerErrors() != 0
                    || summary.consumerFailed() || sources.isEmpty()) return;
            checkedOutput(output);
            for (URI uri : sourceSeals.keySet()) checkSource(uri);
            Path parent = output.getParent();
            Files.createDirectories(parent);
            Path temporary = Files.createTempFile(parent, ".m3ast-relations-", ".tmp");
            try {
                MessageDigest digest;
                try { digest = MessageDigest.getInstance("SHA-256"); }
                catch (NoSuchAlgorithmException impossible) { throw new InternalError(impossible); }
                try (var writer = Files.newOutputStream(temporary)) {
                    write(writer, digest, M3AST.RelationshipFacts.SCHEMA);
                    write(writer, digest, "C\t" + context);
                    for (String row : sources) write(writer, digest, row);
                    for (String row : symbols) write(writer, digest, row);
                    for (String row : relations) write(writer, digest, row);
                    for (String row : unresolved) write(writer, digest, row);
                    writer.write(("END\t" + HexFormat.of().formatHex(digest.digest()) + "\n")
                            .getBytes(StandardCharsets.UTF_8));
                }
                Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                published = true;
            } finally { Files.deleteIfExists(temporary); }
        }

        void discardPublished() throws IOException {
            if (published) {
                Files.deleteIfExists(output);
                published = false;
            }
        }

        private static void write(java.io.OutputStream output, MessageDigest digest, String row) throws IOException {
            byte[] bytes = (row + "\n").getBytes(StandardCharsets.UTF_8);
            output.write(bytes);
            digest.update(bytes);
        }

        void clear() {
            sources.clear();
            symbols.clear();
            relations.clear();
            unresolved.clear();
            identities.clear();
            sourceSeals.clear();
            sourceModule = null;
        }
    }

    /** Bounded, invocation-owned transport of immutable event facts, never a dependency store. */
    private static final class FactsReceipt implements M3AST.Consumer {
        private static final int MAX_TYPES = 65_536;
        private static final long MAX_TEXT = 8_388_608;
        private final Path output;
        private final UUID invocation;
        private M3AST.BuildFacts[] values = new M3AST.BuildFacts[16];
        private int count;
        private long retainedText;
        private long skipped;

        FactsReceipt(Path output, UUID invocation) {
            this.output = output;
            this.invocation = invocation;
        }

        @Override public void analyzed(M3AST.Unit unit) throws Exception {
            // Module/package-only events have no original top-level class declaration.
            if (analyzedDeclaration((LiveUnit) unit) == null) { skipped++; return; }
            if (count == MAX_TYPES) throw new IOException("M3AST facts type budget exceeded");
            M3AST.BuildFacts facts = M3AST.buildFacts(unit);
            long text = facts.sourceUri().toASCIIString().length() + 64L
                    + facts.analyzedBinaryName().length();
            for (String name : facts.declaredBinaryNames()) text += name.length() + 1L;
            for (String name : facts.referencedBinaryNames()) text += name.length() + 1L;
            if (text > MAX_TEXT - retainedText)
                throw new IOException("M3AST facts retained-text budget exceeded");
            if (count == values.length) values = Arrays.copyOf(values, values.length << 1);
            values[count++] = facts;
            retainedText += text;
        }

        void publish(M3AST.Summary summary) throws IOException {
            if (!summary.completed() || !summary.closed() || summary.compilerErrors() != 0
                    || summary.consumerFailed() || count == 0) return;
            Arrays.sort(values, 0, count, Comparator
                    .comparing((M3AST.BuildFacts value) -> value.sourceUri().toASCIIString())
                    .thenComparing(M3AST.BuildFacts::analyzedBinaryName));
            for (int index = 1; index < count; index++) {
                M3AST.BuildFacts left = values[index - 1], right = values[index];
                if (left.sourceUri().equals(right.sourceUri())
                        && left.analyzedBinaryName().equals(right.analyzedBinaryName()))
                    throw new IOException("duplicate M3AST analyzed fact slice");
            }
            Path parent = output.getParent();
            Files.createDirectories(parent);
            Path temporary = Files.createTempFile(parent, ".m3ast-facts-", ".tmp");
            try {
                try (ReceiptWriter writer = new ReceiptWriter(temporary)) {
                    writer.row(M3AST.BuildFacts.SCHEMA, "PARTIAL", invocation.toString());
                    writer.row("OUTPUT", encoded(output.toString()));
                    long declarations = 0, references = 0;
                    for (int index = 0; index < count; index++) {
                        M3AST.BuildFacts facts = values[index];
                        String slot = Integer.toString(index);
                        writer.row("TYPE", slot, encoded(facts.sourceUri().toASCIIString()),
                                Integer.toString(facts.sourceLength()), facts.sourceUtf16Sha256(),
                                encoded(facts.analyzedBinaryName()),
                                Boolean.toString(facts.hasUnresolvedSymbols()));
                        for (String name : facts.declaredBinaryNames()) {
                            writer.row("DECLARE", slot, encoded(name));
                            declarations++;
                        }
                        for (String name : facts.referencedBinaryNames()) {
                            writer.row("REFERENCE", slot, encoded(name));
                            references++;
                        }
                    }
                    writer.row("SUMMARY", Long.toString(summary.parsedUnits()),
                            Long.toString(summary.analyzedTypes()), Long.toString(summary.capturedSources()),
                            Long.toString(summary.sourceReads()), Long.toString(summary.projectionComputations()),
                            Long.toString(summary.projectionHits()), Integer.toString(summary.compilerErrors()),
                            Boolean.toString(summary.completed()), Boolean.toString(summary.closed()),
                            Boolean.toString(summary.consumerFailed()), Long.toString(skipped));
                    writer.row("END", Integer.toString(count), Long.toString(declarations),
                            Long.toString(references));
                }
                Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }

        void clear() {
            values = null;
            count = 0;
            retainedText = 0;
        }

        private static String encoded(String value) {
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(value.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** All columns are ASCII: decimal, boolean, schema names or base64url UTF-8. */
    private static final class ReceiptWriter implements AutoCloseable {
        private static final long MAX_BYTES = 67_108_864;
        private final BufferedWriter writer;
        private long bytes;

        ReceiptWriter(Path file) throws IOException {
            writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                    StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        }

        void row(String... values) throws IOException {
            long length = values.length;
            for (String value : values) length += value.length();
            if (length > MAX_BYTES - bytes)
                throw new IOException("M3AST facts output byte budget exceeded");
            for (int index = 0; index < values.length; index++) {
                if (index != 0) writer.write('\t');
                writer.write(values[index]);
            }
            writer.write('\n');
            bytes += length;
        }

        @Override public void close() throws IOException { writer.close(); }
    }

    private static final class Trace implements M3AST.Consumer {
        private final BufferedWriter writer;

        Trace(Path path) throws IOException {
            writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            try {
                writer.write("# M3AST-1 actual javac events; no independent parse or attribution\n");
                writer.write("phase\tsource\ttype\n");
            } catch (IOException | RuntimeException | Error failure) {
                try { writer.close(); }
                catch (Throwable cleanup) { if (cleanup != failure) failure.addSuppressed(cleanup); }
                throw failure;
            }
        }

        private void event(M3AST.Unit unit) throws IOException {
            writer.write(unit.phase().name());
            writer.write('\t');
            writer.write(unit.tree().getSourceFile().toUri().toASCIIString());
            writer.write('\t');
            if (unit.analyzedType() != null)
                writer.write(unit.analyzedType().getQualifiedName().toString());
            writer.write('\n');
        }

        @Override public void parsed(M3AST.Unit unit) throws IOException { event(unit); }
        @Override public void analyzed(M3AST.Unit unit) throws IOException { event(unit); }
        @Override public void finished(M3AST.Summary summary) throws IOException {
            try {
                writer.write("# parsed=" + summary.parsedUnits() + " analyzed=" + summary.analyzedTypes()
                        + " captures=" + summary.capturedSources() + " extraSourceReads=" + summary.sourceReads() + " projections=" + summary.projectionComputations()
                        + " hits=" + summary.projectionHits() + " errors=" + summary.compilerErrors()
                        + " completed=" + summary.completed() + " consumerFailed=" + summary.consumerFailed() + "\n");
            } finally { writer.close(); }
        }
    }
}
