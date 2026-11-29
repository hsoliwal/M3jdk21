#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors

"""Unit tests of BuildSkia: the configured MSVC toolset, Windows SDK and GN script python, and GN link paths."""

import argparse
import importlib.util
import json
import os
import posixpath
import stat
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("BuildSkia", HERE / "BuildSkia.py")
BuildSkia = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(BuildSkia)

# The values JDK configure composed on a windows-x64 GitHub Actions runner
# (Visual Studio 2022 Enterprise, MSVC 14.44.35207, Windows SDK 10.0.26100.0).
# fixpath imports every Windows path containing spaces as its lower-case 8.3
# short form, so the SDK version directory appears only as an alias.
CL = ("/d/a/m3jdk21/m3jdk21/build/windows-x64/fixpath exec "
      "/c/progra~1/micros~2/2022/enterp~1/vc/tools/msvc/1444~1.352/bin/hostx64/x64/cl.exe")
MSVC_CFLAGS = ("-I/c/progra~1/micros~2/2022/enterp~1/vc/tools/msvc/1444~1.352/include "
               "-I/c/progra~1/micros~2/2022/enterp~1/vc/tools/msvc/1444~1.352/atlmfc/include "
               "-I/c/progra~1/micros~2/2022/enterp~1/vc/auxili~1/vs/include")
MSVC_LDFLAGS = ("-libpath:/c/progra~1/micros~2/2022/enterp~1/vc/tools/msvc/1444~1.352/atlmfc/lib/x64 "
                "-libpath:/c/progra~1/micros~2/2022/enterp~1/vc/tools/msvc/1444~1.352/lib/x64 "
                "-libpath:/c/progra~2/wi3cf2~1/netfxsdk/4.8/lib/um/x64")
SYSROOT_CFLAGS = (MSVC_CFLAGS + " "
                  "-I/c/progra~2/wi3cf2~1/10/include/100261~1.0/ucrt "
                  "-I/c/progra~2/wi3cf2~1/10/include/100261~1.0/um "
                  "-I/c/progra~2/wi3cf2~1/10/include/100261~1.0/shared "
                  "-I/c/progra~2/wi3cf2~1/10/include/100261~1.0/winrt "
                  "-I/c/progra~2/wi3cf2~1/10/include/100261~1.0/cppwinrt "
                  "-I/c/progra~2/wi3cf2~1/netfxsdk/4.8/include/um")
LDFLAGS = (MSVC_LDFLAGS + " "
           "-libpath:/c/progra~2/wi3cf2~1/10/lib/100261~1.0/ucrt/x64 "
           "-libpath:/c/progra~2/wi3cf2~1/10/lib/100261~1.0/um/x64 ")

VS = "/c/Program Files/Microsoft Visual Studio/2022/Enterprise"
MSVC = VS + "/VC/Tools/MSVC/14.44.35207"
KITS = "/c/Program Files (x86)/Windows Kits"
SDK = KITS + "/10"


class Refused(Exception):
    pass


class Parser:
    def error(self, message):
        raise Refused(message)


class Volume:
    """Case-insensitive NTFS-like directories with 8.3 aliases.

    A listing yields long names only; an alias opens the same entry."""

    def __init__(self, directories, aliases=None):
        self.children = {"/": []}
        self.aliases = {path: alias.casefold() for path, alias in (aliases or {}).items()}
        for directory in directories:
            parent = "/"
            for name in directory.strip("/").split("/"):
                path = posixpath.join(parent, name)
                if path not in self.children:
                    self.children[parent].append(name)
                    self.children[path] = []
                parent = path
        self.inodes = {path: number for number, path in enumerate(self.children, 1)}

    def lookup(self, path):
        current = "/"
        for name in path.split("/"):
            if not name:
                continue
            for child in self.children.get(current, ()):
                candidate = posixpath.join(current, child)
                if name.casefold() in (child.casefold(), self.aliases.get(candidate)):
                    current = candidate
                    break
            else:
                raise FileNotFoundError(path)
        return current

    def listdir(self, path):
        return list(self.children[self.lookup(path)])

    def stat(self, path):
        return os.stat_result((stat.S_IFDIR | 0o755, self.inodes[self.lookup(path)], 1, 1, 0, 0, 0, 0, 0, 0))

    def mounted(self):
        return mock.patch.multiple(os, listdir=self.listdir, stat=self.stat, lstat=self.stat)


