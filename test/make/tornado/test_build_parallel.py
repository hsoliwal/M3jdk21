#!/usr/bin/env python3
# Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
# DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
#
# This code is free software; you can redistribute it and/or modify it
# under the terms of the GNU General Public License version 2 only, as
# published by the Free Software Foundation. Oracle designates this
# particular file as subject to the "Classpath" exception as provided
# by Oracle in the LICENSE file that accompanied this code.
#
# This code is distributed in the hope that it will be useful, but WITHOUT
# ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
# FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
# version 2 for more details (a copy is included in the LICENSE file that
# accompanied this code).

"""Exercise optional-backend selection and the generated launcher contract.

Run this file directly, or use unittest discovery. M3_TORNADO_BUILD_SCRIPT
selects an exact candidate or published builder without changing that source.
The POSIX launcher test records actual argv; it does not execute a JVM or GPU.
Windows command generation is checked separately from native Windows execution.
"""

import copy
import errno
import hashlib
import importlib.util
import inspect
import itertools
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest import mock


BUILD_SCRIPT = Path(os.environ.get(
    "M3_TORNADO_BUILD_SCRIPT",
    str(Path(__file__).resolve().parents[3] / "make/tornado/build_parallel.py"),
)).resolve()
if not BUILD_SCRIPT.is_file():
    raise FileNotFoundError("Tornado image builder is missing: " + str(BUILD_SCRIPT))
SPEC = importlib.util.spec_from_file_location("m3_tornado_builder_under_test", BUILD_SCRIPT)
BUILDER = importlib.util.module_from_spec(SPEC)
PREVIOUS_BYTECODE_SETTING = sys.dont_write_bytecode
try:
    # Importing an audited preimage must not create __pycache__ beside it.
    sys.dont_write_bytecode = True
    SPEC.loader.exec_module(BUILDER)
finally:
    sys.dont_write_bytecode = PREVIOUS_BYTECODE_SETTING


# Independent, explicit expectations for the existing source module closure.
COMMON_MODULES = frozenset({
    "tornado.api", "tornado.runtime", "tornado.drivers.common",
    "tornado.tc.check", "tornado.tc.codegen", "tornado.tc.debug",
    "tornado.tc.frontend", "tornado.tc.ir", "tornado.tc.lower",
    "tornado.tc.opt", "tornado.tc.runtime", "tornado.tc.selftest",
    "tornado.tc.tornado",
})
DRIVER_MODULES = {
    "opencl": "tornado.drivers.opencl",
    "cuda": "tornado.drivers.cuda",
    "metal": "tornado.drivers.metal",
}
BACKEND_CASES = (
    ("opencl",),
    ("cuda",),
    ("metal",),
    ("opencl", "cuda"),
    ("opencl", "metal"),
    ("cuda", "metal"),
    ("opencl", "cuda", "metal"),
)
FIXED_FLAGS = (
    "--enable-preview",
    "--add-exports=java.base/jdk.internal.vm.parallel=jdk.m3.tornado,m3.parallel.bulk.provider",
    "-Dtornado.recover.bailout=false",
    "-Dtornado.virtual.device=false",
)


def expected_flags(backends):
    """Describe the public launcher inputs without invoking production helpers."""
    driver_names = ",".join(DRIVER_MODULES[name] for name in backends)
    return FIXED_FLAGS + (
        "--add-modules=jdk.m3.tornado,tornado.runtime," + driver_names,
        "--enable-native-access=jdk.m3.tornado,tornado.api,tornado.runtime,"
        "tornado.drivers.common," + driver_names,
        "-Dtornado.enabled.backends=" + ",".join(backends),
    )


