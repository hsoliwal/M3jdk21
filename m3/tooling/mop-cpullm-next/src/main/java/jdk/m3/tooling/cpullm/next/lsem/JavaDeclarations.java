// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_java_lsem.py (_token_text, _top_level_positions, _strip_annotations, _modifiers,
// _template, _node, _find_statement, _method_shape, _field_names, _calls_in_body);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.lsem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.lsem.JavaLexer.PositionMap;
import jdk.m3.tooling.cpullm.next.lsem.JavaLexer.Token;

/** Token-level declaration helpers of the Java LSEM. */
final class JavaDeclarations {
    static final Set<String> MODIFIERS = Set.of(("public protected private abstract static final transient volatile "
            + "synchronized native strictfp default sealed non-sealed").split(" "));
    static final Set<String> CONTROL_CALL_WORDS = Set.of("if", "for", "while", "switch", "catch", "synchronized",
            "return", "throw", "assert", "new", "this", "super");
    static final Set<String> CONTEXTUAL_IDENTIFIERS = Set.of("record", "var", "yield", "sealed", "permits");
    private static final Set<String> NO_SPACE_BEFORE = Set.of(";", ",", ".", ")", "]", "}", "(", "[", "<", ">", "::");
    private static final Set<String> NO_SPACE_AFTER = Set.of(".", "(", "[", "<", "@", "::");
    private static final String ID_RE = "[A-Za-z_$][A-Za-z0-9_$]*";

    private JavaDeclarations() { }

    /** Result of {@code _strip_annotations}. */
    record Stripped(List<Token> rest, List<String> annotations) { }

    /** Result of {@code _modifiers}. */
    record Mods(List<String> modifiers, List<Token> rest) { }

    static boolean isIdentifier(Token token) {
        return "ident".equals(token.kind()) || CONTEXTUAL_IDENTIFIERS.contains(token.value());
    }

    /** {@code _token_text(tokens)}. */
    static String tokenText(List<Token> tokens) {
        if (tokens.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        String previous = "";
        boolean any = false;
        for (Token token : tokens) {
            String value = token.value();
            if (any && !NO_SPACE_BEFORE.contains(value) && !NO_SPACE_AFTER.contains(previous)) {
                out.append(' ');
            }
            out.append(value);
            any = true;
            previous = value;
        }
        return PyStr.strip(out.toString());
    }

    /** Depth tracker shared by the delimiter scans. */
    static final class Depth {
        int paren;
        int bracket;
        int angle;

        boolean top() {
            return paren == 0 && bracket == 0 && angle == 0;
        }

        void update(String value) {
            switch (value) {
                case "(" -> paren++;
                case ")" -> paren = Math.max(0, paren - 1);
                case "[" -> bracket++;
                case "]" -> bracket = Math.max(0, bracket - 1);
                case "<" -> angle++;
                case ">" -> {
                    if (angle != 0) {
                        angle--;
                    }
                }
                case ">>", ">>>" -> {
                    if (angle != 0) {
                        angle = Math.max(0, angle - value.length());
                    }
                }
                default -> { }
            }
        }
    }

    /** {@code _top_level_positions(tokens, values)}. */
    static List<Integer> topLevelPositions(List<Token> tokens, Set<String> values) {
        Depth depth = new Depth();
        List<Integer> out = new ArrayList<>();
        for (int index = 0; index < tokens.size(); index++) {
            String value = tokens.get(index).value();
            if (depth.top() && values.contains(value)) {
                out.add(index);
            }
            depth.update(value);
        }
        return out;
    }

    /** {@code _strip_annotations(tokens)}. */
    static Stripped stripAnnotations(List<Token> tokens) {
        List<Token> result = tokens;
        List<String> annotations = new ArrayList<>();
        while (!result.isEmpty() && "@".equals(result.get(0).value())) {
            int end = 1;
            while (end < result.size() && ("ident".equals(result.get(end).kind()) || ".".equals(result.get(end).value()))) {
                end++;
            }
            if (end < result.size() && "(".equals(result.get(end).value())) {
                int depth = 0;
                while (end < result.size()) {
                    String value = result.get(end).value();
                    if ("(".equals(value)) {
                        depth++;
                    } else if (")".equals(value)) {
                        depth--;
                        if (depth == 0) {
                            end++;
                            break;
                        }
                    }
                    end++;
                }
            }
            annotations.add(tokenText(result.subList(0, end)));
            result = result.subList(end, result.size());
        }
        return new Stripped(new ArrayList<>(result), annotations);
    }

    /** {@code _modifiers(tokens)}. */
    static Mods modifiers(List<Token> tokens) {
        List<String> mods = new ArrayList<>();
        int i = 0;
        while (i < tokens.size() && MODIFIERS.contains(tokens.get(i).value())) {
            mods.add(tokens.get(i).value());
            i++;
        }
        return new Mods(mods, new ArrayList<>(tokens.subList(i, tokens.size())));
    }

    /** {@code _template(tokens, declared_name=...)}: [template, regex_seed]. */
    static String[] template(List<Token> tokens, String declaredName) {
        List<String> normalized = new ArrayList<>(tokens.size());
        for (Token token : tokens) {
            String value = token.value();
            if (!declaredName.isEmpty() && value.equals(declaredName)) {
                normalized.add("<NAME>");
            } else if ("ident".equals(token.kind())) {
                normalized.add("<ID>");
            } else if ("number".equals(token.kind())) {
                normalized.add("<NUM>");
            } else {
                normalized.add(value);
            }
        }
        List<String> compact = new ArrayList<>(normalized.size());
        for (String value : normalized) {
            if ("<ID>".equals(value) && !compact.isEmpty() && "<ID>".equals(compact.get(compact.size() - 1))) {
                continue;
            }
            compact.add(value);
        }
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < compact.size(); i++) {
            if (i > 0) {
                regex.append("\\s*");
            }
            String part = compact.get(i);
            regex.append(switch (part) {
                case "<NAME>" -> "(?P<name>" + ID_RE + ")";
                case "<ID>" -> ID_RE;
                case "<NUM>" -> "(?:0[xX][0-9A-Fa-f_]+|0[bB][01_]+|\\d[\\d_]*(?:\\.\\d[\\d_]*)?)";
                default -> PyStr.reEscape(part);
            });
        }
        return new String[] {String.join(" ", compact), regex.toString()};
    }

