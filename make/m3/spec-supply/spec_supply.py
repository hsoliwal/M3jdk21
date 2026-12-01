# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors
"""Offline-first, version- and SHA-pinned grammar source transport for M3JDK.

Not a language parser, a regex engine, or a new lexicon store. Never executes
remote grammar definitions. Only M3_EBNF + M3_LEXICON_TSV can be staged for the
existing jdk.m3.regexcursor.GrammarImageTool.
"""

from __future__ import annotations

import argparse
import hashlib
import ipaddress
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
from urllib.parse import quote, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener
from zipfile import ZipFile

HEADER = ('source_id', 'provider', 'repository', 'revision', 'file', 'format',
          'language', 'language_version', 'sha256', 'max_bytes', 'license',
          'attribution', 'rights_url', 'source_url', 'approval')
PROVIDERS = {'GITHUB', 'HF_DATASET', 'HF_MODEL', 'KAGGLE', 'HTTPS'}
FORMATS = {'M3_EBNF', 'M3_LEXICON_TSV', 'ANTLR4_G4', 'TREE_SITTER_JS',
           'TREE_SITTER_JSON', 'PYTHON_PEG', 'RFC_ABNF', 'XML_SCHEMA', 'OTHER'}
MAX_BYTES = 64 * 1024 * 1024
MAX_MANIFEST = 1024 * 1024
SAFE_ID = re.compile(r'[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}\Z')
REPOSITORY = re.compile(r'[a-zA-Z0-9_.-]+/[a-zA-Z0-9_.-]+\Z')
GIT_COMMIT = re.compile(r'[0-9a-f]{40}\Z')
HEX_SHA = re.compile(r'[0-9a-f]{64}\Z')
OFFICIAL_HOSTS = frozenset({
    'www.rfc-editor.org', 'www.ietf.org', 'datatracker.ietf.org',
    'unicode.org', 'www.unicode.org', 'www.w3.org', 'tc39.es',
    'www.python.org', 'docs.python.org', 'peps.python.org',
})


class Refusal(ValueError):
    """Source is not reviewed, pinned, or safe to admit."""


def _https(url: str, official: bool = False) -> str:
    try:
        parsed = urlsplit(url)
        host = (parsed.hostname or '').lower()
        if (parsed.scheme != 'https' or not host or parsed.username or
                parsed.password or parsed.fragment or parsed.port not in (None, 443) or
                host == 'localhost' or host.endswith(('.local', '.internal'))):
            raise Refusal('HTTPS source required')
        try:
            ipaddress.ip_address(host)
        except ValueError:
            pass
        else:
            raise Refusal('IP-literal sources are forbidden')
        if official and host not in OFFICIAL_HOSTS:
            raise Refusal('unreviewed official HTTPS host: ' + host)
        return host
    except (ValueError, TypeError) as exc:
        if isinstance(exc, Refusal):
            raise
        raise Refusal('invalid HTTPS URL') from exc


def _relative(text: str) -> bool:
    return (bool(text) and len(text) <= 512 and '\\' not in text and
            all(part not in ('', '.', '..') for part in text.split('/')) and
            all(re.fullmatch(r'[\w.+@-]+', part, re.ASCII) for part in text.split('/')))


def _cell(text: str) -> bool:
    return bool(text and text.strip() and len(text) <= 1024 and
                all(ord(c) >= 32 and ord(c) != 127 for c in text))


def read_manifest(path: Path) -> list[dict[str, str]]:
    if path.stat().st_size > MAX_MANIFEST:
        raise Refusal('manifest byte budget')
    text = path.read_text(encoding='utf-8-sig')
    lines = text.splitlines()
    if not lines or tuple(lines[0].split('\t')) != HEADER:
        raise Refusal('manifest header mismatch')
    rows = []
    seen = set()
    for line in lines[1:]:
        if not line or line.startswith('#'):
            continue
        parts = line.split('\t')
        if len(parts) != len(HEADER):
            raise Refusal('manifest column count')
        row = dict(zip(HEADER, parts))
        sid, provider, repo, rev, filename = (row[k] for k in HEADER[:5])
        if not SAFE_ID.fullmatch(sid) or sid in seen:
            raise Refusal('duplicate/invalid source ID')
        seen.add(sid)
        if provider not in PROVIDERS or row['format'] not in FORMATS:
            raise Refusal('unsupported source provider or format')
        if (not SAFE_ID.fullmatch(row['language']) or
                not SAFE_ID.fullmatch(row['language_version']) or
                not HEX_SHA.fullmatch(row['sha256']) or
                not row['max_bytes'].isdigit() or
                not 0 < int(row['max_bytes']) <= MAX_BYTES or
                not _cell(row['license']) or row['license'].lower() in ('unknown', 'other', 'noassertion') or
                not _cell(row['attribution']) or row['approval'] != 'APPROVED'):
            raise Refusal('unapproved, unpinned, or unbounded source')
        _https(row['rights_url'])
        if not _relative(filename):
            raise Refusal('unsafe source filename')
        if provider == 'HTTPS':
            if repo != '-' or not _cell(rev):
                raise Refusal('HTTPS identity')
            _https(row['source_url'], official=True)
        elif (not REPOSITORY.fullmatch(repo) or '..' in repo or
              any(part[0] in '.-' or part[-1] in '.-' for part in repo.split('/')) or
              row['source_url'] != '-' or
              (provider == 'KAGGLE' and not re.fullmatch(r'[1-9][0-9]*', rev)) or
              (provider != 'KAGGLE' and not GIT_COMMIT.fullmatch(rev))):
            raise Refusal('unversioned or unsafe repository source')
        rows.append(row)
    if not rows:
        raise Refusal('empty source manifest')
    return rows


