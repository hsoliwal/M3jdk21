// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_java_lsem.py (_parse_package_imports, _type_declarations, _members_for_type);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.lsem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.lsem.JavaDeclarations.Depth;
import jdk.m3.tooling.cpullm.next.lsem.JavaDeclarations.Mods;
import jdk.m3.tooling.cpullm.next.lsem.JavaDeclarations.NodeSpec;
import jdk.m3.tooling.cpullm.next.lsem.JavaDeclarations.Stripped;
import jdk.m3.tooling.cpullm.next.lsem.JavaLexer.PositionMap;
import jdk.m3.tooling.cpullm.next.lsem.JavaLexer.Token;

/** Package/import, type and member declarations of the Java LSEM. */
final class JavaTypes {
    private static final Set<String> TYPE_KEYWORDS = Set.of("class", "interface", "enum", "record");
    private static final Set<String> BOUNDARY = Set.of(";", "{", "}");

    private JavaTypes() { }

    /** {@code _parse_package_imports}: returns the package; imports are appended to {@code imports}. */
    static String packageImports(List<Token> tokens, int[] source, PositionMap pos, List<Map<String, Object>> imports) {
        String pkg = "";
        int index = 0;
        while (index < tokens.size()) {
            Token token = tokens.get(index);
            if (!"package".equals(token.value()) && !"import".equals(token.value())) {
                index++;
                continue;
            }
            int endIndex = JavaDeclarations.findStatement(tokens, index, ";");
            if (endIndex < 0) {
                break;
            }
            List<Token> body = tokens.subList(index + 1, endIndex);
            boolean isStatic = !body.isEmpty() && "static".equals(body.get(0).value());
            if (isStatic) {
                body = body.subList(1, body.size());
            }
            StringBuilder value = new StringBuilder();
            for (Token t : body) {
                value.append(t.value());
            }
            if ("package".equals(token.value())) {
                pkg = value.toString();
            } else {
                NodeSpec spec = new NodeSpec();
                spec.declarationEnd = tokens.get(endIndex).end();
                spec.signature = tokens.subList(index, endIndex + 1);
                spec.extra = new LinkedHashMap<>();
                spec.extra.put("static", isStatic);
                spec.extra.put("wildcard", value.toString().endsWith(".*"));
                imports.add(JavaDeclarations.node("import", value.toString(), source, pos, token.start(),
                        tokens.get(endIndex).end(), spec));
            }
            index = endIndex + 1;
        }
        return pkg;
    }

