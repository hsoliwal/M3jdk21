#!/usr/bin/env python3
# Copyright 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
"""Compile the source gate and exercise its real Java parser plus Python failure boundary."""
import ast
import os
import runpy
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "m3/runtime-integration"


def tool(name):
    return str(Path(os.environ["JAVA_HOME"]) / "bin" / name) if os.environ.get("JAVA_HOME") else name


class StringLayoutTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.scratch = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.scratch.cleanup)
        cls.classes = cls.scratch.name
        result = subprocess.run([
            tool("javac"), "--release", "21", "-Xlint:all", "-Werror", "-d", cls.classes,
            str(BASE / "src/main/java/M3StringLayout.java"),
            str(BASE / "src/test/java/M3StringLayoutTest.java"),
        ], capture_output=True, text=True, timeout=45)
        if result.returncode:
            raise AssertionError(result.stdout + result.stderr)
        tree = ast.parse((BASE / "check-m3string-invariants.py").read_text(encoding="utf-8"))
        function = next(n for n in tree.body if isinstance(n, ast.FunctionDef) and n.name == "check_m3string_layout")
        def fail(message):
            raise SystemExit(message)
        scope = dict(Path=Path, ROOT=ROOT, os=os, subprocess=subprocess, fail=fail)
        exec(compile(ast.Module(body=[function], type_ignores=[]), "layout-boundary", "exec"), scope)
        cls.boundary = staticmethod(scope["check_m3string_layout"])

    def test_parser_corpus_and_current_target(self):
        fixture = Path(os.environ.get("M3_STRING_FIXTURE", ROOT / "src/java.base/share/classes/java/lang/M3String.java"))
        result = subprocess.run([tool("java"), "-cp", self.classes, "M3StringLayoutTest", str(fixture)],
                                capture_output=True, text=True, timeout=45)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("M3_STRING_LAYOUT_TEST_OK accepted=55 refused=38", result.stdout)
        print(result.stdout.strip())

    def test_real_source_launcher_boundary(self):
        self.boundary()

    def test_subprocess_refusals(self):
        for error in [FileNotFoundError("no Java"), subprocess.TimeoutExpired("java", 45)]:
            with self.subTest(error=error), patch.object(subprocess, "run", side_effect=error):
                with self.assertRaises(SystemExit):
                    self.boundary()
        for code, output in [(1, ""), (0, ""), (0, "M3_STRING_LAYOUT_OK\nextra")]:
            with self.subTest(code=code, output=output), patch.object(subprocess, "run", return_value=
                    subprocess.CompletedProcess([], code, stdout=output, stderr="failure")):
                with self.assertRaises(SystemExit):
                    self.boundary()

    def test_input_io_refusals(self):
        missing = Path(self.classes) / "missing.java"
        invalid = Path(self.classes) / "invalid.java"
        invalid.write_bytes(b"\xff")
        huge = Path(self.classes) / "huge.java"
        huge.write_bytes(b" " * (4 * 1024 * 1024 + 1))
        for path in [missing, invalid, huge]:
            with self.subTest(path=path.name):
                result = subprocess.run([tool("java"), "-cp", self.classes, "M3StringLayout", str(path)],
                                        capture_output=True, text=True, timeout=45)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("M3_STRING_LAYOUT_FAIL", result.stderr)


    def check_owner_scope(self, source, overrides=None):
        # Execute the production parser call and retained-owner scan, not a copied predicate.
        tree = ast.parse((BASE / "check-m3string-invariants.py").read_text(encoding="utf-8"))
        layout = next(n for n in tree.body if isinstance(n, ast.FunctionDef)
                      and n.name == "check_m3string_layout")
        call = next(n for n in tree.body if isinstance(n, ast.Expr)
                    and isinstance(n.value, ast.Call) and isinstance(n.value.func, ast.Name)
                    and n.value.func.id == "check_m3string_layout")
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            target = root / "src/java.base/share/classes/java/lang/M3String.java"
            target.parent.mkdir(parents=True)
            target.write_text(source, encoding="utf-8")
            checker = root / "m3/runtime-integration/src/main/java/M3StringLayout.java"
            checker.parent.mkdir(parents=True)
            checker.write_bytes((BASE / "src/main/java/M3StringLayout.java").read_bytes())
            def fail(message):
                raise SystemExit(message)
            scope = dict(Path=Path, ROOT=root, os=os, subprocess=subprocess, fail=fail)
            for key, name in [("owner", "M3StringOwner"), ("atom", "M3StringAtom"),
                              ("tuple_", "M3StringTuple"), ("facts", "M3StringFacts")]:
                relative = Path("src/java.base/share/classes/java/lang") / (name + ".java")
                text = (ROOT / relative).read_text(encoding="utf-8")
                if key in (overrides or {}):
                    anchor, replacement = overrides[key]
                    self.assertIn(anchor, text)
                    text = replacement.join(text.rsplit(anchor, 1))
                (root / relative).write_text(text, encoding="utf-8")
            exec(compile(ast.Module(body=[layout, call], type_ignores=[]),
                         "production-owner-layout", "exec"), scope)

    def test_current_nested_snapshot_is_not_retained_string_payload(self):
        try:
            self.check_owner_scope((ROOT / "src/java.base/share/classes/java/lang/M3String.java").read_text())
        except SystemExit as error:
            self.fail(str(error))

    def test_nested_and_code_looking_arrays_are_not_direct_members(self):
        source = ('package java.lang; final class M3String {\n'
                  'private final M3StringOwner owner; private final long value;\n'
                  'static final class TokenSnapshot {\n final byte[] packedAscii;\n }\n'
                  'static final String CODE = """\n final char[] fake;\n """;\n'
                  'void inspect() { class Local {\n final int[] offsets;\n } }\n}')
        try:
            self.check_owner_scope(source)
        except SystemExit as error:
            self.fail(str(error))

    def test_direct_array_and_nonarray_fields_still_refuse(self):
        for field in ["private final byte[] payload;", "private final byte payload[];",
                      "private final Object payload;"]:
            source = ('package java.lang; final class M3String {\n'
                      'private final M3StringOwner owner; private final long value;\n' + field + '\n}')
            with self.subTest(field=field), self.assertRaisesRegex(SystemExit, "M3String layout check failed"):
                self.check_owner_scope(source)

    def test_other_owner_instance_array_refusals_are_preserved(self):
        source = ('package java.lang; final class M3String {\n'
                  'private final M3StringOwner owner; private final long value;\n}')
        for key in ["owner", "atom", "tuple_", "facts"]:
            with self.subTest(owner=key), self.assertRaisesRegex(SystemExit, "retains array field"):
                self.check_owner_scope(source, {key: ("}", "final byte[] payload = new byte[1]; }")})

    def test_segment_fields_cannot_hide_text_or_extra_arrays(self):
        source = (ROOT / "src/java.base/share/classes/java/lang/M3String.java").read_text()
        for replacement in ["final char[] ends;", "final int[] ends; final byte hidden[];",
                            "final int[] ends; static class Extra { int[][] payload; }",
                            "final int[] ends; final Object payload;"]:
            with self.subTest(replacement=replacement), self.assertRaisesRegex(SystemExit, "retains array"):
                self.check_owner_scope(source, {"tuple_": ("final int[] ends;", replacement)})

    def test_tuple_index_must_preserve_limit_and_fallback(self):
        source = (ROOT / "src/java.base/share/classes/java/lang/M3String.java").read_text()
        for change in [("SEGMENT_MAX_COUNT = 1024;", "SEGMENT_MAX_COUNT = 2048;"),
                       ("count == SEGMENT_MAX_COUNT", "count > SEGMENT_MAX_COUNT")]:
            with self.subTest(change=change), self.assertRaisesRegex(SystemExit, "tuple segment limit"):
                self.check_owner_scope(source, {"tuple_": change})

    def test_owner_scan_cannot_bypass_missing_compiler(self):
        with patch.object(subprocess, "run", side_effect=FileNotFoundError("no compiler")):
            with self.assertRaisesRegex(SystemExit, "compiler unavailable"):
                self.check_owner_scope("package java.lang; final class M3String {}")


