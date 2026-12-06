#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
"""Read-only current receiver custody; recipe/runtime qualification remains separate."""
from __future__ import annotations

import hashlib
from pathlib import Path, PurePosixPath
import re

ROOT = Path(__file__).resolve().parents[2]
BASE_MANIFEST = "m3/compatibility/m3-object-adapter-progress-20261017.tsv"
NEXT_MANIFEST = "m3/compatibility/m3-default-template-source-seal.tsv"
BASE_MANIFEST_SHA256 = "2f581a791adc7ecf7f217a6276f0da8af424c1e3e49385ca6ae44704d3319c82"
NEXT_MANIFEST_SHA256 = "c431bf732eb91a289b4bcd0b886db71d43da7d7bb17074cd6116db6b37e73ad6"
DOCS_MANIFEST = "m3/compatibility/m3-progress-doclint-20261018.tsv"
DOCS_MANIFEST_SHA256 = "7246c16a0e8ec742eba98dac97e24b7fc3947250ad5d2a22f72ac32dcddf0219"
FUNCTIONAL_MANIFEST = "m3/compatibility/m3-functional-progress-doclint-20261018.tsv"
FUNCTIONAL_MANIFEST_SHA256 = "3b62981be6a617b903c559cc31904eca2bffb2b200380f1be57e07a8f634d969"
SCOPE_MANIFEST = "m3/compatibility/m3-progress-scope-lint-20261018.tsv"
SCOPE_MANIFEST_SHA256 = "1a45edfa747a03b3491063648a455083633e7de836e4c46241de104d689eebee"
SCOPED = frozenset((
    "src/java.base/share/classes/java/util/concurrent/ProgressMonitors.java",
    "src/java.base/share/classes/java/util/function/Consumer.java",
    "src/java.base/share/classes/java/util/function/Function.java",
    "src/java.base/share/classes/java/util/function/Supplier.java",
))
FUNCTIONAL = frozenset((
    "src/java.base/share/classes/java/util/function/Consumer.java",
    "src/java.base/share/classes/java/util/function/Function.java",
    "src/java.base/share/classes/java/util/function/Supplier.java",
))
DOCUMENTED = frozenset((
    "src/java.base/share/classes/java/lang/Runnable.java",
    "src/java.base/share/classes/java/util/concurrent/Callable.java",
    "src/java.base/share/classes/java/util/concurrent/Executor.java",
    "src/java.base/share/classes/java/util/concurrent/ExecutorService.java",
    "src/java.base/share/classes/java/util/concurrent/MonitoredCallable.java",
    "src/java.base/share/classes/java/util/concurrent/MonitoredRunnable.java",
    "src/java.base/share/classes/java/util/concurrent/ProgressMonitor.java",
    "src/java.base/share/classes/java/util/concurrent/ProgressMonitors.java",
))
REPLACED = frozenset((
    "src/java.base/share/classes/java/util/concurrent/Callable.java",
    "src/java.base/share/classes/java/util/concurrent/ProgressMonitors.java",
))
ADDED = frozenset((
    "src/java.base/share/classes/java/util/concurrent/MonitoredCallable.java",
    "src/java.base/share/classes/java/util/concurrent/MonitoredRunnable.java",
    "test/jdk/java/lang/Object/M3MonitoredTemplateTest.java",
))