    /** {@code _trim_source(text, start, end)}. */
    static int[] trimSource(int[] text, int start, int end) {
        while (start < end && PyStr.isSpace(text[start])) {
            start++;
        }
        while (end > start && PyStr.isSpace(text[end - 1])) {
            end--;
        }
        return new int[] {start, end};
    }

    /** Builder for {@code _node(...)} keyword arguments. */
    static final class NodeSpec {
        Integer declarationEnd;
        String parent;
        List<String> modifiers = List.of();
        List<String> annotations = List.of();
        List<Token> signature = List.of();
        Map<String, Object> extra;
    }

    /** {@code _node(kind, name, source, pos, start, end, ...)}. */
    static Map<String, Object> node(String kind, String name, int[] source, PositionMap pos, int start, int end,
            NodeSpec spec) {
        int[] trimmed = trimSource(source, start, end);
        start = trimmed[0];
        end = trimmed[1];
        int declarationEnd = spec.declarationEnd == null ? end : Math.max(start, Math.min(end, spec.declarationEnd));
        String declaration = PyStr.strip(PyStr.slice(source, start, declarationEnd));
        String[] template = template(spec.signature, name);
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("kind", kind);
        record.put("name", name);
        record.put("parent", spec.parent);
        pos.span(record, start, end);
        record.put("declaration_end", declarationEnd);
        record.put("declaration_end_byte", pos.bytePos(declarationEnd));
        record.put("declaration", declaration);
        record.put("declaration_sha256", Sha.text(declaration));
        record.put("modifiers", new ArrayList<Object>(spec.modifiers));
        record.put("annotations", new ArrayList<Object>(spec.annotations));
        record.put("template", template[0]);
        record.put("regex_seed", template[1]);
        if (spec.extra != null) {
            record.putAll(spec.extra);
        }
        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("kind", kind);
        identity.put("name", name);
        identity.put("parent", spec.parent);
        identity.put("start_byte", record.get("start_byte"));
        identity.put("end_byte", record.get("end_byte"));
        identity.put("declaration_sha256", record.get("declaration_sha256"));
        record.put("node_id", Sha.json(identity));
        return record;
    }

    /** {@code _find_statement(tokens, start, terminator)}: index or -1. */
    static int findStatement(List<Token> tokens, int start, String terminator) {
        Depth depth = new Depth();
        for (int index = start; index < tokens.size(); index++) {
            String value = tokens.get(index).value();
            depth.update(value);
            if (value.equals(terminator) && depth.top()) {
                return index;
            }
        }
        return -1;
    }