class CodePointGeometryTest(unittest.TestCase):
    def test_bounded_count_and_offset_routes(self):
        gate = runpy.run_path(str(BASE / "check-m3string-codepoint-geometry.py"))
        check, source = gate["check_routes"], gate["string"]
        check(source)
        start = source.index("    public int codePointCount(")
        before, methods = source[:start], source[start:]
        fallback = "return StringUTF16.codePointCount(value, beginIndex, endIndex);"
        for old, new in [
            ("Objects.checkFromToIndex(beginIndex, endIndex, length());", ""),
            ("prepared.codePointCount == storage.length()", "prepared.codePointCount > 0"),
            ("storage.factsIfPrepared()", "storage.facts()"),
            ("M3StringCodePointPrecompute.prepare(storage)", "null"),
            ("geometry.codePointCount(beginIndex, endIndex)", "endIndex - beginIndex"),
            (fallback, "return storage.slice(beginIndex, endIndex).facts().codePointCount;"),
            (fallback, "// " + fallback + "\n        return 0;"),
            ("index <= storage.length()", "index < storage.length()"),
            ("geometry.offsetByCodePoints(index, codePointOffset)", "index"),
            ("Character.offsetByCodePoints(this, index, codePointOffset)", "index"),
        ]:
            with self.subTest(old=old, new=new):
                self.assertIn(old, methods)
                with self.assertRaisesRegex(SystemExit, "M3_CODEPOINT_GEOMETRY_FAIL"):
                    check(before + methods.replace(old, new, 1))