# Explicit source-only successor for the cohort at this product commit.  These
# identities do not assert compatibility of intervening source changes or admit
# a JDK image.  The historical manifests and their transitions remain immutable.
CURRENT_SOURCE_COMMIT = "adc1729d8eba920894628d98af92ac42714b0037"
CURRENT_TRANSITIONS = {
    "src/java.base/share/classes/java/lang/Object.java": (
        "829fb37093cf3e8d11b3c1e3d42f898f0c86f3b697e7a66cefe09934be3bb259",
        "c84e1bd6d5dd9833d440c3688cd1ea814b7312addd0832db0fce821ef15151d9"),
    "src/java.base/share/classes/java/lang/Runnable.java": (
        "b549cf18db454b6cff5d4a8181b54fdae1e26659ecc2d7f205e4d2ea6da9f93a",
        "ab21eb04c059bce292608df3ef3af711ca2f2a8fe5b0d255ed33f231e1bc311f"),
    "src/java.base/share/classes/java/util/concurrent/Callable.java": (
        "6b1ecf702a9e59b171efcaa28dd18fb72265d2bedbfeb2b8bc9d831a74d4892f",
        "a34d20afd039c6d47674f90a585eed8a4b0c6f59ef6c7222a308bc851450afd3"),
    "src/java.base/share/classes/java/util/concurrent/Executor.java": (
        "e887630e8a6fe2cb3b24f890fe02118abb06b9a340f8d79f47344840b9b2b6aa",
        "c2c83239aa6e52b808d2d3653b2cddd5af5108cef429fb3eef4d6738dd4acae5"),
    "src/java.base/share/classes/java/util/concurrent/ExecutorService.java": (
        "9196858f2b800cc32671801563da29b14f881bbf37477419664aa6abd795ce2d",
        "03a8645b9fe711e9a750a2577f1cb1d1e68905d25f9af75ad2a65ebc764a681a"),
    "src/java.base/share/classes/java/util/concurrent/ProgressMonitor.java": (
        "368f6b70ca1639ed193c477d1523a1707cf9ec65d056275552e8ca42f500ae93",
        "1b628d6ec49ad498baf1a0c33e0bea35d5604de9b764b6463108ee7a1ac0403f"),
    "src/java.base/share/classes/java/util/concurrent/ProgressMonitors.java": (
        "48b06f44b71fd22a2bafc4e8a99d7542d280830043d929ce1d26ae338f3b4efc",
        "03099153813f9279dd0e5689fcd1bbdb49e62eba01f771e6d2ff3044a2ebaf08"),
    "src/java.base/share/classes/java/util/function/Consumer.java": (
        "52773610a8cd4d4e0808c2895e504b09ce9c0c05a0273e81cc533bad19ab6226",
        "5056225b2bdc5c1d5b59e3cd962abac689c3cc092110d33ad496482d02072877"),
    "src/java.base/share/classes/java/util/function/Function.java": (
        "73877c7a547bb812a6901cae0af4866645de978b867e055204cd53f6dffb6476",
        "d39d9865005719adf184b347969dd4ca95fc23891a102e5aaefa2787b671c57f"),
    "src/java.base/share/classes/java/util/function/Supplier.java": (
        "84170e0863237433f20c3fdc4617eea990731fa7a1e5b0aeaf6b03f89e55c096",
        "0dc247775eb34776cdbaa8b4266fbc9a7192b2fb383785c67773681ee3442cab"),
    "test/jdk/java/lang/Object/M3AdapterProgress.java": (
        "8bd6da7debf43c81e55b55dd6399404027f098e96be96c46afc0a7969a9453b5",
        "b1d81bb8cd437e49679efd719aa5c5f14d39f38a4dd06854e721700eb7ed4c1d"),
}
CURRENT_ADDITIONS = {
    "src/java.base/share/classes/java/util/concurrent/ProgressJob.java": (
        "ABSENT", "acd1a06bb16514789978799d4a1c684f3ec03359f040e2eb59920b5c240a8e94"),
}
CURRENT_REPLACED = frozenset(CURRENT_TRANSITIONS)
CURRENT_ADDED = frozenset(CURRENT_ADDITIONS)
CURRENT_UNCHANGED = frozenset((
    "src/java.base/share/classes/java/util/concurrent/MonitoredCallable.java",
    "src/java.base/share/classes/java/util/concurrent/MonitoredRunnable.java",
    "test/jdk/java/lang/Object/M3MonitoredTemplateTest.java",
))


def contained_file(root: Path, relative: str) -> Path:
    """Admit a regular file beneath the caller's receiving root, without symlinks."""
    part = PurePosixPath(relative)
    if (not relative or str(part) != relative or part.is_absolute()
            or ".." in part.parts or ".git" in part.parts or "\\" in relative
            or any(c in relative for c in "\t\r\n\0")):
        raise RuntimeError("unsafe receiver path: " + repr(relative))
    root = root.absolute()
    if root.is_symlink() or not root.is_dir():
        raise RuntimeError("receiver root must be a real directory")
    path = root.joinpath(*part.parts)
    cursor = path
    while cursor != root:
        if cursor.is_symlink():
            raise RuntimeError("symlink receiver: " + relative)
        cursor = cursor.parent
    if not path.is_file() or not path.resolve().is_relative_to(root.resolve()):
        raise RuntimeError("missing or non-regular receiver: " + relative)
    return path


