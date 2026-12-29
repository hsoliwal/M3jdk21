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
import importlib.util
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
from zipfile import BadZipFile, LargeZipFile, ZipFile

HEADER = ('source_id', 'provider', 'repository', 'revision', 'file', 'format',
          'language', 'language_version', 'sha256', 'max_bytes', 'license',
          'attribution', 'rights_url', 'source_url', 'approval')
PROVIDERS = {'GITHUB', 'HF_DATASET', 'HF_MODEL', 'KAGGLE', 'HTTPS'}
FORMATS = {'M3_EBNF', 'M3_LEXICON_TSV', 'ANTLR4_G4', 'TREE_SITTER_JS',
           'TREE_SITTER_JSON', 'PYTHON_PEG', 'RFC_ABNF', 'XML_SCHEMA', 'OTHER'}
MAX_BYTES = 64 * 1024 * 1024
MAX_MANIFEST = 1024 * 1024
MAX_SOURCES = 256
MAX_TOTAL_SOURCE_BYTES = 256 * 1024 * 1024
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
            all(part not in ('', '.', '..') and not part.startswith('-')
                for part in text.split('/')) and
            all(re.fullmatch(r'[\w.+@-]+', part, re.ASCII) for part in text.split('/')))


def _cell(text: str) -> bool:
    return bool(text and text.strip() and len(text) <= 1024 and
                all(ord(c) >= 32 and ord(c) != 127 for c in text))


def read_manifest(path: Path) -> list[dict[str, str]]:
    if path.stat().st_size > MAX_MANIFEST:
        raise Refusal('manifest byte budget')
    try:
        text = path.read_text(encoding='utf-8-sig')
    except UnicodeError as exc:
        raise Refusal('manifest must be valid UTF-8') from exc
    lines = text.splitlines()
    if not lines or tuple(lines[0].split('\t')) != HEADER:
        raise Refusal('manifest header mismatch')
    rows = []
    seen = set()
    seen_casefold = set()
    total_bytes = 0
    for line in lines[1:]:
        if not line or line.startswith('#'):
            continue
        parts = line.split('\t')
        if len(parts) != len(HEADER):
            raise Refusal('manifest column count')
        row = dict(zip(HEADER, parts))
        sid, provider, repo, rev, filename = (row[k] for k in HEADER[:5])
        # Case-insensitive filesystems (notably Windows) cannot reliably
        # distinguish source receipts or input files differing only by case.
        if not SAFE_ID.fullmatch(sid) or sid in seen or sid.casefold() in seen_casefold:
            raise Refusal('duplicate/invalid source ID')
        seen.add(sid)
        seen_casefold.add(sid.casefold())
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
        total_bytes += int(row['max_bytes'])
        if len(rows) >= MAX_SOURCES or total_bytes > MAX_TOTAL_SOURCE_BYTES:
            raise Refusal('manifest source count or aggregate byte budget')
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
    if path.is_symlink() or not path.is_file() or _digest(path, int(row['max_bytes'])) != row['sha256']:
        raise Refusal('source SHA-256 mismatch: ' + row['source_id'])
    with path.open('rb') as stream:
        if stream.read(43).startswith(b'version https://git-lfs.github.com/spec'):
            raise Refusal('Git LFS pointer is not the source payload')


def _receipt(row: dict[str, str]) -> bytes:
    # The full reviewed identity is preserved; no silent ID reassignment.
    return ('\t'.join(HEADER) + '\n' + '\t'.join(row[k] for k in HEADER) + '\n').encode('utf-8')


def _verify_cache_dirs(cache: Path) -> None:
    # The cache is a build-owned store; never follow symlinked namespace
    # directories and accidentally publish outside the supplied store root.
    if (cache.is_symlink() or (cache / 'blobs').is_symlink() or
            (cache / 'receipts').is_symlink()):
        raise Refusal('symlinked cache directory')