def _digest(path: Path, max_bytes: int) -> str:
    h = hashlib.sha256()
    total = 0
    with path.open('rb') as stream:
        for chunk in iter(lambda: stream.read(65536), b''):
            total += len(chunk)
            if total > max_bytes:
                raise Refusal('source byte budget')
            h.update(chunk)
    return h.hexdigest()


def _check(row: dict[str, str], path: Path) -> None:
    if not path.is_file() or _digest(path, int(row['max_bytes'])) != row['sha256']:
        raise Refusal('source SHA-256 mismatch: ' + row['source_id'])
    with path.open('rb') as stream:
        if stream.read(43).startswith(b'version https://git-lfs.github.com/spec'):
            raise Refusal('Git LFS pointer is not the source payload')


def _receipt(row: dict[str, str]) -> bytes:
    # The full reviewed identity is preserved; no silent ID reassignment.
    return ('\t'.join(HEADER) + '\n' + '\t'.join(row[k] for k in HEADER) + '\n').encode('utf-8')


def admit(row: dict[str, str], source: Path, cache: Path) -> Path:
    """Hash-verify and create-only publish a content-addressed source and receipt."""
    cache = cache.resolve()
    (cache / 'blobs').mkdir(parents=True, exist_ok=True)
    (cache / 'receipts').mkdir(exist_ok=True)
    _check(row, source)
    target = cache / 'blobs' / row['sha256']
    receipt = cache / 'receipts' / (row['source_id'] + '.tsv')
    if target.exists():
        _check(row, target)
    else:
        with tempfile.NamedTemporaryFile(prefix='.m3-spec-', dir=target.parent, delete=False) as tmp:
            staging = Path(tmp.name)
        try:
            shutil.copyfile(source, staging)
            _check(row, staging)
            try:
                os.link(staging, target)  # create-only, cannot replace another generation
            except FileExistsError:
                _check(row, target)
        finally:
            staging.unlink(missing_ok=True)
    data = _receipt(row)
    if receipt.exists():
        if receipt.read_bytes() != data:
            raise Refusal('source ID already bound to different provenance')
    else:
        with tempfile.NamedTemporaryFile(prefix='.m3-receipt-',
                                         dir=receipt.parent, delete=False) as tmp:
            tmp.write(data)
            staged_receipt = Path(tmp.name)
        try:
            try:
                os.link(staged_receipt, receipt)
            except FileExistsError:
                if receipt.read_bytes() != data:
                    raise Refusal('concurrent provenance collision')
        finally:
            staged_receipt.unlink(missing_ok=True)
    return target


class _PinnedRedirects(HTTPRedirectHandler):
    def __init__(self, host: str):
        super().__init__()
        self.host = host

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if _https(newurl) != self.host:
            raise Refusal('cross-host redirect is not source-pinned')
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def _http(row: dict[str, str], url: str, dest: Path) -> None:
    opener = build_opener(_PinnedRedirects(_https(url, official=row['provider'] == 'HTTPS')))
    with opener.open(Request(url, headers={'User-Agent': 'M3JDK-SpecSupply/1'}), timeout=30) as response:
        with dest.open('xb') as out:
            size = 0
            for chunk in iter(lambda: response.read(65536), b''):
                size += len(chunk)
                if size > int(row['max_bytes']):
                    raise Refusal('HTTP source byte budget')
                out.write(chunk)


def _cli(command: list[str]) -> None:
    try:
        subprocess.run(command, check=True, timeout=180, stdout=subprocess.DEVNULL)
    except (OSError, subprocess.CalledProcessError, subprocess.TimeoutExpired) as exc:
        raise Refusal('provider CLI unavailable or download failed: ' + command[0]) from exc


def _fetch(row: dict[str, str], workspace: Path) -> Path:
    provider, repo, rev, file = (row[k] for k in ('provider', 'repository', 'revision', 'file'))
    output = workspace / 'payload'
    if provider in ('GITHUB', 'HTTPS'):
        url = (f'https://raw.githubusercontent.com/{repo}/{rev}/{quote(file)}'
               if provider == 'GITHUB' else row['source_url'])
        _https(url)
        _http(row, url, output)
    elif provider.startswith('HF_'):
        kind = 'dataset' if provider == 'HF_DATASET' else 'model'
        _cli(['hf', 'download', repo, file, '--repo-type', kind, '--revision', rev,
              '--local-dir', str(workspace)])
        output = workspace / file
    elif provider == 'KAGGLE':
        _cli(['kaggle', 'datasets', 'download', f'{repo}/{rev}', '-f', file,
              '-p', str(workspace)])
        direct = workspace / file
        if direct.is_file():
            output = direct
        else:
            archives = list(workspace.glob('*.zip'))
            if len(archives) != 1:
                raise Refusal('expected exactly one Kaggle download archive')
            with ZipFile(archives[0]) as archive:
                matches = [info for info in archive.infolist() if info.filename == file and not info.is_dir()]
                if len(matches) != 1 or matches[0].file_size > int(row['max_bytes']):
                    raise Refusal('missing/duplicate/oversized Kaggle archive member')
                with archive.open(matches[0]) as source, output.open('xb') as dest:
                    shutil.copyfileobj(source, dest, 65536)
    resolved = output.resolve()
    if not resolved.is_relative_to(workspace.resolve()):
        raise Refusal('download escaped isolated workspace')
    _check(row, resolved)
    return resolved