class StringLeafPathTest(unittest.TestCase):
    """Exercise the production structural checks; runtime behavior needs jtreg."""

    def check_paths(self, overrides=None):
        gate = (BASE / "check-m3string-invariants.py").read_text(encoding="utf-8")
        sections = []
        for begin, end in [("# Canonical composition", "# Encoding facts"),
                           ("# Byte/char projections", "# Position masks")]:
            sections.append(gate[gate.index(begin):gate.index(end)])
        def fail(message):
            raise SystemExit(message)
        scope = dict(fail=fail)
        for key, name in [("pool", "M3StringPool"), ("tuple_", "M3StringTuple"),
                          ("leaf_cursor", "M3StringLeafCursor"), ("m3", "M3String"),
                          ("owner", "M3StringOwner"), ("atom", "M3StringAtom")]:
            scope[key] = (ROOT / ("src/java.base/share/classes/java/lang/" + name + ".java")).read_text()
        scope.update(overrides or {})
        exec(compile("\n".join(sections), "production-leaf-path-checks", "exec"), scope)

    def test_current_shared_cursor_and_iterative_projection(self):
        self.check_paths()

    def test_checker_reads_the_existing_cursor_owner(self):
        tree = ast.parse((BASE / "check-m3string-invariants.py").read_text())
        binding = next((node for node in tree.body if isinstance(node, ast.Assign)
                        and any(isinstance(target, ast.Name) and target.id == "leaf_cursor"
                                for target in node.targets)), None)
        self.assertIsNotNone(binding)
        self.assertEqual(ast.unparse(binding.value),
                         "read('src/java.base/share/classes/java/lang/M3StringLeafCursor.java')")

    def test_exact_comparison_and_copy_guards_cannot_disappear(self):
        fragments = [
            "new M3StringLeafCursor(existing, null, true)",
            "new M3StringLeafCursor(left, right, true)",
            "candidateNext != requestedNext", "if (!candidateNext) return true;",
            "!sameLeaf(candidate.owner(), requested.owner())",
            "candidate.start() != requested.start()",
            "candidate.length() != requested.length()",
            "return left == right || M3StringImmediate.sameText(left, right);",
            "new M3StringLeafCursor(root, from, end - from, true)",
            "path.owner().getChars(path.start(), Math.addExact(path.start(), count),",
            "path.owner().getBytes(path.start(), Math.addExact(path.start(), count),",
            "target = Math.addExact(target, count);",
        ]
        self.refuse_each("pool", "M3StringPool", fragments)

    def test_cursor_coalescing_bounds_and_stack_guards_cannot_disappear(self):
        self.refuse_each("leaf_cursor", "M3StringLeafCursor", [
            "final class M3StringLeafCursor", "if (!coalesceAdjacent)",
            "rawOwner == owner && start + length == rawStart",
            "length = Math.addExact(length, rawLength);",
            "Objects.checkFromIndexSize(offset, count, owner.length);",
            "Math.multiplyExact(pendingOwners.length, 2)",
            "if (!(current instanceof M3StringTuple tuple))",
            "Math.addExact(tuple.right.start(), rightStart)",
            "Math.addExact(tuple.left.start(), leftStart)",
            "pendingOwners[top] = null;",
        ])

    def test_tuple_delegation_and_range_validation_cannot_disappear(self):
        self.refuse_each("tuple_", "M3StringTuple", [
            "Objects.checkFromToIndex(start, end, length);",
            "M3StringPool.copyCharsFromPath(this, start, end, destination, destinationStart);",
            "M3StringPool.copyBytesFromPath(",
            "this, start, end, destination, destinationStart, destinationCoder);",
        ])

    def refuse_each(self, key, name, fragments):
        source = (ROOT / ("src/java.base/share/classes/java/lang/" + name + ".java")).read_text()
        for fragment in fragments:
            with self.subTest(owner=name, fragment=fragment):
                self.assertIn(fragment, source)
                with self.assertRaises(SystemExit) as caught:
                    self.check_paths({key: source.replace(fragment, "/* removed guard */")})
                self.assertIn(fragment, str(caught.exception))


if __name__ == "__main__":
    unittest.main(verbosity=2)