def admit(row: dict[str, str], source: Path, cache: Path) -> Path:
    """Hash-verify and create-only publish a content-addressed source and receipt."""
    _verify_cache_dirs(cache)
    cache = cache.resolve()
    (cache / 'blobs').mkdir(parents=True, exist_ok=True)
    (cache / 'receipts').mkdir(exist_ok=True)
    _check(row, source)
    target = cache / 'blobs' / row['sha256']
    receipt = cache / 'receipts' / (row['source_id'] + '.tsv')
    # Reject known provenance conflicts BEFORE linking any new blob. An ID
    # already published for another version must not leave an orphan payload.
    data = _receipt(row)
    if receipt.is_symlink():
        raise Refusal('symlinked cache receipt')
    if receipt.exists() and receipt.read_bytes() != data:
        raise Refusal('source ID already bound to different provenance')
    if target.is_symlink():
        raise Refusal('symlinked cache blob')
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
            archives = list(workspace.rglob('*.zip'))
            if len(archives) != 1:
                raise Refusal('expected exactly one Kaggle download archive')
            try:
                with ZipFile(archives[0]) as archive:
                    matches = [info for info in archive.infolist()
                               if info.filename == file and not info.is_dir()]
                    if len(matches) != 1 or matches[0].file_size > int(row['max_bytes']):
                        raise Refusal('missing/duplicate/oversized Kaggle archive member')
                    with archive.open(matches[0]) as source, output.open('xb') as dest:
                        copied = 0
                        for chunk in iter(lambda: source.read(65536), b''):
                            copied += len(chunk)
                            if copied > int(row['max_bytes']):
                                raise Refusal('decompressed member byte budget')
                            dest.write(chunk)
            except (BadZipFile, LargeZipFile, EOFError, RuntimeError) as exc:
                raise Refusal('damaged or unsupported Kaggle archive') from exc
    resolved = output.resolve()
    if not resolved.is_relative_to(workspace.resolve()):
        raise Refusal('download escaped isolated workspace')
    _check(row, resolved)
    return resolved


def _preflight_existing(rows: list[dict[str, str]], cache: Path) -> None:
    """Fail an entire request on a known corrupt/conflicting prior generation.

    This checks the already-published namespace before its first new link;
    individual links remain create-only and are rechecked at publication.
    A filesystem crash across several links is not an atomic transaction.
    """
    _verify_cache_dirs(cache)
    for row in rows:
        blob = cache / 'blobs' / row['sha256']
        receipt = cache / 'receipts' / (row['source_id'] + '.tsv')
        if blob.is_symlink():
            raise Refusal('symlinked cache blob')
        if blob.exists():
            _check(row, blob)
        if receipt.is_symlink():
            raise Refusal('symlinked cache receipt')
        if receipt.exists() and receipt.read_bytes() != _receipt(row):
            raise Refusal('source ID already bound to different provenance')


def fetch(rows: list[dict[str, str]], cache: Path) -> None:
    _preflight_existing(rows, cache)
    for row in rows:
        blob = cache / 'blobs' / row['sha256']
        if blob.exists():
            admit(row, blob, cache)  # fully offline on a verified cache hit
            continue
        with tempfile.TemporaryDirectory(prefix='m3-spec-fetch-') as tmp:
            source = _fetch(row, Path(tmp))
            admit(row, source, cache)


def verify(rows: list[dict[str, str]], incoming: Path, cache: Path) -> None:
    # Refuse a broken batch before publishing any source from that batch.
    for row in rows:
        _check(row, incoming / row['source_id'])
    _preflight_existing(rows, cache)
    for row in rows:
        admit(row, incoming / row['source_id'], cache)


def stage(rows: list[dict[str, str]], cache: Path, destination: Path) -> None:
    _verify_cache_dirs(cache)
    by_format = {row['format']: row for row in rows}
    if (len(rows) != 2 or set(by_format) != {'M3_EBNF', 'M3_LEXICON_TSV'} or
            len({(r['language'], r['language_version']) for r in rows}) != 1):
        raise Refusal('only an exact M3_EBNF and M3_LEXICON_TSV pair can compile')
    # Verify both inputs before publishing even a staging directory.
    for row in rows:
        _check(row, cache / 'blobs' / row['sha256'])
        receipt = cache / 'receipts' / (row['source_id'] + '.tsv')
        if receipt.is_symlink() or not receipt.is_file() or receipt.read_bytes() != _receipt(row):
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


