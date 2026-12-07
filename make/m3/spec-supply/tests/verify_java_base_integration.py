# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors
"""Portable explicit JDK21 source-backed image proof (Linux, macOS, Windows).

Run only against an actual M3JDK21 checkout. Nothing is mocked. It compiles
current jdk.m3.regexcursor Java sources as java.base patch, asks that original
GrammarImageTool to emit both images, loads the full image using the original
GrammarSpecification, and runs positive/negative/corruption oracles.
"""

from __future__ import annotations

import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

SCRIPT = Path(__file__).resolve()
ROOT = SCRIPT.parents[4]
SOURCE = ROOT / 'src/java.base/share/classes/jdk/m3/regexcursor'
sys.path.insert(0, str(SCRIPT.parents[1]))
import spec_supply as supply


def command(argv: list[str]) -> None:
    subprocess.run(argv, check=True, timeout=180, stdout=None, stderr=None)


def run() -> None:
    if not (SOURCE / 'GrammarImageTool.java').is_file() or not (
            SOURCE / 'GrammarSpecification.java').is_file():
        raise supply.Refusal('complete M3JDK21 java.base source checkout required')
    java = os.environ.get('JAVA', 'java')
    javac = os.environ.get('JAVAC', 'javac')
    version = subprocess.run([java, '-version'], capture_output=True, text=True,
                             timeout=20, check=False)
    if version.returncode != 0 or not re.search(r'version "21(?:[.+-]|")',
                                                version.stderr + version.stdout):
        raise supply.Refusal('installed Java 21 required for patched java.base proof')
    sources = sorted(str(path) for path in SOURCE.glob('*.java'))
    if len(sources) < 20:
        raise supply.Refusal('incomplete M3JDK regexcursor source closure')
    with tempfile.TemporaryDirectory(prefix='m3-grammar-real-image-') as tmp:
        root = Path(tmp)
        classes, tests, incoming = (root / name for name in ('classes', 'tests', 'incoming'))
        for path in (classes, tests, incoming):
            path.mkdir()
        command([javac, '-Xlint:all,-this-escape', '-Werror', '-proc:none',
                 '-XDstringConcat=inline', '--patch-module',
                 'java.base=' + str(SOURCE), '-d', str(classes), *sources])
        example = (b'START = %s"BEGIN" %s":" Choice %s";"\n'
                   b'Choice = %s"yes" / %s"no"\n')
        (incoming / 'grammar').write_bytes(example)
        row = dict(zip(supply.HEADER, [
            'grammar', 'GITHUB', 'test/source', 'a' * 40, 'fixture.abnf',
            'RFC_ABNF', 'Boolean', '1', hashlib.sha256(example).hexdigest(),
            '1024', 'Apache-2.0', 'Source-only synthetic integration fixture',
            'https://github.com/hsoliwal/M3jdk21', '-', 'APPROVED']))
        rows = [row]
        supply.verify(rows, incoming, root / 'cache')
        derived = root / 'derived'
        supply.adapt_abnf(rows, root / 'cache', derived, 'start')
        supply.compile_stage(derived, 'start', java, classes)
        command([javac, '-Xlint:all', '-Werror', '-proc:none',
                 '--patch-module', 'java.base=' + str(classes),
                 '--add-exports', 'java.base/jdk.m3.regexcursor=ALL-UNNAMED',
                 '-d', str(tests), str(SCRIPT.with_name('M3AbnfSpecRuntimeProof.java'))])
        command([java, '--patch-module', 'java.base=' + str(classes),
                 '--add-exports', 'java.base/jdk.m3.regexcursor=ALL-UNNAMED',
                 '-cp', str(tests), 'M3AbnfSpecRuntimeProof',
                 str(derived / 'complete.m3image')])
    print('M3_SPEC_SUPPLY_REAL_JAVA_BASE_PASS')


if __name__ == '__main__':
    try:
        run()
    except (supply.Refusal, OSError, subprocess.CalledProcessError,
            subprocess.TimeoutExpired) as exc:
        print('M3_SPEC_SUPPLY_JAVA_BASE_HOLD:', exc, file=sys.stderr)
        sys.exit(2)
