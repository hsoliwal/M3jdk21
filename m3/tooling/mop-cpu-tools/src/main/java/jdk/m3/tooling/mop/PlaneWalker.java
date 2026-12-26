// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeParameterTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One pre-order walk of a method's syntax tree into two token sequences:
 * <ul>
 *   <li>STRUCTURE: the {@link Tree.Kind} name of every node;</li>
 *   <li>LOGIC: the kind, plus a name where the node carries one. A name the method itself declares (its own name,
 *       parameters, locals, lambda parameters, type parameters) is replaced by {@code $n}, numbered in order of first
 *       appearance in the walk; any other name (fields, called methods, types, member selections) is kept, because it
 *       is behaviour. Literal values are abstracted to their kind ({@code INT_LITERAL}).</li>
 * </ul>
 * Two methods that differ only by a consistent local renaming or by literal values have equal LOGIC tokens. The walk
 * is syntactic only (no attribution), so a local that shadows a field also abstracts that field's simple-name uses.
 */
public final class PlaneWalker extends TreeScanner<Void, Void> {
    private final Set<String> declared;
    private final Map<String, String> renames = new HashMap<>();
    private final List<String> structure = new ArrayList<>();
    private final List<String> logic = new ArrayList<>();

    private PlaneWalker(Set<String> declared) {
        this.declared = declared;
    }

    /**
     * Walks a method.
     *
     * @param method the method or constructor tree
     * @return the finished walker
     */
    public static PlaneWalker walk(MethodTree method) {
        PlaneWalker walker = new PlaneWalker(declaredNames(method));
        walker.scan(method, null);
        return walker;
    }

    /**
     * The STRUCTURE tokens.
     *
     * @return the node kinds in pre-order
     */
    public List<String> structure() {
        return List.copyOf(structure);
    }

    /**
     * The LOGIC tokens.
     *
     * @return the normalized tokens in pre-order
     */
    public List<String> logic() {
        return List.copyOf(logic);
    }

    /**
     * Records the node, then walks its children.
     *
     * @param node   the node, possibly null
     * @param unused unused
     * @return null, as every {@link TreeScanner} without reduction
     */
    @Override
    public Void scan(Tree node, Void unused) {
        if (node != null) {
            String kind = node.getKind().name();
            structure.add(kind);
            logic.add(logicToken(node, kind));
        }
        return super.scan(node, unused);
    }

    private String logicToken(Tree node, String kind) {
        return switch (node) {
            case IdentifierTree id -> kind + ":" + local(id.getName().toString());
            case VariableTree variable -> kind + ":" + local(variable.getName().toString());
            case MethodTree method -> kind + ":" + local(method.getName().toString());
            case TypeParameterTree parameter -> kind + ":" + local(parameter.getName().toString());
            case MemberSelectTree select -> kind + ":" + select.getIdentifier();
            case LiteralTree literal -> kind;
            default -> kind;
        };
    }

    private String local(String name) {
        return declared.contains(name) ? renames.computeIfAbsent(name, n -> "$" + renames.size()) : name;
    }

    private static Set<String> declaredNames(MethodTree method) {
        Set<String> names = new HashSet<>();
        names.add(method.getName().toString());
        new TreeScanner<Void, Void>() {
            @Override
            public Void visitVariable(VariableTree variable, Void unused) {
                names.add(variable.getName().toString());
                return super.visitVariable(variable, unused);
            }

            @Override
            public Void visitTypeParameter(TypeParameterTree parameter, Void unused) {
                names.add(parameter.getName().toString());
                return super.visitTypeParameter(parameter, unused);
            }
        }.scan(method, null);
        return names;
    }
}