def adapt_antlr(rows: list[dict[str, str]], cache: Path, target: Path) -> None:
    """Review-only ANTLR4 literal candidates; no automatic lexicon admission."""
    if len(rows) != 1 or rows[0]['format'] != 'ANTLR4_G4':
        raise Refusal('adapt-antlr requires exactly one approved ANTLR4_G4 source')
    _verify_cache_dirs(cache)
    row = rows[0]
    blob = cache / 'blobs' / row['sha256']
    _check(row, blob)
    receipt = cache / 'receipts' / (row['source_id'] + '.tsv')
    if receipt.is_symlink() or not receipt.is_file() or receipt.read_bytes() != _receipt(row):
        raise Refusal('missing or altered ANTLR source receipt')
    # Under Python -I, the script directory is not on sys.path. Load only this
    # repo-owned sibling module by exact path; never import from downloaded data.
    adapter_path = Path(__file__).resolve().with_name('antlr_literal_candidates.py')
    spec = importlib.util.spec_from_file_location('_m3_antlr_candidates', adapter_path)
    if spec is None or spec.loader is None:
        raise Refusal('M3 ANTLR adapter missing')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    try:
        module.publish(blob.read_bytes(), row, target)
    except module.RejectedGrammar as exc:
        raise Refusal('ANTLR literal extraction refused: ' + str(exc)) from exc


def _abnf_module():
    """Load only the versioned repository-owned adapter, including under -I."""
    path = Path(__file__).resolve().with_name('abnf_literal_subset.py')
    spec = importlib.util.spec_from_file_location('_m3_abnf_literal_subset', path)
    if spec is None or spec.loader is None:
        raise Refusal('M3 ABNF adapter missing')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module, hashlib.sha256(path.read_bytes()).hexdigest()


DERIVATION_HEADER = ('schema', 'source_id', 'source_sha256', 'adapter_sha256',
                     'grammar_sha256', 'lexicon_sha256', 'start_rule')


def _abnf_artifacts(row: dict[str, str], source: bytes, start_rule: str
                    ) -> tuple[bytes, bytes, bytes]:
    module, adapter_sha = _abnf_module()
    try:
        grammar, lexicon = module.compile_subset(source, row['language'],
                                                 row['language_version'], start_rule)
    except module.RefusedAbnf as exc:
        raise Refusal('ABNF literal subset refused: ' + str(exc)) from exc
    record = (module.SCHEMA, row['source_id'], row['sha256'], adapter_sha,
              hashlib.sha256(grammar).hexdigest(), hashlib.sha256(lexicon).hexdigest(),
              start_rule.lower())
    derivation = ('\t'.join(DERIVATION_HEADER) + '\n' +
                  '\t'.join(record) + '\n').encode('ascii')
    return grammar, lexicon, derivation


def adapt_abnf(rows: list[dict[str, str]], cache: Path, target: Path,
               start_rule: str) -> None:
    """Full-admission transform for a strict literal-only RFC 5234/7405 subset.

    The original approved ABNF is retained, and the normalized grammar and
    deterministic lexicon are regenerated and verified before every compile.
    """
    if len(rows) != 1 or rows[0]['format'] != 'RFC_ABNF':
        raise Refusal('adapt-abnf requires exactly one approved RFC_ABNF source')
    _verify_cache_dirs(cache)
    row = rows[0]
    blob = cache / 'blobs' / row['sha256']
    _check(row, blob)
    receipt = cache / 'receipts' / (row['source_id'] + '.tsv')
    if receipt.is_symlink() or not receipt.is_file() or receipt.read_bytes() != _receipt(row):
        raise Refusal('missing or altered ABNF source receipt')
    source = blob.read_bytes()
    grammar, lexicon, derivation = _abnf_artifacts(row, source, start_rule)
    target.mkdir(parents=False, exist_ok=False)
    try:
        for name, data in (('source.abnf', source), ('SOURCES.tsv', _receipt(row)),
                           ('grammar.ebnf', grammar), ('lexicon.tsv', lexicon),
                           ('DERIVATION.tsv', derivation)):
            (target / name).write_bytes(data)
        _check(row, target / 'source.abnf')
    except BaseException:
        shutil.rmtree(target)
        raise