    /** {@code _type_declarations(tokens, source, pos, braces)}. */
    static List<Map<String, Object>> typeDeclarations(List<Token> tokens, int[] source, PositionMap pos,
            Map<Integer, Integer> braces) {
        List<Map<String, Object>> types = new ArrayList<>();
        for (int index = 0; index < tokens.size(); index++) {
            Token token = tokens.get(index);
            boolean annotationInterface = "interface".equals(token.value()) && index > 0
                    && "@".equals(tokens.get(index - 1).value());
            if (!TYPE_KEYWORDS.contains(token.value()) && !annotationInterface) {
                continue;
            }
            if ("class".equals(token.value()) && index > 0 && ".".equals(tokens.get(index - 1).value())) {
                continue;
            }
            int nameIndex = index + 1;
            if (nameIndex >= tokens.size() || !"ident".equals(tokens.get(nameIndex).kind())) {
                continue;
            }
            int keywordAt = annotationInterface ? index - 1 : index;
            int prefixStart = keywordAt;
            while (prefixStart > 0 && !BOUNDARY.contains(tokens.get(prefixStart - 1).value())) {
                prefixStart--;
            }
            Stripped prefixClean = JavaDeclarations.stripAnnotations(tokens.subList(prefixStart, keywordAt));
            if (!JavaDeclarations.modifiers(prefixClean.rest()).rest().isEmpty()) {
                continue;
            }
            int opening = -1;
            Depth depth = new Depth();
            for (int cursor = nameIndex + 1; cursor < tokens.size(); cursor++) {
                String value = tokens.get(cursor).value();
                depth.update(value);
                if ("{".equals(value) && depth.top()) {
                    opening = cursor;
                    break;
                } else if (";".equals(value) && depth.top()) {
                    break;
                }
            }
            if (opening < 0 || !braces.containsKey(opening)) {
                continue;
            }
            int closing = braces.get(opening);
            int boundary = prefixStart;
            List<Token> header = tokens.subList(boundary, opening);
            Stripped stripped = JavaDeclarations.stripAnnotations(header);
            Mods mods = JavaDeclarations.modifiers(stripped.rest());
            List<Token> clean = mods.rest();
            String kind = annotationInterface ? "annotation" : token.value();
            String name = tokens.get(nameIndex).value();
            List<String> headerValues = new ArrayList<>(clean.size());
            for (Token t : clean) {
                headerValues.add(t.value());
            }
            Map<String, List<Object>> relations = new LinkedHashMap<>();
            for (String marker : List.of("extends", "implements", "permits")) {
                List<Object> target = new ArrayList<>();
                relations.put(marker, target);
                int markerIndex = headerValues.indexOf(marker);
                if (markerIndex < 0) {
                    continue;
                }
                int stop = clean.size();
                for (String other : List.of("implements", "permits")) {
                    int found = indexOfFrom(headerValues, other, markerIndex + 1);
                    if (found >= 0) {
                        stop = Math.min(stop, found);
                    }
                }
                List<List<Token>> parts = new ArrayList<>();
                parts.add(new ArrayList<>());
                int angle = 0;
                for (Token part : clean.subList(Math.min(markerIndex + 1, Math.max(stop, markerIndex + 1)),
                        Math.max(stop, markerIndex + 1))) {
                    if ("<".equals(part.value())) {
                        angle++;
                    }
                    if (">".equals(part.value()) && angle != 0) {
                        angle--;
                    }
                    if (",".equals(part.value()) && angle == 0) {
                        parts.add(new ArrayList<>());
                    } else {
                        parts.get(parts.size() - 1).add(part);
                    }
                }
                for (List<Token> part : parts) {
                    if (!part.isEmpty()) {
                        target.add(JavaDeclarations.tokenText(part));
                    }
                }
            }
            NodeSpec spec = new NodeSpec();
            spec.declarationEnd = tokens.get(opening).end();
            spec.modifiers = mods.modifiers();
            spec.annotations = stripped.annotations();
            spec.signature = header;
            spec.extra = new LinkedHashMap<>();
            spec.extra.put("body_open_token", opening);
            spec.extra.put("body_close_token", closing);
            spec.extra.put("body_start", tokens.get(opening).end());
            spec.extra.put("body_end", tokens.get(closing).start());
            spec.extra.put("extends", relations.get("extends"));
            spec.extra.put("implements", relations.get("implements"));
            spec.extra.put("permits", relations.get("permits"));
            spec.extra.put("members", new ArrayList<Object>());
            types.add(JavaDeclarations.node(kind, name, source, pos, tokens.get(boundary).start(),
                    tokens.get(closing).end(), spec));
        }
        for (Map<String, Object> child : types) {
            Map<String, Object> best = null;
            for (Map<String, Object> candidate : types) {
                if (candidate != child && intOf(candidate, "body_start") <= intOf(child, "start")
                        && intOf(child, "end") <= intOf(candidate, "body_end")) {
                    if (best == null || width(candidate) < width(best)) {
                        best = candidate;
                    }
                }
            }
            if (best != null) {
                child.put("parent", best.get("name"));
            }
        }
        List<Map<String, Object>> sorted = new ArrayList<>(types);
        sorted.sort(Comparator.comparingInt((Map<String, Object> row) -> intOf(row, "start"))
                .thenComparingInt(row -> intOf(row, "end")));
        return sorted;
    }

    private static int width(Map<String, Object> row) {
        return intOf(row, "end") - intOf(row, "start");
    }