def runner_volume(lib_version="10.0.26100.0", include_alias="100261~1.0", lib_alias="100261~1.0",
                  siblings=None):
    include = SDK + "/Include/10.0.26100.0"
    lib = SDK + "/Lib/" + lib_version
    directories = [MSVC + "/include", MSVC + "/atlmfc/include", MSVC + "/atlmfc/lib/x64",
                   MSVC + "/lib/x64", MSVC + "/bin/Hostx64/x64", VS + "/VC/Auxiliary/VS/include",
                   KITS + "/NETFXSDK/4.8/Include/um", KITS + "/NETFXSDK/4.8/Lib/um/x64"]
    directories += [include + "/" + name for name in ("ucrt", "um", "shared", "winrt", "cppwinrt")]
    directories += [lib + "/ucrt/x64", lib + "/um/x64"]
    aliases = {"/c/Program Files": "PROGRA~1", "/c/Program Files (x86)": "PROGRA~2",
               "/c/Program Files/Microsoft Visual Studio": "MICROS~2", VS: "ENTERP~1",
               MSVC: "1444~1.352", VS + "/VC/Auxiliary": "AUXILI~1", KITS: "WI3CF2~1",
               include: include_alias, lib: lib_alias}
    for path, alias in (siblings or {}).items():
        directories.append(path + "/ucrt")
        aliases[path] = alias
    return Volume(directories, aliases)


def select(sysroot_cflags=SYSROOT_CFLAGS, ldflags=LDFLAGS):
    args = argparse.Namespace(cc=CL, cxx=CL, cpu="x64", sysroot_cflags=sysroot_cflags, ldflags=ldflags)
    return BuildSkia.selected_msvc(args, Parser())