def _verified_stage(staged: Path, start_rule: str
                    ) -> tuple[list[dict[str, str]], dict[str, str], bool]:
    """Verify reviewed raw pair or regenerate the approved ABNF normalization."""
    if staged.is_symlink() or (staged / 'SOURCES.tsv').is_symlink():
        raise Refusal('symlinked grammar stage/manifest')
    rows = read_manifest(staged / 'SOURCES.tsv')
    raw = (len(rows) == 2 and {row['format'] for row in rows} ==
           {'M3_EBNF', 'M3_LEXICON_TSV'} and
           len({(row['language'], row['language_version']) for row in rows}) == 1)
    if raw:
        if (staged / 'DERIVATION.tsv').exists() or (staged / 'DERIVATION.tsv').is_symlink():
            raise Refusal('unexpected derived grammar metadata')
        names = {'M3_EBNF': 'grammar.ebnf', 'M3_LEXICON_TSV': 'lexicon.tsv'}
        for row in rows:
            _check(row, staged / names[row['format']])
        return rows, names, False
    if len(rows) != 1 or rows[0]['format'] != 'RFC_ABNF':
        raise Refusal('staged grammar pair identity mismatch')
    row = rows[0]
    _check(row, staged / 'source.abnf')
    grammar, lexicon, derivation = _abnf_artifacts(
        row, (staged / 'source.abnf').read_bytes(), start_rule)
    expected = {'grammar.ebnf': grammar, 'lexicon.tsv': lexicon,
                'DERIVATION.tsv': derivation}
    for name, content in expected.items():
        target = staged / name
        if target.is_symlink() or not target.is_file() or target.stat().st_size != len(content) or target.read_bytes() != content:
            raise Refusal('derived grammar source drift: ' + name)
    return rows, {'RFC_ABNF': 'source.abnf'}, True


def _verify_compiled_image(path: Path, magic: bytes, version: int) -> tuple[str, bytes]:
    """Check image geometry, schema, trailer, and internal grammar fingerprint.

    This transport integrity check does not replace GrammarSpecification.fromImage
    nor assert that the image represents an equivalent external grammar.
    """
    if path.is_symlink() or not path.is_file() or path.stat().st_size > 16 * 1024 * 1024:
        raise Refusal('missing or oversized grammar image')
    payload = path.read_bytes()
    if len(payload) < 8 + 32 or payload[:4] != magic or int.from_bytes(
            payload[4:8], 'big') != version or hashlib.sha256(payload[:-32]).digest() != payload[-32:]:
        raise Refusal('invalid compiled grammar image seal/schema')
    if magic == b'M3G1':
        # Syntax image writes 64 ASCII hex fingerprint bytes after its header.
        fingerprint = payload[8:72]
    else:
        # Complete image V2 ends with writeText(hexSha256): 4-byte length
        # followed by 64 UTF-16BE code units before the SHA trailer.
        if payload[-164:-160] != (64).to_bytes(4, 'big'):
            raise Refusal('missing full grammar fingerprint')
        try:
            fingerprint = payload[-160:-32].decode('utf-16-be').encode('ascii')
        except (UnicodeError, UnicodeEncodeError) as exc:
            raise Refusal('invalid full grammar fingerprint') from exc
    if len(fingerprint) != 64 or not re.fullmatch(b'[0-9a-f]{64}', fingerprint):
        raise Refusal('invalid compiled grammar fingerprint')
    return hashlib.sha256(payload).hexdigest(), fingerprint


COMPILED_HEADER = ('schema', 'input_manifest_sha256', 'start_rule',
                   'grammar_fingerprint', 'syntax_sha256', 'image_sha256')
LEGACY_COMPILED_HEADER = ('schema', 'input_manifest_sha256', 'grammar_fingerprint',
                          'syntax_sha256', 'image_sha256')