    /** {@code _method_shape(header, type_name)}, or {@code null}. */
    static Map<String, Object> methodShape(List<Token> header, String typeName) {
        Stripped stripped = stripAnnotations(header);
        Mods mods = modifiers(stripped.rest());
        List<Token> clean = mods.rest();
        if (clean.isEmpty()) {
            return null;
        }
        List<Integer> topParens = topLevelPositions(clean, Set.of("("));
        if (topParens.isEmpty()) {
            return null;
        }
        int openPos = topParens.get(topParens.size() - 1);
        if (openPos == 0) {
            return null;
        }
        Token nameToken = clean.get(openPos - 1);
        if (!isIdentifier(nameToken) || CONTROL_CALL_WORDS.contains(nameToken.value())) {
            return null;
        }
        for (int k = 0; k < openPos; k++) {
            if ("=".equals(clean.get(k).value())) {
                return null;
            }
        }
        int depth = 0;
        int closePos = -1;
        for (int idx = openPos; idx < clean.size(); idx++) {
            String value = clean.get(idx).value();
            if ("(".equals(value)) {
                depth++;
            } else if (")".equals(value)) {
                depth--;
                if (depth == 0) {
                    closePos = idx;
                    break;
                }
            }
        }
        if (closePos < 0) {
            return null;
        }
        boolean constructor = nameToken.value().equals(typeName);
        List<Token> prefix = clean.subList(0, openPos - 1);
        String returnType = constructor ? "" : tokenText(prefix.isEmpty() ? prefix : prefix.subList(prefix.size() - 1,
                prefix.size()));
        if (!constructor && !prefix.isEmpty()) {
            returnType = tokenText(prefix);
        }
        String params = tokenText(clean.subList(openPos + 1, closePos));
        String throwsText = "";
        if (closePos + 1 < clean.size() && "throws".equals(clean.get(closePos + 1).value())) {
            throwsText = tokenText(clean.subList(Math.min(closePos + 2, clean.size()), clean.size()));
        }
        Map<String, Object> shape = new LinkedHashMap<>();
        shape.put("name", nameToken.value());
        shape.put("constructor", constructor);
        shape.put("return_type", returnType);
        shape.put("parameters", params);
        shape.put("throws", throwsText);
        shape.put("modifiers", mods.modifiers());
        shape.put("annotations", stripped.annotations());
        return shape;
    }

    /** {@code _field_names(tokens)}. */
    static List<String> fieldNames(List<Token> tokens) {
        List<Token> clean = modifiers(stripAnnotations(tokens).rest()).rest();
        if (clean.isEmpty()) {
            return new ArrayList<>();
        }
        List<List<Token>> segments = new ArrayList<>();
        segments.add(new ArrayList<>());
        int paren = 0;
        int bracket = 0;
        int angle = 0;
        int brace = 0;
        for (Token token : clean) {
            String value = token.value();
            switch (value) {
                case "(" -> paren++;
                case ")" -> paren = Math.max(0, paren - 1);
                case "[" -> bracket++;
                case "]" -> bracket = Math.max(0, bracket - 1);
                case "<" -> angle++;
                case ">" -> {
                    if (angle != 0) {
                        angle--;
                    }
                }
                case "{" -> brace++;
                case "}" -> brace = Math.max(0, brace - 1);
                default -> { }
            }
            if (",".equals(value) && paren == 0 && bracket == 0 && angle == 0 && brace == 0) {
                segments.add(new ArrayList<>());
            } else {
                segments.get(segments.size() - 1).add(token);
            }
        }
        List<String> names = new ArrayList<>();
        for (List<Token> segment : segments) {
            int stop = segment.size();
            for (int i = 0; i < segment.size(); i++) {
                if ("=".equals(segment.get(i).value())) {
                    stop = i;
                    break;
                }
            }
            String last = null;
            for (int i = 0; i < stop; i++) {
                if (isIdentifier(segment.get(i))) {
                    last = segment.get(i).value();
                }
            }
            if (last != null) {
                names.add(last);
            }
        }
        return names;
    }

    /** {@code _calls_in_body(tokens, start_index, end_index, declared_name)}. */
    static List<Object> callsInBody(List<Token> tokens, int startIndex, int endIndex, String declaredName) {
        Map<String, Map<String, Object>> unique = new LinkedHashMap<>();
        for (int index = startIndex; index < Math.max(startIndex, endIndex - 1); index++) {
            Token token = tokens.get(index);
            if (!isIdentifier(token) || !"(".equals(tokens.get(index + 1).value())) {
                continue;
            }
            if (CONTROL_CALL_WORDS.contains(token.value()) || token.value().equals(declaredName)) {
                continue;
            }
            boolean constructor = index > 0 && "new".equals(tokens.get(index - 1).value());
            List<String> parts = new ArrayList<>();
            parts.add(token.value());
            int cursor = index - 1;
            while (cursor >= startIndex + 1 && ".".equals(tokens.get(cursor).value())
                    && isIdentifier(tokens.get(cursor - 1))) {
                parts.add(0, tokens.get(cursor - 1).value());
                cursor -= 2;
            }
            String name = String.join(".", parts);
            Map<String, Object> call = new LinkedHashMap<>();
            call.put("name", name);
            call.put("constructor", constructor);
            call.put("line", token.line());
            call.put("start", token.start());
            call.put("end", token.end());
            String key = name + "\u0000" + token.start() + "\u0000" + token.end();
            if (unique.containsKey(key)) {
                unique.put(key, call);
            } else {
                unique.put(key, call);
            }
        }
        return new ArrayList<>(unique.values());
    }
}
