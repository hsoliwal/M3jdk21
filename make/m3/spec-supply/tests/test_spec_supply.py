# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors
"""Hermetic adversarial proofs for the M3 grammar transport recipe."""
import hashlib
import struct
from pathlib import Path
import sys
import tempfile
import unittest
import warnings
from zipfile import ZipFile
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import spec_supply as m


class SpecSupplyProof(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.incoming = self.root / 'incoming'
        self.incoming.mkdir()
        self.cache = self.root / 'cache'
        self.ebnf = b"value = 'true' | 'false';\n"
        self.lex = b'language\tBoolean\nrevision\t1\nliteral\t1\tfalse\ttrue\nliteral\t2\tfalse\tfalse\n'
        self.rows = [self.row('grammar', 'M3_EBNF', self.ebnf),
                     self.row('lexicon', 'M3_LEXICON_TSV', self.lex)]

    def row(self, name, fmt, payload):
        (self.incoming / name).write_bytes(payload)
        return dict(zip(m.HEADER, [name, 'GITHUB', 'antlr/grammars-v4', 'a'*40,
            'spec/file.ebnf', fmt, 'Boolean', '1', hashlib.sha256(payload).hexdigest(),
            '1024', 'BSD-3-Clause', 'Test fixture only',
            'https://github.com/antlr/grammars-v4', '-', 'APPROVED']))

    def manifest(self, rows=None):
        path = self.root / 'approval.tsv'
        rows = self.rows if rows is None else rows
        path.write_text('\t'.join(m.HEADER) + '\n' +
            ''.join('\t'.join(row[k] for k in m.HEADER) + '\n' for row in rows),
            encoding='utf-8')
        return path

    def test_roundtrip_and_create_only_stage(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        m.verify(rows, self.incoming, self.cache)  # reproducible cache hit
        out = self.root / 'staged'
        m.stage(rows, self.cache, out)
        self.assertEqual((out / 'grammar.ebnf').read_bytes(), self.ebnf)
        self.assertEqual((out / 'lexicon.tsv').read_bytes(), self.lex)
        self.assertEqual(len((out / 'SOURCES.tsv').read_text().splitlines()), 3)
        with self.assertRaises(FileExistsError):
            m.stage(rows, self.cache, out)

    def test_corrupt_cache_is_refused_and_preserved(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        blob = self.cache / 'blobs' / rows[0]['sha256']
        blob.write_bytes(b'tampered')
        with self.assertRaisesRegex(m.Refusal, 'SHA-256'):
            m.fetch(rows, self.cache)
        self.assertEqual(blob.read_bytes(), b'tampered')

    def test_modified_source_refused_without_publication(self):
        rows = m.read_manifest(self.manifest())
        (self.incoming / 'grammar').write_bytes(b'evil')
        with self.assertRaisesRegex(m.Refusal, 'SHA-256'):
            m.verify(rows, self.incoming, self.cache)
        self.assertFalse((self.cache / 'blobs' / rows[0]['sha256']).exists())

    def test_duplicate_id_and_unreviewed_metadata(self):
        for key, value in [('source_id', 'lexicon'), ('approval', 'REFERENCE_ONLY'),
                           ('license', 'NOASSERTION'), ('sha256', 'abc'),
                           ('max_bytes', '999999999999')]:
            bad = [self.rows[0].copy(), self.rows[1].copy()]
            bad[0][key] = value
            with self.subTest(key=key), self.assertRaises(m.Refusal):
                m.read_manifest(self.manifest(bad))

    def test_provider_pins_paths_and_urls(self):
        variants = [
            ('revision', 'main'), ('file', '../evil'), ('file', 'a\\b'),
            ('repository', '../repo'), ('rights_url', 'http://bad.example/a'),
            ('source_url', 'https://example.com'), ('format', 'JS_AUTO_RUN'),
        ]
        for key, value in variants:
            bad = [self.rows[0].copy()]
            bad[0][key] = value
            with self.subTest(key=key), self.assertRaises(m.Refusal):
                m.read_manifest(self.manifest(bad))

    def test_https_allowlist_and_ip_refusal(self):
        row = self.rows[0].copy()
        row.update(provider='HTTPS', repository='-', revision='RFC8259-2017',
                   source_url='https://www.rfc-editor.org/rfc/rfc8259.txt')
        self.assertEqual(m.read_manifest(self.manifest([row]))[0]['provider'], 'HTTPS')
        for url in ('http://www.rfc-editor.org/rfc/rfc8259.txt',
                    'https://127.0.0.1/rfc', 'https://localhost/rfc',
                    'https://example.com/data', 'https://www.rfc-editor.org:1234/a'):
            row['source_url'] = url
            with self.subTest(url=url), self.assertRaises(m.Refusal):
                m.read_manifest(self.manifest([row]))

    def test_kaggle_requires_numbered_version(self):
        row = self.rows[0].copy()
        row.update(provider='KAGGLE', revision='5', repository='someuser/spec-grammar')
        self.assertEqual(len(m.read_manifest(self.manifest([row]))), 1)
        row['revision'] = 'latest'
        with self.assertRaises(m.Refusal):
            m.read_manifest(self.manifest([row]))

    def test_non_m3_dialects_remain_reference_only(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        rows[0] = {**rows[0], 'format': 'ANTLR4_G4'}
        with self.assertRaisesRegex(m.Refusal, 'only an exact M3_EBNF'):
            m.stage(rows, self.cache, self.root / 'blocked')
        self.assertFalse((self.root / 'blocked').exists())

    def test_receipt_collision_refused(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        changed = self.rows[0].copy()
        changed['attribution'] = 'different provenance'
        with self.assertRaisesRegex(m.Refusal, 'different provenance'):
            m.admit(changed, self.incoming / 'grammar', self.cache)

    def test_batch_preflight_prevents_partial_publication_on_known_receipt_conflict(self):
        # The second row already has a conflicting receipt. The first row
        # must not be written before discovering this known contradiction.
        rows = m.read_manifest(self.manifest())
        (self.cache / 'receipts').mkdir(parents=True)
        (self.cache / 'receipts' / 'lexicon.tsv').write_text('old identity')
        with self.assertRaisesRegex(m.Refusal, 'different provenance'):
            m.verify(rows, self.incoming, self.cache)
        self.assertFalse((self.cache / 'blobs' / rows[0]['sha256']).exists())
        self.assertFalse((self.cache / 'receipts' / 'grammar.tsv').exists())

    def test_batch_preflight_refuses_late_corrupt_blob_without_first_link(self):
        rows = m.read_manifest(self.manifest())
        (self.cache / 'blobs').mkdir(parents=True)
        (self.cache / 'blobs' / rows[1]['sha256']).write_bytes(b'not correct')
        with self.assertRaisesRegex(m.Refusal, 'SHA-256'):
            m.verify(rows, self.incoming, self.cache)
        self.assertFalse((self.cache / 'blobs' / rows[0]['sha256']).exists())

    def test_provenance_collision_does_not_publish_orphan_blob(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        changed = rows[0].copy()
        replacement = b'not the same grammar'
        changed['sha256'] = hashlib.sha256(replacement).hexdigest()
        source = self.incoming / 'replacement'
        source.write_bytes(replacement)
        with self.assertRaisesRegex(m.Refusal, 'different provenance'):
            m.admit(changed, source, self.cache)
        self.assertFalse((self.cache / 'blobs' / changed['sha256']).exists())
        self.assertTrue((self.cache / 'blobs' / rows[0]['sha256']).exists())

    def test_global_aggregate_budget_and_row_count(self):
        # A valid individually bounded row must not inflate an unbounded batch.
        rows = []
        for i in range(m.MAX_SOURCES + 1):
            row = self.rows[0].copy()
            row['source_id'] = f'source{i}'
            row['max_bytes'] = str(1)
            rows.append(row)
        with self.assertRaisesRegex(m.Refusal, 'source count'):
            m.read_manifest(self.manifest(rows))
        rows = [self.rows[0].copy() for _ in range(5)]
        for i, row in enumerate(rows):
            row['source_id'] = f'budget{i}'
            row['max_bytes'] = str(m.MAX_BYTES)
        with self.assertRaisesRegex(m.Refusal, 'byte budget'):
            m.read_manifest(self.manifest(rows))
        self.assertEqual(len(m.read_manifest(self.manifest([self.rows[0]]))), 1)

    def test_casefold_identical_source_ids_refused_across_filesystems(self):
        rows = [self.rows[0].copy(), self.rows[1].copy()]
        rows[0]['source_id'] = 'Grammar'
        rows[1]['source_id'] = 'gRaMmAr'
        with self.assertRaisesRegex(m.Refusal, 'duplicate/invalid source ID'):
            m.read_manifest(self.manifest(rows))

    def test_malformed_manifest_encoding_refused(self):
        path = self.manifest()
        path.write_bytes(path.read_bytes() + b'\xff')
        with self.assertRaisesRegex(m.Refusal, 'valid UTF-8'):
            m.read_manifest(path)

    def test_symlinked_cache_directory_never_followed(self):
        rows = m.read_manifest(self.manifest())
        outside = self.root / 'outside'
        outside.mkdir()
        self.cache.mkdir()
        (self.cache / 'blobs').symlink_to(outside, target_is_directory=True)
        with self.assertRaisesRegex(m.Refusal, 'symlinked cache directory'):
            m.verify(rows, self.incoming, self.cache)
        self.assertEqual(list(outside.iterdir()), [])
        (self.cache / 'blobs').unlink()
        self.cache.rmdir()
        self.cache.symlink_to(outside, target_is_directory=True)
        with self.assertRaisesRegex(m.Refusal, 'symlinked cache directory'):
            m.verify(rows, self.incoming, self.cache)

    @staticmethod
    def make_fake_images(command, changed_fingerprint=False, broken_trailer=False):
        """Test the transport seals, not the real Java grammar parser."""
        fingerprint = b'a' * 64
        syntax_body = b'M3G1' + struct.pack('>I', 1) + fingerprint + bytes(32)
        full_fingerprint = (b'b' if changed_fingerprint else b'a') * 64
        full_body = (b'M3GR' + struct.pack('>I', 2) + bytes(32) +
                     struct.pack('>I', 64) + full_fingerprint.decode().encode('utf-16-be'))
        syntax = syntax_body + hashlib.sha256(syntax_body).digest()
        full = full_body + hashlib.sha256(full_body).digest()
        if broken_trailer:
            full = full[:-1] + bytes([full[-1] ^ 1])
        Path(command[-2]).write_bytes(syntax)
        Path(command[-1]).write_bytes(full)

    def test_compiler_handoff_uses_original_jdk_owner(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        staged = self.root / 'staged'
        m.stage(rows, self.cache, staged)
        with patch.object(m, '_cli', side_effect=self.make_fake_images) as cli:
            m.compile_stage(staged, 'value', 'java')
        command = cli.call_args.args[0]
        self.assertEqual(command[1:3],
            ['--module', 'java.base/jdk.m3.regexcursor.GrammarImageTool'])
        self.assertEqual(command[-3], 'value')
        self.assertTrue((staged / 'syntax.m3grammar').exists())
        self.assertTrue((staged / 'complete.m3image').exists())
        self.assertIn('m3.image.receipt.v2', (staged / 'COMPILED_IMAGES.tsv').read_text())
        with self.assertRaises(m.Refusal):
            m.compile_stage(staged, '../script')
        with self.assertRaisesRegex(m.Refusal, 'already exist'):
            m.compile_stage(staged, 'value')

    def test_published_images_have_offline_replay_verifier(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        staged = self.root / 'staged'
        m.stage(rows, self.cache, staged)
        with patch.object(m, '_cli', side_effect=self.make_fake_images):
            m.compile_stage(staged, 'value')
        m.verify_images(staged, 'value')
        # Verification depends only on the complete, staged immutable input
        # evidence. No cache, JDK image, network or compiler is consulted.
        import shutil
        shutil.rmtree(self.cache)
        m.verify_images(staged, 'value')
        import subprocess
        command = subprocess.run([sys.executable, '-I', str(Path(m.__file__)),
                                  'verify-images', str(staged), 'value'],
                                 capture_output=True, text=True, check=False)
        self.assertEqual(command.returncode, 0, command.stderr)

    def test_image_receipt_binds_start_rule_even_for_raw_grammar(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        staged = self.root / 'raw-stage'
        m.stage(rows, self.cache, staged)
        with patch.object(m, '_cli', side_effect=self.make_fake_images):
            m.compile_stage(staged, 'value')
        m.verify_images(staged, 'value')
        with self.assertRaisesRegex(m.Refusal, 'receipt'):
            m.verify_images(staged, 'other')

    def test_v1_image_receipt_requires_explicit_legacy_transport_opt_in(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        staged = self.root / 'legacy-stage'
        m.stage(rows, self.cache, staged)
        with patch.object(m, '_cli', side_effect=self.make_fake_images):
            m.compile_stage(staged, 'value')
        receipt = staged / 'COMPILED_IMAGES.tsv'
        lines = receipt.read_text().splitlines()
        header, cells = lines[0].split('\t'), lines[1].split('\t')
        self.assertEqual(cells[0], 'm3.image.receipt.v2')
        start_at = header.index('start_rule')
        del header[start_at]
        del cells[start_at]
        cells[0] = 'm3.image.receipt.v1'
        receipt.write_text('\t'.join(header) + '\n' + '\t'.join(cells) + '\n')
        with self.assertRaisesRegex(m.Refusal, 'receipt'):
            m.verify_images(staged, 'value')
        m.verify_images(staged, 'value', legacy_transport=True)
        # Old v1 receipts contain no start-rule identity; this opt-in makes
        # no claim that the requested start rule matches the emitted image.

    def test_published_images_refuse_artifact_and_receipt_drift(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        for item in ('syntax.m3grammar', 'complete.m3image',
                     'COMPILED_IMAGES.tsv', 'SOURCES.tsv', 'lexicon.tsv'):
            with self.subTest(item=item):
                staged = self.root / ('stage-' + item.replace('.', '-'))
                m.stage(rows, self.cache, staged)
                with patch.object(m, '_cli', side_effect=self.make_fake_images):
                    m.compile_stage(staged, 'value')
                victim = staged / item
                data = victim.read_bytes()
                victim.write_bytes(data + b'\x00')
                with self.assertRaises((m.Refusal, OSError)):
                    m.verify_images(staged, 'value')
        # A symlink to an unrelated manifest is never a valid provenance identity.
        staged = self.root / 'stage-symlink'
        m.stage(rows, self.cache, staged)
        with patch.object(m, '_cli', side_effect=self.make_fake_images):
            m.compile_stage(staged, 'value')
        receipt = staged / 'COMPILED_IMAGES.tsv'
        receipt.unlink()
        receipt.symlink_to(self.root / 'invalid')
        with self.assertRaisesRegex(m.Refusal, 'receipt'):
            m.verify_images(staged, 'value')

    def test_compiler_refuses_concurrent_stage_drift_before_publication(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        staged = self.root / 'staged'
        m.stage(rows, self.cache, staged)
        original_receipt = (staged / 'SOURCES.tsv').read_bytes()
        def changed_while_compiling(command):
            self.make_fake_images(command)
            (staged / 'SOURCES.tsv').write_bytes(original_receipt + b'# changed\n')
        with patch.object(m, '_cli', side_effect=changed_while_compiling):
            with self.assertRaisesRegex(m.Refusal, 'changed while compiling'):
                m.compile_stage(staged, 'value')
        for output in ('syntax.m3grammar', 'complete.m3image', 'COMPILED_IMAGES.tsv'):
            self.assertFalse((staged / output).exists())

    def test_compiled_receipt_binds_private_source_not_mutable_caller(self):
        rows, staged, _ = self.abnf_row_and_stage()
        with patch.object(m, '_cli', side_effect=self.make_fake_images):
            m.compile_stage(staged, 'start')
        m.verify_images(staged, 'start')
        record = (staged / 'COMPILED_IMAGES.tsv').read_text().splitlines()[1].split('\t')
        self.assertEqual(record[1], hashlib.sha256((staged / 'SOURCES.tsv').read_bytes()).hexdigest())
        # The staged original remains the only available grammar source.
        with patch.object(m, '_cli', side_effect=AssertionError('must not run')):
            m.verify_images(staged, 'start')

    def test_compiler_refuses_corrupt_or_mismatched_images(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        for defect in ('trailer', 'fingerprint'):
            staged = self.root / ('staged-' + defect)
            m.stage(rows, self.cache, staged)
            def simulate(command):
                self.make_fake_images(command, changed_fingerprint=(defect == 'fingerprint'),
                                      broken_trailer=(defect == 'trailer'))
            with self.subTest(defect=defect):
                with patch.object(m, '_cli', side_effect=simulate):
                    with self.assertRaises(m.Refusal):
                        m.compile_stage(staged, 'value')
                self.assertFalse((staged / 'syntax.m3grammar').exists())
                self.assertFalse((staged / 'complete.m3image').exists())
                self.assertFalse((staged / 'COMPILED_IMAGES.tsv').exists())

    def test_compiler_will_not_overwrite_dangling_symlink(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        staged = self.root / 'staged'
        m.stage(rows, self.cache, staged)
        (staged / 'syntax.m3grammar').symlink_to(self.root / 'do-not-touch')
        with patch.object(m, '_cli', side_effect=AssertionError('JDK must not run')):
            with self.assertRaisesRegex(m.Refusal, 'already exist'):
                m.compile_stage(staged, 'value')
        self.assertFalse((self.root / 'do-not-touch').exists())

    def test_compiler_rechecks_staged_grammar_bytes(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        staged = self.root / 'staged'
        m.stage(rows, self.cache, staged)
        (staged / 'grammar.ebnf').write_bytes(b'mutated source')
        with patch.object(m, '_cli', side_effect=AssertionError('compiler must not run')):
            with self.assertRaisesRegex(m.Refusal, 'SHA-256'):
                m.compile_stage(staged, 'value')

    def test_hf_provider_invokes_commit_pinned_cli(self):
        row = self.rows[0].copy()
        row['provider'] = 'HF_DATASET'
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            def cli(command):
                self.assertEqual(command[:4], ['hf', 'download', row['repository'], row['file']])
                self.assertEqual(command[command.index('--revision') + 1], row['revision'])
                output = root / row['file']
                output.parent.mkdir(parents=True)
                output.write_bytes(self.ebnf)
            with patch.object(m, '_cli', side_effect=cli):
                self.assertEqual(m._fetch(row, root).read_bytes(), self.ebnf)

    def test_kaggle_exact_zip_entry_and_duplicate_refusal(self):
        row = self.rows[0].copy()
        row.update(provider='KAGGLE', revision='2', file='spec/grammar.ebnf')
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            def cli(command):
                self.assertEqual(command[3], row['repository'] + '/2')
                with ZipFile(root / 'download.zip', 'w') as archive:
                    archive.writestr('spec/grammar.ebnf', self.ebnf)
                    archive.writestr('../do-not-extract', 'bad')
            with patch.object(m, '_cli', side_effect=cli):
                self.assertEqual(m._fetch(row, root).read_bytes(), self.ebnf)
            (root / 'payload').unlink()
            with warnings.catch_warnings():
                warnings.simplefilter('ignore', UserWarning)
                with ZipFile(root / 'download.zip', 'w') as archive:
                    archive.writestr('spec/grammar.ebnf', self.ebnf)
                    archive.writestr('spec/grammar.ebnf', self.ebnf)
            with patch.object(m, '_cli'):
                with self.assertRaisesRegex(m.Refusal, 'duplicate'):
                    m._fetch(row, root)

    def test_github_url_is_commit_scoped(self):
        row = self.rows[0]
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            def http(source, url, dest):
                self.assertIn('/' + row['revision'] + '/', url)
                self.assertTrue(url.startswith('https://raw.githubusercontent.com/'))
                dest.write_bytes(self.ebnf)
            with patch.object(m, '_http', side_effect=http):
                self.assertEqual(m._fetch(row, root).read_bytes(), self.ebnf)

    def test_cross_host_redirect_refused(self):
        redirects = m._PinnedRedirects('www.rfc-editor.org')
        with self.assertRaisesRegex(m.Refusal, 'cross-host'):
            redirects.redirect_request(None, None, 302, 'redirect', {},
                                       'https://example.com/remote')
        with self.assertRaises(m.Refusal):
            redirects.redirect_request(None, None, 302, 'redirect', {},
                                       'http://www.rfc-editor.org/unsafe')

    def test_stage_rejects_modified_receipt(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        receipt = self.cache / 'receipts' / 'grammar.tsv'
        receipt.write_text('corrupt', encoding='utf-8')
        with self.assertRaisesRegex(m.Refusal, 'receipt'):
            m.stage(rows, self.cache, self.root / 'output')
        self.assertFalse((self.root / 'output').exists())

    def test_approved_antlr_source_emits_only_review_candidates(self):
        source = b"lexer grammar T; TRUE: 'true'; FALSE: 'false'; WS: [ \t]+ -> skip;"
        self.rows = [self.row('grammar', 'ANTLR4_G4', source)]
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        output = self.root / 'antlr-candidates.json'
        m.adapt_antlr(rows, self.cache, output)
        document = __import__('json').loads(output.read_text(encoding='utf-8'))
        self.assertEqual(document['status'], 'REFERENCE_ONLY')
        self.assertEqual([v['name'] for v in document['literal_candidates']],
                         ['TRUE', 'FALSE'])
        self.assertFalse(document['all_declarations_are_isolated_literals'])
        with self.assertRaisesRegex(m.Refusal, 'only an exact M3_EBNF'):
            m.stage(rows, self.cache, self.root / 'refused-stage')

    def test_antlr_cli_under_isolated_python(self):
        import subprocess
        source = b"lexer grammar T; YES:'yes'; NO:'no';"
        self.rows = [self.row('grammar', 'ANTLR4_G4', source)]
        manifest = self.manifest()
        rows = m.read_manifest(manifest)
        m.verify(rows, self.incoming, self.cache)
        out = self.root / 'candidate.json'
        script = Path(m.__file__)
        completed = subprocess.run([sys.executable, '-I', str(script), 'adapt-antlr',
                                    str(manifest), str(self.cache), str(out)],
                                   capture_output=True, text=True, check=False)
        self.assertEqual(completed.returncode, 0, completed.stderr)
        self.assertEqual(__import__('json').loads(out.read_text())['source_id'],
                         'grammar')

    def test_antlr_receipt_mutation_refused(self):
        self.rows = [self.row('grammar', 'ANTLR4_G4', b"lexer grammar T; X:'x';")]
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        (self.cache / 'receipts' / 'grammar.tsv').write_text('tampered', encoding='utf-8')
        with self.assertRaisesRegex(m.Refusal, 'altered ANTLR source receipt'):
            m.adapt_antlr(rows, self.cache, self.root / 'never-created.json')

    def abnf_row_and_stage(self):
        source = (b'start = %s"BEGIN" %s":" choice %s";"\n'
                  b'choice = %s"yes" / %s"no"\n')
        self.rows = [self.row('grammar', 'RFC_ABNF', source)]
        manifest = self.manifest()
        rows = m.read_manifest(manifest)
        m.verify(rows, self.incoming, self.cache)
        staged = self.root / 'derived'
        m.adapt_abnf(rows, self.cache, staged, 'START')
        return rows, staged, manifest

    def test_abnf_derived_stage_holds_source_and_deterministic_outputs(self):
        rows, staged, _ = self.abnf_row_and_stage()
        self.assertEqual((staged / 'source.abnf').read_bytes(),
                         (self.incoming / 'grammar').read_bytes())
        self.assertEqual((staged / 'grammar.ebnf').read_bytes(),
                         b'choice = "yes" | "no";\nstart = "BEGIN", ":", choice, ";";\n')
        self.assertIn(b'\tBEGIN\n', (staged / 'lexicon.tsv').read_bytes())
        receipt = (staged / 'DERIVATION.tsv').read_text().splitlines()
        self.assertEqual(receipt[0].split('\t'), list(m.DERIVATION_HEADER))
        self.assertEqual(receipt[1].split('\t')[0], 'm3.abnf.literal-subset.v1')
        self.assertEqual(len(m.read_manifest(staged / 'SOURCES.tsv')), 1)
        with self.assertRaises(FileExistsError):
            m.adapt_abnf(rows, self.cache, staged, 'start')

    def test_abnf_derived_replay_into_original_m3jdk_image_tool(self):
        _, staged, _ = self.abnf_row_and_stage()
        with patch.object(m, '_cli', side_effect=self.make_fake_images) as jdk:
            m.compile_stage(staged, 'start', 'java')
        command = jdk.call_args.args[0]
        self.assertEqual(command[1:3],
                         ['--module', 'java.base/jdk.m3.regexcursor.GrammarImageTool'])
        self.assertEqual(command[-3], 'start')
        self.assertEqual((staged / 'complete.m3image').read_bytes()[:4], b'M3GR')
        self.assertEqual(len((staged / 'COMPILED_IMAGES.tsv').read_text().splitlines()), 2)

    def test_abnf_source_mutation_after_staging_refused(self):
        _, staged, _ = self.abnf_row_and_stage()
        (staged / 'source.abnf').write_text('start = %s"wrong"')
        with patch.object(m, '_cli', side_effect=AssertionError('must not compile')):
            with self.assertRaisesRegex(m.Refusal, 'SHA-256'):
                m.compile_stage(staged, 'start')
        self.assertFalse((staged / 'complete.m3image').exists())

    def test_abnf_derivation_mutation_refused(self):
        for corrupt in ('grammar.ebnf', 'lexicon.tsv', 'DERIVATION.tsv'):
            with self.subTest(corrupt=corrupt):
                _, staged, _ = self.abnf_row_and_stage() if not (self.root / 'derived').exists() else self._reset_stage()
                (staged / corrupt).write_bytes(b'mutated')
                with patch.object(m, '_cli', side_effect=AssertionError('must not compile')):
                    with self.assertRaisesRegex(m.Refusal, 'derived grammar source drift'):
                        m.compile_stage(staged, 'start')
                self.assertFalse((staged / 'syntax.m3grammar').exists())

    def _reset_stage(self):
        import shutil
        shutil.rmtree(self.root / 'derived')
        rows = m.read_manifest(self.manifest())
        m.adapt_abnf(rows, self.cache, self.root / 'derived', 'start')
        return rows, self.root / 'derived', self.root / 'approval.tsv'

    def test_abnf_wrong_start_rule_refused(self):
        _, staged, _ = self.abnf_row_and_stage()
        with patch.object(m, '_cli', side_effect=AssertionError('must not compile')):
            with self.assertRaisesRegex(m.Refusal, 'derived grammar source drift'):
                m.compile_stage(staged, 'choice')
        self.assertFalse((staged / 'syntax.m3grammar').exists())

    def test_abnf_missing_receipt_blocks_adapter(self):
        rows, staged, _ = self.abnf_row_and_stage()
        (self.cache / 'receipts' / 'grammar.tsv').write_bytes(b'bad')
        with self.assertRaisesRegex(m.Refusal, 'altered ABNF source receipt'):
            m.adapt_abnf(rows, self.cache, self.root / 'rejected', 'start')
        self.assertFalse((self.root / 'rejected').exists())

    def test_real_java_base_patch_command_is_explicit_and_opt_in(self):
        _, staged, _ = self.abnf_row_and_stage()
        patches = self.root / 'java-base-classes'
        patches.mkdir()
        with patch.object(m, '_cli', side_effect=self.make_fake_images) as cli:
            m.compile_stage(staged, 'start', 'java', patches)
        invocation = cli.call_args.args[0]
        self.assertEqual(invocation[0:2], ['java', '--patch-module'])
        self.assertEqual(invocation[2], 'java.base=' + str(patches.resolve()))
        self.assertEqual(invocation[3:5],
                         ['--module', 'java.base/jdk.m3.regexcursor.GrammarImageTool'])

    def test_unsafe_or_missing_java_base_patch_refused(self):
        _, staged, _ = self.abnf_row_and_stage()
        with patch.object(m, '_cli', side_effect=AssertionError('must not run')):
            with self.assertRaisesRegex(m.Refusal, 'patch directory'):
                m.compile_stage(staged, 'start', 'java', self.root / 'absent')
        self.assertFalse((staged / 'complete.m3image').exists())
        target = self.root / 'real-classes'
        target.mkdir()
        alias = self.root / 'class-link'
        alias.symlink_to(target, target_is_directory=True)
        with patch.object(m, '_cli', side_effect=AssertionError('must not run')):
            with self.assertRaisesRegex(m.Refusal, 'patch directory'):
                m.compile_stage(staged, 'start', 'java', alias)

    def test_abnf_compiler_malformed_images_leave_no_partial_outputs(self):
        _, staged, _ = self.abnf_row_and_stage()
        def broken(command):
            self.make_fake_images(command, changed_fingerprint=True)
        with patch.object(m, '_cli', side_effect=broken):
            with self.assertRaisesRegex(m.Refusal, 'fingerprint'):
                m.compile_stage(staged, 'start')
        self.assertFalse((staged / 'syntax.m3grammar').exists())
        self.assertFalse((staged / 'complete.m3image').exists())

    def test_abnf_cli_under_isolated_python(self):
        import subprocess
        rows, staged, manifest = self.abnf_row_and_stage()
        script = Path(m.__file__)
        target = self.root / 'cli-derived'
        run = subprocess.run([sys.executable, '-I', str(script), 'adapt-abnf',
                              str(manifest), str(self.cache), str(target), 'start'],
                             capture_output=True, text=True, check=False)
        self.assertEqual(run.returncode, 0, run.stderr)
        self.assertEqual((target / 'grammar.ebnf').read_bytes(),
                         (staged / 'grammar.ebnf').read_bytes())

    def test_abnf_unsupported_syntax_does_not_create_staging(self):
        source = b'start = 1*3ALPHA\n'
        self.rows = [self.row('grammar', 'RFC_ABNF', source)]
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        with self.assertRaisesRegex(m.Refusal, 'ABNF literal subset refused'):
            m.adapt_abnf(rows, self.cache, self.root / 'unsupported', 'start')
        self.assertFalse((self.root / 'unsupported').exists())

    def test_verify_preflights_whole_batch(self):
        rows = m.read_manifest(self.manifest())
        (self.incoming / 'lexicon').write_bytes(b'corrupted second source')
        with self.assertRaises(m.Refusal):
            m.verify(rows, self.incoming, self.cache)
        self.assertFalse((self.cache / 'blobs').exists())

    def test_symlinks_not_admitted(self):
        rows = m.read_manifest(self.manifest())
        (self.incoming / 'grammar').unlink()
        (self.incoming / 'grammar').symlink_to(self.incoming / 'lexicon')
        with self.assertRaises(m.Refusal):
            m.verify(rows, self.incoming, self.cache)
        (self.incoming / 'grammar').unlink()
        (self.incoming / 'grammar').write_bytes(self.ebnf)
        m.verify(rows, self.incoming, self.cache)
        receipt = self.cache / 'receipts' / 'grammar.tsv'
        receipt.unlink()
        receipt.symlink_to(self.cache / 'receipts' / 'lexicon.tsv')
        with self.assertRaisesRegex(m.Refusal, 'symlinked cache receipt'):
            m.verify(rows, self.incoming, self.cache)

    def test_no_download_on_verified_cache_hit(self):
        rows = m.read_manifest(self.manifest())
        m.verify(rows, self.incoming, self.cache)
        with patch.object(m, '_fetch', side_effect=AssertionError('network')):
            m.fetch(rows, self.cache)


if __name__ == '__main__':
    unittest.main()