class SelectedMsvcTest(unittest.TestCase):

    def test_runner_flags_select_the_configured_toolset_and_sdk(self):
        with runner_volume().mounted():
            selected = select()
        self.assertEqual(selected, {
            "win_vc": "/c/progra~1/micros~2/2022/enterp~1/vc",
            "win_toolchain_version": "1444~1.352",
            "win_sdk": "/c/progra~2/wi3cf2~1/10",
            "win_sdk_version": "10.0.26100.0",
        })

    def test_unresolvable_alias_is_refused_not_guessed(self):
        with Volume([]).mounted(), self.assertRaisesRegex(Refused, "cannot identify the Windows SDK version"):
            select()

    def test_include_and_lib_aliases_of_one_version_may_differ(self):
        ldflags = LDFLAGS.replace("/lib/100261~1.0/", "/lib/100261~2.0/")
        with runner_volume(lib_alias="100261~2.0").mounted():
            selected = select(ldflags=ldflags)
        self.assertEqual((selected["win_sdk"], selected["win_sdk_version"]),
                         ("/c/progra~2/wi3cf2~1/10", "10.0.26100.0"))

    def test_one_alias_naming_two_versions_is_refused(self):
        # NTFS assigns 8.3 names per directory: Include/10.0.26100.0 and
        # Lib/10.0.26120.0 can both be 100261~1.0. Text alone cannot tell.
        with runner_volume(lib_version="10.0.26120.0").mounted():
            with self.assertRaisesRegex(Refused, "one unambiguous Windows SDK.*10.0.26100.0.*10.0.26120.0"):
                select()

    def test_sibling_sdk_versions_are_never_selected(self):
        siblings = {SDK + "/Include/10.0.22621.0": "100226~1.0",
                    SDK + "/Include/10.0.26300.0": "100263~1.0",
                    SDK + "/Include/10.0.26120.0": "100261~2.0"}
        with runner_volume(siblings=siblings).mounted():
            self.assertEqual(select()["win_sdk_version"], "10.0.26100.0")

    def test_one_root_in_different_spellings_is_one_sdk(self):
        ldflags = (MSVC_LDFLAGS + ' "-libpath:/C/Program Files (x86)/Windows Kits/10/Lib/10.0.26100.0/um/x64"'
                   " -libpath:/c/progra~2/wi3cf2~1/10//lib/100261~1.0/ucrt/x64")
        with runner_volume().mounted():
            selected = select(ldflags=ldflags)
        self.assertEqual((selected["win_sdk"], selected["win_sdk_version"]),
                         ("/c/progra~2/wi3cf2~1/10", "10.0.26100.0"))

    def test_two_sdk_versions_are_refused(self):
        with Volume([]).mounted(), self.assertRaisesRegex(Refused, "one unambiguous Windows SDK"):
            select(MSVC_CFLAGS + " -I/c/kits/10/Include/10.0.22621.0/ucrt",
                   MSVC_LDFLAGS + " -libpath:/c/kits/10/Lib/10.0.26100.0/um/x64")

    def test_two_sdk_roots_are_refused(self):
        with Volume([]).mounted(), self.assertRaisesRegex(Refused, "one unambiguous Windows SDK"):
            select(MSVC_CFLAGS + " -I/c/kits-a/10/Include/10.0.26100.0/ucrt",
                   MSVC_LDFLAGS + " -libpath:/c/kits-b/10/Lib/10.0.26100.0/um/x64")

    def test_missing_sdk_is_refused(self):
        with runner_volume().mounted(), self.assertRaisesRegex(Refused, "one unambiguous Windows SDK.*found none"):
            select(MSVC_CFLAGS, MSVC_LDFLAGS)

    def test_alias_matching_two_entries_is_refused_not_guessed(self):
        # Only a single identity match names the configured entry. If two
        # listed entries share its identity, neither is chosen.
        sibling = SDK + "/Include/10.0.26120.0"
        volume = runner_volume(siblings={sibling: "100261~2.0"})
        volume.inodes[sibling] = volume.inodes[SDK + "/Include/10.0.26100.0"]
        with volume.mounted():
            self.assertEqual(BuildSkia.configured_long_name("/c/progra~2/wi3cf2~1/10/include", "100261~1.0"),
                             "100261~1.0")
            with self.assertRaisesRegex(Refused, "cannot identify the Windows SDK version"):
                select()