def _compiled_receipt(manifest_sha: str, fingerprint: bytes,
                      syntax_digest: str, image_digest: str, start_rule: str,
                      legacy: bool = False) -> bytes:
    if not re.fullmatch('[0-9a-f]{64}', manifest_sha) or not re.fullmatch(
            b'[0-9a-f]{64}', fingerprint) or not all(re.fullmatch(
            '[0-9a-f]{64}', digest) for digest in (syntax_digest, image_digest)):
        raise Refusal('invalid compiled image receipt identity')
    if not SAFE_ID.fullmatch(start_rule):
        raise Refusal('invalid compiled image start-rule identity')
    if legacy:
        return ('\t'.join(LEGACY_COMPILED_HEADER) + '\n' +
                '\t'.join(('m3.image.receipt.v1', manifest_sha,
                           fingerprint.decode('ascii'), syntax_digest, image_digest)) +
                '\n').encode('ascii')
    return ('\t'.join(COMPILED_HEADER) + '\n' +
            '\t'.join(('m3.image.receipt.v2', manifest_sha, start_rule,
                       fingerprint.decode('ascii'), syntax_digest, image_digest)) +
            '\n').encode('ascii')


def verify_images(staged: Path, start_rule: str,
                  legacy_transport: bool = False) -> None:
    """Offline re-admission of compiled image bytes and their exact source receipt.

    This verifies the image transport and the original/derived source identities;
    it does not replace the runtime GrammarSpecification.fromImage parser or
    establish complete language/regex semantic equivalence.
    """
    if not SAFE_ID.fullmatch(start_rule):
        raise Refusal('invalid M3 EBNF start rule')
    _, _, derived = _verified_stage(staged, start_rule)
    normalized_start = start_rule.lower() if derived else start_rule
    receipt = staged / 'COMPILED_IMAGES.tsv'
    if receipt.is_symlink() or not receipt.is_file() or receipt.stat().st_size > 1024:
        raise Refusal('compiled image receipt missing, symlinked, or oversized')
    syntax_sha, syntax_fingerprint = _verify_compiled_image(
        staged / 'syntax.m3grammar', b'M3G1', 1)
    full_sha, full_fingerprint = _verify_compiled_image(
        staged / 'complete.m3image', b'M3GR', 2)
    if syntax_fingerprint != full_fingerprint:
        raise Refusal('compiled grammar images do not share a fingerprint')
    manifest_sha = hashlib.sha256((staged / 'SOURCES.tsv').read_bytes()).hexdigest()
    expected = _compiled_receipt(manifest_sha, full_fingerprint, syntax_sha,
                                 full_sha, normalized_start)
    actual = receipt.read_bytes()
    if actual == expected:
        return
    # Historical v1 receipts have no start-rule identity. They can be
    # inspected for transport integrity ONLY with explicit opt-in; they
    # are insufficient for complete start-rule-bound image admission.
    if legacy_transport and actual == _compiled_receipt(
            manifest_sha, full_fingerprint, syntax_sha, full_sha, normalized_start,
            legacy=True):
        return
    raise Refusal('compiled image receipt inconsistent with source/image bytes')