def verified_fixture():
    """Use complete source-lock row shapes and deliberately non-normalized bytes."""
    rows = {}

    def add(path, kind, module, relative, data):
        entry = {"path": path, "kind": kind, "module": module,
                 "relative": relative, "sha256": hashlib.sha256(data).hexdigest()}
        rows[path] = (entry, data)

    add("LICENSE_APACHE2", "legal", None, "LICENSE_APACHE2", b"license\r\n")
    add("THIRD_PARTY_NOTICES", "legal", None, "THIRD_PARTY_NOTICES", b"notices\n")
    add("tornado-api/src/main/java/module-info.java", "java", "tornado.api",
        "module-info.java", b"module tornado.api {}\r\n")
    add("tornado-runtime/src/main/resources/runtime.properties", "resource", "tornado.runtime",
        "runtime.properties", b"value=na\xc3\xafve\r\n")
    for name, module in DRIVER_MODULES.items():
        root = "tornado-drivers/" + name + "/src/main/"
        add(root + "java/module-info.java", "java", module, "module-info.java",
            ("module " + module + " {}\r\n").encode("utf-8"))
        resource = "META-INF/services/uk.ac.manchester.tornado.runtime.TornadoBackendProvider"
        add(root + "resources/" + resource, "resource", module, resource,
            name.encode("ascii") + b"\x00\xff\r\n")
    return rows