def read_manifest(root: Path, relative: str, expected: str, count: int):
    """Keep each historical manifest byte-exact before interpreting its source transitions."""
    data = contained_file(root, relative).read_bytes()
    if hashlib.sha256(data).hexdigest() != expected:
        raise RuntimeError("historical manifest custody drift: " + relative)
    rows = {}
    for line in data.decode("utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        cells = line.split("\t")
        if len(cells) != 4:
            raise RuntimeError("invalid manifest row: " + relative)
        path, before, after, template = cells
        part = PurePosixPath(path)
        if (not path.startswith(("src/java.base/share/classes/", "test/jdk/"))
                or str(part) != path or ".." in part.parts or "\\" in path
                or path in rows or not re.fullmatch(r"[0-9a-f]{64}", after)
                or (before != "ABSENT" and not re.fullmatch(r"[0-9a-f]{64}", before))
                or not template or PurePosixPath(template).name != template):
            raise RuntimeError("invalid or duplicate manifest target: " + path)
        rows[path] = (before, after, template)
    if len(rows) != count:
        raise RuntimeError("manifest coverage differs: " + relative)
    return rows


def compose_targets(original, successor):
    """Compose the one published successor; never admit arbitrary old/new mixtures."""
    if len(original) != 11 or set(successor) != REPLACED | ADDED:
        raise RuntimeError("unexpected receiver successor closure")
    if set(original) & set(successor) != REPLACED or set(original) & ADDED:
        raise RuntimeError("unexpected receiver overlap")
    current = {path: row[1] for path, row in original.items()}
    for path in sorted(successor):
        before, after, _ = successor[path]
        if path in REPLACED:
            if before != current[path]:
                raise RuntimeError("broken historical transition: " + path)
        elif before != "ABSENT":
            raise RuntimeError("successor addition was not absent: " + path)
        current[path] = after
    if len(current) != 14:
        raise RuntimeError("current receiver coverage differs")
    return current


def compose_documentation(current, documentation):
    """Apply only the eight explicitly sealed documentation postimages."""
    if set(documentation) != DOCUMENTED or not DOCUMENTED.issubset(current):
        raise RuntimeError("unexpected documentation successor closure")
    expected = dict(current)
    for path, (before, after, _) in sorted(documentation.items()):
        if before != current[path]:
            raise RuntimeError("broken documentation transition: " + path)
        expected[path] = after
    return expected


def compose_functional(current, documentation):
    """Apply only the three explicitly sealed functional Javadoc postimages."""
    if set(documentation) != FUNCTIONAL or not FUNCTIONAL.issubset(current):
        raise RuntimeError("unexpected functional successor closure")
    expected = dict(current)
    for path, (before, after, _) in sorted(documentation.items()):
        if before != current[path]:
            raise RuntimeError("broken functional transition: " + path)
        expected[path] = after
    return expected


def compose_scope_annotations(current, annotations):
    """Apply only the four owners of the five method-local try annotations."""
    if set(annotations) != SCOPED or not SCOPED.issubset(current):
        raise RuntimeError("unexpected scope-annotation successor closure")
    expected = dict(current)
    for path, (before, after, _) in sorted(annotations.items()):
        if before != current[path]:
            raise RuntimeError("broken scope-annotation transition: " + path)
        expected[path] = after
    return expected


def historical_targets(root: Path):
    original = read_manifest(root, BASE_MANIFEST, BASE_MANIFEST_SHA256, 11)
    successor = read_manifest(root, NEXT_MANIFEST, NEXT_MANIFEST_SHA256, 5)
    documentation = read_manifest(root, DOCS_MANIFEST, DOCS_MANIFEST_SHA256, 8)
    functional = read_manifest(root, FUNCTIONAL_MANIFEST, FUNCTIONAL_MANIFEST_SHA256, 3)
    annotations = read_manifest(root, SCOPE_MANIFEST, SCOPE_MANIFEST_SHA256, 4)
    return compose_scope_annotations(
            compose_functional(compose_documentation(compose_targets(original, successor), documentation), functional), annotations)


def compose_current_source(historical, transitions=None, additions=None):
    """Admit exactly one reviewed current cohort after the sealed history."""
    transitions = CURRENT_TRANSITIONS if transitions is None else transitions
    additions = CURRENT_ADDITIONS if additions is None else additions
    if (set(historical) != CURRENT_REPLACED | CURRENT_UNCHANGED
            or set(transitions) != CURRENT_REPLACED
            or set(additions) != CURRENT_ADDED
            or set(historical) & set(additions)):
        raise RuntimeError("unexpected current-source successor closure")
    expected = dict(historical)
    for path, (before, after) in sorted(transitions.items()):
        if before != historical[path]:
            raise RuntimeError("broken current-source transition: " + path)
        if not re.fullmatch(r"[0-9a-f]{64}", after) or before == after:
            raise RuntimeError("invalid current-source postimage: " + path)
        expected[path] = after
    for path, (before, after) in sorted(additions.items()):
        if before != "ABSENT":
            raise RuntimeError("current-source addition was not absent: " + path)
        if not re.fullmatch(r"[0-9a-f]{64}", after):
            raise RuntimeError("invalid current-source postimage: " + path)
        expected[path] = after
    if len(expected) != 15:
        raise RuntimeError("current-source coverage differs")
    return expected


def current_targets(root: Path):
    return compose_current_source(historical_targets(root))


def verify(root: Path | None = None) -> int:
    root = ROOT if root is None else Path(root)
    expected = current_targets(root)
    for path, after in sorted(expected.items()):
        actual = hashlib.sha256(contained_file(root, path).read_bytes()).hexdigest()
        if actual != after:
            raise RuntimeError(f"source drift: {path}: {actual} != {after}")
    print("PASS exact 15-file current receiver identity; historical manifests preserved; "
          "Object compatibility and runtime admission remain HOLD")
    return len(expected)


if __name__ == "__main__":
    verify()