def compile_stage(staged: Path, start_rule: str, java: str = 'java',
                  java_base_patch: Path | None = None) -> None:
    if not SAFE_ID.fullmatch(start_rule):
        raise Refusal('invalid M3 EBNF start rule')
    rows, names, derived = _verified_stage(staged, start_rule)
    artifacts = ('syntax.m3grammar', 'complete.m3image', 'COMPILED_IMAGES.tsv')
    if any((staged / name).exists() or (staged / name).is_symlink()
           for name in artifacts):
        raise Refusal('compiled artifacts already exist')
    # Compile from a fresh source-pinned private copy; never mutate existing
    # cache/staged inputs and never ask GrammarImageTool to overwrite outputs.
    with tempfile.TemporaryDirectory(prefix='.m3-grammar-', dir=staged) as directory:
        work = Path(directory)
        # Revalidate *after* copying, so compiler input is this private,
        # immutable-for-our-process snapshot rather than caller-owned files.
        evidence_files = ('source.abnf', 'SOURCES.tsv', 'DERIVATION.tsv',
                          'lexicon.tsv', 'grammar.ebnf') if derived else (
                          'SOURCES.tsv', 'lexicon.tsv', 'grammar.ebnf')
        for name in evidence_files:
            shutil.copyfile(staged / name, work / name)
        _verified_stage(work, start_rule)
        syntax, image = work / artifacts[0], work / artifacts[1]
        invocation = [java]
        if java_base_patch is not None:
            if java_base_patch.is_symlink() or not java_base_patch.is_dir():
                raise Refusal('java.base patch directory must be locally compiled')
            invocation += ['--patch-module', 'java.base=' + str(java_base_patch.resolve())]
        _cli(invocation + ['--module', 'java.base/jdk.m3.regexcursor.GrammarImageTool',
              str(work / 'lexicon.tsv'), str(work / 'grammar.ebnf'),
              start_rule.lower() if derived else start_rule,
              str(syntax), str(image)])
        syntax_digest, syntax_fingerprint = _verify_compiled_image(syntax, b'M3G1', 1)
        image_digest, image_fingerprint = _verify_compiled_image(image, b'M3GR', 2)
        if syntax_fingerprint != image_fingerprint:
            raise Refusal('compiled grammar images do not share a fingerprint')
        # Source files are caller-owned and may have changed while the JDK was
        # running. The published generation must not mix new staging metadata
        # with the private snapshot that the compiler actually consumed.
        for name in evidence_files:
            caller = staged / name
            if (caller.is_symlink() or not caller.is_file() or
                    caller.read_bytes() != (work / name).read_bytes()):
                raise Refusal('staged source changed while compiling: ' + name)
        source_sha = hashlib.sha256((work / 'SOURCES.tsv').read_bytes()).hexdigest()
        normalized_start = start_rule.lower() if derived else start_rule
        (work / artifacts[2]).write_bytes(_compiled_receipt(
            source_sha, syntax_fingerprint, syntax_digest, image_digest,
            normalized_start))
        published = []
        try:
            for name in artifacts:
                os.link(work / name, staged / name)
                published.append(staged / name)
        except BaseException:
            # Only remove entries linked successfully by this process.
            for path in reversed(published):
                path.unlink()
            raise


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='command', required=True)
    for action, paths in [('fetch', ('manifest', 'cache')),
                          ('verify', ('manifest', 'incoming', 'cache')),
                          ('stage', ('manifest', 'cache', 'destination')),
                          ('adapt-antlr', ('manifest', 'cache', 'destination')),
                          ('adapt-abnf', ('manifest', 'cache', 'destination', 'start_rule')),
                          ('verify-images', ('stage_dir', 'start_rule')),
                          ('compile', ('stage_dir', 'start_rule'))]:
        cmd = sub.add_parser(action)
        for name in paths:
            cmd.add_argument(name)
        if action == 'compile':
            cmd.add_argument('--java', default='java')
            cmd.add_argument('--java-base-patch', default=None)
        if action == 'verify-images':
            cmd.add_argument('--legacy-transport', action='store_true')
    args = parser.parse_args(argv)
    try:
        if args.command == 'compile':
            compile_stage(Path(args.stage_dir), args.start_rule, args.java,
                          Path(args.java_base_patch) if args.java_base_patch else None)
        elif args.command == 'verify-images':
            verify_images(Path(args.stage_dir), args.start_rule,
                          args.legacy_transport)
        else:
            rows = read_manifest(Path(args.manifest))
            if args.command == 'fetch':
                fetch(rows, Path(args.cache))
            elif args.command == 'verify':
                verify(rows, Path(args.incoming), Path(args.cache))
            elif args.command == 'adapt-antlr':
                adapt_antlr(rows, Path(args.cache), Path(args.destination))
            elif args.command == 'adapt-abnf':
                adapt_abnf(rows, Path(args.cache), Path(args.destination), args.start_rule)
            else:
                stage(rows, Path(args.cache), Path(args.destination))
        return 0
    except (Refusal, OSError) as exc:
        print('M3_SPEC_SUPPLY_REFUSED:', exc, file=sys.stderr)
        return 2


if __name__ == '__main__':
    sys.exit(main())