class WriteLinkArgsTest(unittest.TestCase):
    """GN on Windows spells this build's outputs as "/" + the native output directory."""

    def link(self, gn_output, fixpath_base="fixpath", native_output="D:/a/m3jdk21/build/skia",
             gn_switches=(), env=None, refused=False):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory).resolve()
            prefix = gn_output if gn_output is not None else str(output)
            graph = {label: {"type": "static_library", "deps": [],
                             "outputs": [prefix + "/obj/" + label.rsplit(":", 1)[1] + ".lib"]}
                     for label in BuildSkia.TARGET_LABELS}
            graph["//:skia"]["lib_dirs"] = ["c:/progra~2/wi3cf2~1/10/Lib/10.0.26100.0/um/x64/"]
            graph["//:skia"]["libs"] = ["user32.lib"]

            def run(command, cwd, capture=False, env=None):
                if command[:3] == ["fixpath", "-m", "print"]:
                    self.assertEqual(command[3:], [str(output)])
                    return native_output + "\n"
                self.assertEqual(command[:len(gn_switches) + 2], ["gn", *gn_switches, "desc"])
                self.assertIs(env, expected_env)
                return json.dumps(graph)

            expected_env = env
            args = argparse.Namespace(gn="gn", fixpath_base=fixpath_base, os="win")
            with mock.patch.object(BuildSkia, "run", run):
                if refused:
                    # BuildSkia itself must refuse, before writing any link arguments.
                    with self.assertRaises(ValueError):
                        BuildSkia.write_link_args(args, Path(directory) / "skia", output, gn_switches, env)
                    self.assertFalse((output / "skia-native-libs.rsp").exists())
                    return None
                archives = BuildSkia.write_link_args(args, Path(directory) / "skia", output, gn_switches, env)
            return ([archive.relative_to(output).as_posix() for archive in archives],
                    (output / "skia-system-libs.rsp").read_text())

    def expected_archives(self):
        return sorted("obj/" + label.rsplit(":", 1)[1] + ".lib" for label in BuildSkia.TARGET_LABELS)

    def test_windows_gn_outputs_map_to_the_build_output(self):
        archives, system = self.link("/d:/a/m3jdk21/build/skia")
        self.assertEqual(sorted(archives), self.expected_archives())
        self.assertEqual(system, '"/LIBPATH:c:/progra~2/wi3cf2~1/10/Lib/10.0.26100.0/um/x64/"\n"user32.lib"\n')

    def test_outputs_outside_the_build_output_are_refused(self):
        self.link("/d:/a/m3jdk21/build/elsewhere", refused=True)

    def test_hosts_without_fixpath_keep_gn_paths(self):
        archives, _ = self.link(None, fixpath_base="")
        self.assertEqual(sorted(archives), self.expected_archives())

    def test_gn_desc_runs_with_the_configured_script_python(self):
        switches = ["--script-executable=/c/hostedtoolcache/windows/python/3.11.9/x64/python.exe"]
        archives, _ = self.link("/d:/a/m3jdk21/build/skia", gn_switches=switches, env={"PATH": "launcher"})
        self.assertEqual(sorted(archives), self.expected_archives())


class ScriptPythonTest(unittest.TestCase):
    """GN and Ninja on a Windows host run Skia's scripts with the configured native python3."""

    NATIVE = "/c/hostedtoolcache/windows/python/3.11.9/x64/python.exe"

    def script_python(self, gn_script_python, fixpath_base):
        calls = []

        def run(command, cwd, capture=False, env=None):
            calls.append(command)
            self.assertEqual(command, ["fixpath", "-m", "print", self.NATIVE])
            return "c:/hostedtoolcache/windows/python/3.11.9/x64/python.exe\n"

        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory).resolve()
            args = argparse.Namespace(gn_script_python=gn_script_python, fixpath_base=fixpath_base)
            with mock.patch.object(BuildSkia, "run", run):
                switches, env = BuildSkia.script_python(args, Parser(), Path(directory) / "skia", output)
            launcher = output / "script-python" / "python3.bat"
            content = launcher.read_text() if launcher.exists() else None
            return switches, env, content, str(launcher.parent), calls

    def test_windows_host_uses_the_configured_native_python(self):
        switches, env, launcher, directory, calls = self.script_python(self.NATIVE, "fixpath")
        # fixpath converts the "--script-executable=" operand like any other option path.
        self.assertEqual(switches, ["--script-executable=" + self.NATIVE])
        # The MSVC toolchain's literal "cmd.exe /c python3 cp.py" resolves to the launcher.
        self.assertEqual(launcher, '@"c:\\hostedtoolcache\\windows\\python\\3.11.9\\x64\\python.exe" %*\n')
        self.assertEqual(env["PATH"].split(os.pathsep)[0], directory)
        self.assertEqual(len(calls), 1)

    def test_windows_host_without_native_python_is_refused(self):
        with self.assertRaisesRegex(Refused, "native Windows python3"):
            self.script_python("", "fixpath")

    def test_other_hosts_are_unchanged(self):
        switches, env, launcher, _, calls = self.script_python("", "")
        self.assertEqual((switches, env, launcher, calls), ([], None, None, []))