class BackendSelectionTest(unittest.TestCase):
    def feature(self, name):
        value = getattr(BUILDER, name, None)
        self.assertTrue(callable(value), "selectable backend feature missing: " + name)
        return value

    def launcher(self):
        function = self.feature("create_launcher")
        self.assertIn("backends", inspect.signature(function).parameters,
                      "selectable backend feature missing: create_launcher(backends)")
        return function

    def test_all_subsets_and_permutations_are_canonical(self):
        parse = self.feature("parse_backends")
        for expected in BACKEND_CASES:
            for permutation in itertools.permutations(expected):
                supplied = ",".join(permutation)
                with self.subTest(supplied=supplied):
                    actual = parse(supplied)
                    self.assertIsInstance(actual, tuple)
                    self.assertEqual(expected, actual)

    def test_member_whitespace_does_not_change_backend_identity(self):
        parse = self.feature("parse_backends")
        for supplied, expected in (
            ("  opencl\t", ("opencl",)),
            (" metal , \tcuda ", ("cuda", "metal")),
            ("\nmetal\t, cuda , opencl\n", ("opencl", "cuda", "metal")),
        ):
            with self.subTest(supplied=supplied):
                self.assertEqual(expected, parse(supplied))

    def test_empty_duplicate_unknown_and_nonstring_inputs_refuse(self):
        parse = self.feature("parse_backends")
        invalid = (
            None, False, 0, 1.5, b"opencl", [], ["opencl"], ("opencl",), {"opencl": True},
            "", " \t\n", ",", "opencl,", ",opencl", "opencl,,cuda", "opencl, ,cuda",
            "opencl,opencl", " cuda , cuda ", "opencl,metal,opencl",
            "cpu", "spirv", "OpenCL", "opencl,gpu", "opencl;cuda", "opencl\ncuda",
            "opencl --enable-preview", "opencl\x00", "cuda/metal",
        )
        for supplied in invalid:
            with self.subTest(supplied=supplied):
                with self.assertRaises(BUILDER.BuildError):
                    parse(supplied)

    def test_selected_modules_preserve_13_common_modules_and_only_selected_drivers(self):
        select = self.feature("selected_fork_modules")
        for backends in BACKEND_CASES:
            with self.subTest(backends=backends):
                expected = COMMON_MODULES | {DRIVER_MODULES[name] for name in backends}
                actual = select(backends)
                self.assertIsInstance(actual, frozenset)
                self.assertEqual(expected, actual)
                self.assertEqual(13 + len(backends), len(actual))

    def test_file_projection_preserves_bytes_and_excludes_unselected_driver_resources(self):
        project = self.feature("select_fork_files")
        verified = verified_fixture()
        unchanged = copy.deepcopy(verified)
        common_paths = {
            "LICENSE_APACHE2", "THIRD_PARTY_NOTICES",
            "tornado-api/src/main/java/module-info.java",
            "tornado-runtime/src/main/resources/runtime.properties",
        }
        for backends in BACKEND_CASES:
            with self.subTest(backends=backends):
                selected = COMMON_MODULES | {DRIVER_MODULES[name] for name in backends}
                actual = project(verified, frozenset(selected))
                expected_paths = set(common_paths)
                for name in backends:
                    root = "tornado-drivers/" + name + "/src/main/"
                    expected_paths.add(root + "java/module-info.java")
                    expected_paths.add(root + "resources/META-INF/services/"
                                       "uk.ac.manchester.tornado.runtime.TornadoBackendProvider")
                self.assertEqual(expected_paths, set(actual))
                for path in expected_paths:
                    self.assertEqual(unchanged[path], actual[path], path)
                self.assertEqual(unchanged, verified, "selection mutated verified source custody")

    def test_flags_resolve_and_enable_native_access_only_for_selected_drivers(self):
        flags = self.feature("launcher_flags")
        for backends in BACKEND_CASES:
            with self.subTest(backends=backends):
                self.assertCountEqual(expected_flags(backends), tuple(flags(backends)))

    def test_existing_build_and_launcher_defaults_remain_opencl(self):
        build_parameters = inspect.signature(self.feature("build")).parameters
        self.assertIn("backends", build_parameters,
                      "selectable backend feature missing: build(backends='opencl')")
        self.assertEqual("opencl", build_parameters["backends"].default)
        launcher_parameters = inspect.signature(self.launcher()).parameters
        self.assertEqual(("opencl",), launcher_parameters["backends"].default)

    def test_base_sdk_refuses_unselected_driver_jmods(self):
        verify = self.feature("verify_base_backend_selection")
        with tempfile.TemporaryDirectory(prefix="m3-tornado-base-") as temporary:
            jdk = Path(temporary)
            (jdk / "jmods").mkdir()
            selected = COMMON_MODULES | {"tornado.drivers.opencl"}
            verify(jdk, selected)
            (jdk / "jmods/tornado.drivers.opencl.jmod").write_bytes(b"selected")
            verify(jdk, selected)
            hidden = jdk / "jmods/tornado.drivers.cuda.jmod"
            hidden.write_bytes(b"unselected")
            with self.assertRaisesRegex(BUILDER.BuildError, "unselected.*tornado.drivers.cuda"):
                verify(jdk, selected)

    def test_base_sdk_refuses_unselected_dangling_driver_links(self):
        verify = self.feature("verify_base_backend_selection")
        with tempfile.TemporaryDirectory(prefix="m3-tornado-base-link-") as temporary:
            jdk = Path(temporary)
            (jdk / "jmods").mkdir()
            selected = COMMON_MODULES | {"tornado.drivers.opencl"}
            hidden = jdk / "jmods/tornado.drivers.cuda.jmod"
            try:
                hidden.symlink_to(jdk / "missing.jmod")
            except NotImplementedError as error:
                self.skipTest("host cannot create symlinks: " + str(error))
            except OSError as error:
                if (error.errno in (errno.EACCES, errno.EPERM, errno.ENOSYS, errno.EOPNOTSUPP)
                        or getattr(error, "winerror", None) == 1314):
                    self.skipTest("host cannot create symlinks: " + str(error))
                raise
            with self.assertRaisesRegex(BUILDER.BuildError, "unselected.*tornado.drivers.cuda"):
                verify(jdk, selected)

    def test_linked_backend_inventory_is_exact_even_with_all_required_modules(self):
        verify = self.feature("verify_installed_backends")
        for backends in BACKEND_CASES:
            selected = COMMON_MODULES | {DRIVER_MODULES[name] for name in backends}
            installed = selected | {"java.base", "m3.parallel", "jdk.m3.tornado"}
            verify(installed, selected)
            for driver in DRIVER_MODULES.values():
                if driver not in selected:
                    with self.assertRaises(BUILDER.BuildError):
                        verify(installed | {driver}, selected)
            for name in backends:
                with self.assertRaises(BUILDER.BuildError):
                    verify(installed - {DRIVER_MODULES[name]}, selected)

    @unittest.skipUnless(os.name == "posix", "POSIX launcher execution requires a POSIX host")
    def test_default_posix_launcher_preserves_quoted_user_arguments(self):
        create = self.launcher()
        with tempfile.TemporaryDirectory(prefix="m3-tornado-launcher-") as temporary:
            image = self.image_with_argument_recorder(Path(temporary))
            create(image)
            actual, supplied = self.capture_arguments(image)
            self.assertCountEqual(expected_flags(("opencl",)), actual[:-len(supplied)])
            self.assertEqual(supplied, actual[-len(supplied):])

    @unittest.skipUnless(os.name == "posix", "POSIX launcher execution requires a POSIX host")
    def test_selected_posix_launchers_leave_caller_property_overrides_last(self):
        create = self.launcher()
        for backends in BACKEND_CASES:
            with self.subTest(backends=backends):
                with tempfile.TemporaryDirectory(prefix="m3-tornado-launcher-") as temporary:
                    image = self.image_with_argument_recorder(Path(temporary))
                    create(image, backends)
                    actual, supplied = self.capture_arguments(image)
                    defaults = actual[:-len(supplied)]
                    self.assertCountEqual(expected_flags(backends), defaults)
                    self.assertEqual(supplied, actual[-len(supplied):])
                    backend_properties = [arg for arg in actual
                                          if arg.startswith("-Dtornado.enabled.backends=")]
                    self.assertEqual([
                        "-Dtornado.enabled.backends=" + ",".join(backends),
                        "-Dtornado.enabled.backends=cuda",
                    ], backend_properties)

    def test_windows_command_generation_keeps_quoted_executable_and_final_percent_star(self):
        create = self.launcher()
        for backends in BACKEND_CASES:
            with self.subTest(backends=backends):
                with tempfile.TemporaryDirectory(prefix="m3-tornado-cmd-") as temporary:
                    image = Path(temporary) / "image with spaces"
                    (image / "bin").mkdir(parents=True)
                    # Replace only the builder's platform view, not pathlib's global os module.
                    with mock.patch.object(BUILDER, "os", SimpleNamespace(name="nt")):
                        create(image, backends)
                    data = (image / "bin/m3-parallel.cmd").read_bytes()
                    self.assertNotIn(b"\n", data.replace(b"\r\n", b""), "lone LF in CMD output")
                    lines = data.decode("utf-8").splitlines()
                    self.assertEqual("@echo off", lines[0])
                    command = lines[-1]
                    prefix, suffix = '"%~dp0java.exe" ', " %*"
                    self.assertTrue(command.startswith(prefix), "unquoted image-local Java executable")
                    self.assertTrue(command.endswith(suffix), "caller arguments are not forwarded last")
                    self.assertEqual(1, command.count("%*"))
                    self.assertCountEqual(expected_flags(backends),
                                          command[len(prefix):-len(suffix)].split())

    @staticmethod
    def image_with_argument_recorder(temporary):
        image = temporary / 'image with spaces $value [literal] "quotes"'
        (image / "bin").mkdir(parents=True)
        java = image / "bin/java"
        java.write_text("#!/usr/bin/env python3\nimport json, sys\n"
                        "print(json.dumps(sys.argv[1:]))\n", encoding="utf-8")
        java.chmod(0o755)
        return image

    def capture_arguments(self, image):
        supplied = [
            "-Dtornado.enabled.backends=cuda", "-cp", "classes with spaces:other",
            "Main", "", " leading and trailing ", "single'and\"double",
            "$HOME;$(printf should-not-run)", "*.class", "line one\nline two",
        ]
        launcher = image / "bin/m3-parallel"
        self.assertTrue(os.access(launcher, os.X_OK), "POSIX launcher is not executable")
        process = subprocess.run([str(launcher), *supplied], capture_output=True,
                                 text=True, encoding="utf-8", check=False,
                                 cwd=image.parent, timeout=15)
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertEqual("", process.stderr)
        return json.loads(process.stdout), supplied


if __name__ == "__main__":
    unittest.main()