    static int intOf(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).intValue();
    }

    private static int indexOfFrom(List<String> values, String needle, int from) {
        for (int i = from; i < values.size(); i++) {
            if (values.get(i).equals(needle)) {
                return i;
            }
        }
        return -1;
    }

    /** {@code _members_for_type(type_row, tokens, source, pos, braces, nested_types, diagnostics)}. */
    static List<Object> members(Map<String, Object> typeRow, List<Token> tokens, int[] source, PositionMap pos,
            Map<Integer, Integer> braces, List<Map<String, Object>> nestedTypes, List<Object> diagnostics) {
        int opening = intOf(typeRow, "body_open_token");
        int closing = intOf(typeRow, "body_close_token");
        String typeName = (String) typeRow.get("name");
        Map<Integer, Map<String, Object>> nestedByOpen = new LinkedHashMap<>();
        for (Map<String, Object> row : nestedTypes) {
            if (typeName.equals(row.get("parent"))) {
                nestedByOpen.put(intOf(row, "body_open_token"), row);
            }
        }
        List<Object> members = new ArrayList<>();
        int index = opening + 1;
        while (index < closing) {
            String head = tokens.get(index).value();
            if (";".equals(head) || ",".equals(head)) {
                index++;
                continue;
            }
            if ("}".equals(head)) {
                break;
            }
            int startIndex = index;
            Depth depth = new Depth();
            int boundaryIndex = -1;
            while (index < closing) {
                String value = tokens.get(index).value();
                depth.update(value);
                if (depth.top() && (";".equals(value) || "{".equals(value))) {
                    boundaryIndex = index;
                    break;
                }
                index++;
            }
            if (boundaryIndex < 0) {
                break;
            }
            List<Token> header = tokens.subList(startIndex, boundaryIndex);
            Token boundaryToken = tokens.get(boundaryIndex);
            boolean brace = "{".equals(boundaryToken.value());
            if (header.isEmpty() && brace) {
                Integer close = braces.get(boundaryIndex);
                if (close == null) {
                    break;
                }
                NodeSpec spec = spec(boundaryToken.end(), typeName, List.of(), List.of(), header);
                spec.extra.put("static", false);
                members.add(JavaDeclarations.node("initializer", "<initializer>", source, pos, boundaryToken.start(),
                        tokens.get(close).end(), spec));
                index = close + 1;
                continue;
            }
            if (nestedByOpen.containsKey(boundaryIndex)) {
                index = braces.get(boundaryIndex) + 1;
                continue;
            }
            Stripped compactStripped = JavaDeclarations.stripAnnotations(header);
            Mods compactMods = JavaDeclarations.modifiers(compactStripped.rest());
            List<Token> compactRest = compactMods.rest();
            boolean compactConstructor = brace && compactRest.size() == 1 && "ident".equals(compactRest.get(0).kind())
                    && compactRest.get(0).value().equals(typeName);
            if (compactConstructor) {
                Integer close = braces.get(boundaryIndex);
                if (close == null) {
                    break;
                }
                List<Object> calls = JavaDeclarations.callsInBody(tokens, boundaryIndex + 1, close, typeName);
                NodeSpec spec = spec(boundaryToken.end(), typeName, compactMods.modifiers(),
                        compactStripped.annotations(), header);
                spec.extra.put("return_type", "");
                spec.extra.put("parameters", "<record-components>");
                spec.extra.put("throws", "");
                spec.extra.put("abstract_or_native", false);
                spec.extra.put("compact_record_constructor", true);
                spec.extra.put("calls", calls);
                members.add(JavaDeclarations.node("constructor", typeName, source, pos,
                        tokens.get(startIndex).start(), tokens.get(close).end(), spec));
                index = close + 1;
                continue;
            }
            Map<String, Object> shape = JavaDeclarations.methodShape(header, typeName);
            boolean hasAssign = header.stream().anyMatch(t -> "=".equals(t.value()));
            if (brace && hasAssign) {
                Integer close = braces.get(boundaryIndex);
                if (close == null) {
                    break;
                }
                int endIndex = close;
                int cursor = close + 1;
                while (cursor < closing && !";".equals(tokens.get(cursor).value())) {
                    cursor++;
                }
                if (cursor < closing) {
                    endIndex = cursor;
                }
                Stripped stripped = JavaDeclarations.stripAnnotations(header);
                Mods mods = JavaDeclarations.modifiers(stripped.rest());
                List<String> names = JavaDeclarations.fieldNames(header);
                String kind = mods.modifiers().contains("static") && mods.modifiers().contains("final") ? "constant"
                        : "field";
                NodeSpec spec = spec(boundaryToken.start(), typeName, mods.modifiers(), stripped.annotations(), header);
                spec.extra.put("names", new ArrayList<Object>(names));
                spec.extra.put("anonymous_or_array_body", true);
                members.add(JavaDeclarations.node(kind, names.isEmpty() ? "<field>" : names.get(0), source, pos,
                        tokens.get(startIndex).start(), tokens.get(endIndex).end(), spec));
                index = endIndex + 1;
                continue;
            }
            if (shape != null) {
                int endIndex;
                List<Object> calls;
                if (brace) {
                    Integer close = braces.get(boundaryIndex);
                    if (close == null) {
                        break;
                    }
                    endIndex = close;
                    calls = JavaDeclarations.callsInBody(tokens, boundaryIndex + 1, close, (String) shape.get("name"));
                } else {
                    endIndex = boundaryIndex;
                    calls = new ArrayList<>();
                }
                String kind = Boolean.TRUE.equals(shape.get("constructor")) ? "constructor" : "method";
                @SuppressWarnings("unchecked")
                List<String> shapeMods = (List<String>) shape.get("modifiers");
                @SuppressWarnings("unchecked")
                List<String> shapeAnnotations = (List<String>) shape.get("annotations");
                NodeSpec spec = spec(boundaryToken.end(), typeName, shapeMods, shapeAnnotations, header);
                spec.extra.put("return_type", shape.get("return_type"));
                spec.extra.put("parameters", shape.get("parameters"));
                spec.extra.put("throws", shape.get("throws"));
                spec.extra.put("abstract_or_native", ";".equals(boundaryToken.value()));
                spec.extra.put("calls", calls);
                members.add(JavaDeclarations.node(kind, (String) shape.get("name"), source, pos,
                        tokens.get(startIndex).start(), tokens.get(endIndex).end(), spec));
                index = endIndex + 1;
                continue;
            }
            Stripped stripped = JavaDeclarations.stripAnnotations(header);
            Mods mods = JavaDeclarations.modifiers(stripped.rest());
            boolean isStatic = mods.modifiers().contains("static");
            if (brace && mods.rest().isEmpty()) {
                Integer close = braces.get(boundaryIndex);
                if (close == null) {
                    break;
                }
                NodeSpec spec = spec(boundaryToken.end(), typeName, mods.modifiers(), stripped.annotations(), header);
                spec.extra.put("static", isStatic);
                members.add(JavaDeclarations.node("initializer", isStatic ? "<static_initializer>" : "<initializer>",
                        source, pos, tokens.get(startIndex).start(), tokens.get(close).end(), spec));
                index = close + 1;
                continue;
            }
            if (";".equals(boundaryToken.value())) {
                List<String> names = JavaDeclarations.fieldNames(header);
                String kind = isStatic && mods.modifiers().contains("final") ? "constant" : "field";
                if ("enum".equals(typeRow.get("kind")) && mods.modifiers().isEmpty() && !names.isEmpty()) {
                    kind = "enum_constants";
                }
                NodeSpec spec = spec(boundaryToken.end(), typeName, mods.modifiers(), stripped.annotations(), header);
                spec.extra.put("names", new ArrayList<Object>(names));
                members.add(JavaDeclarations.node(kind, names.isEmpty() ? "<member>" : names.get(0), source, pos,
                        tokens.get(startIndex).start(), boundaryToken.end(), spec));
                index = boundaryIndex + 1;
                continue;
            }
            String[] template = JavaDeclarations.template(header, "");
            Map<String, Object> diagnostic = new LinkedHashMap<>();
            diagnostic.put("code", "UNCLASSIFIED_MEMBER");
            diagnostic.put("type", typeName);
            diagnostic.put("line", tokens.get(startIndex).line());
            String text = PyStr.strip(PyStr.slice(source, tokens.get(startIndex).start(), boundaryToken.end()));
            diagnostic.put("text", text.codePointCount(0, text.length()) > 500
                    ? text.substring(0, text.offsetByCodePoints(0, 500)) : text);
            diagnostic.put("template", template[0]);
            diagnostic.put("regex_seed", template[1]);
            diagnostics.add(diagnostic);
            Integer close = braces.get(boundaryIndex);
            index = close != null ? close + 1 : boundaryIndex + 1;
        }
        return members;
    }

    private static NodeSpec spec(int declarationEnd, String parent, List<String> modifiers, List<String> annotations,
            List<Token> header) {
        NodeSpec spec = new NodeSpec();
        spec.declarationEnd = declarationEnd;
        spec.parent = parent;
        spec.modifiers = modifiers;
        spec.annotations = annotations;
        spec.signature = header;
        spec.extra = new LinkedHashMap<>();
        return spec;
    }
}