class MainTest(unittest.TestCase):
    """main() runs every GN and Ninja step of a Windows host with the configured script python."""

    PYTHON = "/c/hostedtoolcache/windows/python/3.11.9/x64/python.exe"
    REQUIRED = (".gn", "BUILD.gn", "DEPS", "include/core/SkCanvas.h",
                "third_party/externals/icu/source/common/unicode/utypes.h",
                "third_party/externals/brotli/c/include/brotli/decode.h")

    def test_windows_gn_and_ninja_steps_use_the_script_python(self):
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "skia"
            for required in self.REQUIRED:
                (source / required).parent.mkdir(parents=True, exist_ok=True)
                (source / required).write_text("")
            output = (Path(directory) / "out").resolve()

            # fixpath's native spelling of the output directory, and GN's
            # "/" + that spelling for outputs, independent of the test host.
            native_output = "D:/a/out"

            def native(path):
                return path.replace("\\", "/")

            graph = {label: {"type": "static_library", "deps": [],
                             "outputs": ["/" + native_output + "/obj/" + label.rsplit(":", 1)[1] + ".lib"]}
                     for label in BuildSkia.TARGET_LABELS}
            calls = []

            def run(command, cwd, capture=False, env=None):
                calls.append((command, env))
                if command[:3] == ["fixpath", "-m", "print"]:
                    return (native_output if command[3:] == [str(output)] else native(command[3])) + "\n"
                if command == ["gn", "--version"]:
                    return "2175 (b2afae122eeb)\n"
                if command[0] == "gn" and "desc" in command:
                    return json.dumps(graph)
                if command[0] == "ninja" and "-t" in command:
                    return "cl -DSK_GANESH -DSK_SHAPER_HARFBUZZ_AVAILABLE -c a.cpp\n"
                if command[0] == "ninja":
                    for label in BuildSkia.TARGET_LABELS:
                        archive = output / "obj" / (label.rsplit(":", 1)[1] + ".lib")
                        archive.parent.mkdir(parents=True, exist_ok=True)
                        archive.write_bytes(b"archive")
                return None

            cl = "fixpath exec C:/vs/VC/Tools/MSVC/14.44.35207/bin/Hostx64/x64/cl.exe"
            argv = ["BuildSkia.py", "--source", str(source), "--output", str(output),
                    "--gn", "gn", "--ninja", "ninja", "--fixpath-base", "fixpath",
                    "--gn-script-python", self.PYTHON, "--cc", cl, "--cxx", cl,
                    "--toolchain", "microsoft", "--os", "win", "--cpu", "x64",
                    "--sysroot-cflags=-IC:/kits/10/Include/10.0.26100.0/ucrt",
                    "--ldflags=-libpath:C:/kits/10/Lib/10.0.26100.0/um/x64"]
            with mock.patch.object(BuildSkia, "run", run), mock.patch.object(sys, "argv", argv):
                BuildSkia.main()

            switch = "--script-executable=" + self.PYTHON
            launcher = str(output / "script-python")
            steps = {"gn gen": [c for c in calls if c[0][0] == "gn" and "gen" in c[0]],
                     "gn desc": [c for c in calls if c[0][0] == "gn" and "desc" in c[0]],
                     "ninja commands": [c for c in calls if c[0][0] == "ninja" and "-t" in c[0]],
                     "ninja build": [c for c in calls if c[0][0] == "ninja" and "-j" in c[0]]}
            for name, matched in steps.items():
                with self.subTest(step=name):
                    self.assertEqual(len(matched), 1)
                    command, env = matched[0]
                    if command[0] == "gn":
                        self.assertEqual(command[:2], ["gn", switch])
                    self.assertIsNotNone(env)
                    self.assertEqual(env["PATH"].split(os.pathsep)[0], launcher)
            self.assertTrue((output / "skia-archives.stamp").is_file())


if __name__ == "__main__":
    unittest.main()