def fetch(rows: list[dict[str, str]], cache: Path) -> None:
    for row in rows:
        blob = cache / 'blobs' / row['sha256']
        if blob.exists():
            admit(row, blob, cache)  # fully offline on a verified cache hit
            continue
        with tempfile.TemporaryDirectory(prefix='m3-spec-fetch-') as tmp:
            source = _fetch(row, Path(tmp))
            admit(row, source, cache)


def verify(rows: list[dict[str, str]], incoming: Path, cache: Path) -> None:
    for row in rows:
        admit(row, incoming / row['source_id'], cache)


def stage(rows: list[dict[str, str]], cache: Path, destination: Path) -> None:
    by_format = {row['format']: row for row in rows}
    if (len(rows) != 2 or set(by_format) != {'M3_EBNF', 'M3_LEXICON_TSV'} or
            len({(r['language'], r['language_version']) for r in rows}) != 1):
        raise Refusal('only an exact M3_EBNF and M3_LEXICON_TSV pair can compile')
    # Verify both inputs before publishing even a staging directory.
    for row in rows:
        _check(row, cache / 'blobs' / row['sha256'])
        receipt = cache / 'receipts' / (row['source_id'] + '.tsv')
        if receipt.read_bytes() != _receipt(row):
            raise Refusal('unverified source receipt')
    destination.mkdir(parents=False, exist_ok=False)  # no overwrites
    try:
        for fmt, name in [('M3_EBNF', 'grammar.ebnf'),
                          ('M3_LEXICON_TSV', 'lexicon.tsv')]:
            source = by_format[fmt]
            shutil.copyfile(cache / 'blobs' / source['sha256'], destination / name)
            _check(source, destination / name)
        (destination / 'SOURCES.tsv').write_bytes(('\t'.join(HEADER) + '\n' +
            ''.join('\t'.join(row[k] for k in HEADER) + '\n' for row in rows)).encode('utf-8'))
    except BaseException:
        shutil.rmtree(destination)
        raise


def compile_stage(staged: Path, start_rule: str, java: str = 'java') -> None:
    if not SAFE_ID.fullmatch(start_rule):
        raise Refusal('invalid M3 EBNF start rule')
    rows = read_manifest(staged / 'SOURCES.tsv')
    if (len(rows) != 2 or {row['format'] for row in rows} !=
            {'M3_EBNF', 'M3_LEXICON_TSV'} or
            len({(row['language'], row['language_version']) for row in rows}) != 1):
        raise Refusal('staged grammar pair identity mismatch')
    for row in rows:
        filename = 'grammar.ebnf' if row['format'] == 'M3_EBNF' else 'lexicon.tsv'
        _check(row, staged / filename)
    syntax, image = staged / 'syntax.m3grammar', staged / 'complete.m3image'
    if syntax.exists() or image.exists():
        raise Refusal('compiled artifacts already exist')
    # This is the EXISTING M3JDK compiler, not a second grammar engine.
    _cli([java, '--module', 'java.base/jdk.m3.regexcursor.GrammarImageTool',
          str(staged / 'lexicon.tsv'), str(staged / 'grammar.ebnf'), start_rule,
          str(syntax), str(image)])


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='command', required=True)
    for action, paths in [('fetch', ('manifest', 'cache')),
                          ('verify', ('manifest', 'incoming', 'cache')),
                          ('stage', ('manifest', 'cache', 'destination')),
                          ('compile', ('stage_dir', 'start_rule'))]:
        cmd = sub.add_parser(action)
        for name in paths:
            cmd.add_argument(name)
        if action == 'compile':
            cmd.add_argument('--java', default='java')
    args = parser.parse_args(argv)
    try:
        if args.command == 'compile':
            compile_stage(Path(args.stage_dir), args.start_rule, args.java)
        else:
            rows = read_manifest(Path(args.manifest))
            if args.command == 'fetch':
                fetch(rows, Path(args.cache))
            elif args.command == 'verify':
                verify(rows, Path(args.incoming), Path(args.cache))
            else:
                stage(rows, Path(args.cache), Path(args.destination))
        return 0
    except (Refusal, OSError) as exc:
        print('M3_SPEC_SUPPLY_REFUSED:', exc, file=sys.stderr)
        return 2


if __name__ == '__main__':
    sys.exit(main())
