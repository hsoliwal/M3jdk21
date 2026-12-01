# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors
import hashlib
import json
from pathlib import Path
import sys
import tempfile
import unittest
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import antlr_literal_candidates as a


class AntlrLiteralCandidateProof(unittest.TestCase):
    def test_combined_grammar_quoted_punctuation_and_escaped_characters(self):
        src = (b"grammar JSON;\njson: item; // ignored parser\n"
               b"TRUE: 'true'; FALSE: 'false'; LBRACE: '{'; RBRACE: '}';\n"
               b"COLON: ':'; QUOTE: '\\''; BS: '\\\\';"
               b"OMEGA: '\\u03a9'; PAIR: 'a' 'b';\n"
               b"WS: [ \\t\\n]+ -> skip;\n")
        report = a.extract(src)
        self.assertEqual(report['status'], 'REFERENCE_ONLY')
        self.assertFalse(report['all_declarations_are_isolated_literals'])
        self.assertEqual({r['name']: r['spelling'] for r in report['literal_candidates']},
            {'TRUE': 'true', 'FALSE': 'false', 'LBRACE': '{', 'RBRACE': '}',
             'COLON': ':', 'QUOTE': "'", 'BS': '\\', 'OMEGA': 'Ω', 'PAIR': 'ab'})
        self.assertEqual([r['reason'] for r in report['ignored_rules']],
                         ['parser rule', 'not an isolated literal rule'])

    def test_comments_and_semicolons_are_not_rules(self):
        source = b"lexer grammar X; /* T: 'wrong'; */ A:';'; // B: 'wrong';\n C: 'c' /* xx; */;"
        report = a.extract(source)
        self.assertEqual([r['spelling'] for r in report['literal_candidates']], [';', 'c'])
        self.assertTrue(report['all_declarations_are_isolated_literals'])

    def test_refuses_prequel_actions_modes_and_ambiguities(self):
        cases = [b"lexer grammar X; mode M; A:'a';",
                 b"lexer grammar X; @members { code(); } A:'a';",
                 b"lexer grammar X; options {caseInsensitive=true;} A:'a';",
                 b"lexer grammar X; A:'a'; B:'a';",
                 b"lexer grammar X; A:'a'; A:'b';",
                 b"parser grammar X; A:'a';",
                 b"lexer grammar X; A:'a'; import Z;",
                 b"lexer grammar X; A:'a'; XXX;",
                 b"lexer grammar X; A:'a'",
                 b"lexer grammar X; A:'a'; /* unterminated",
                 b"lexer grammar X; A:'a'; \xff"]
        for src in cases:
            with self.subTest(src=src), self.assertRaises(a.RejectedGrammar):
                a.extract(src)

    def test_non_literal_and_fragments_are_never_promoted(self):
        src = b"lexer grammar X; fragment A:'a'; NUMBER: [0-9]+; FOO: 'foo'|'bar'; Q: 'q';"
        result = a.extract(src)
        self.assertEqual([r['name'] for r in result['literal_candidates']], ['Q'])
        self.assertFalse(result['all_declarations_are_isolated_literals'])
        self.assertEqual(len(result['ignored_rules']), 3)

    def test_bounds_and_unicode_escapes(self):
        with self.assertRaises(a.RejectedGrammar): a.extract(b'a' * (a.MAX_GRAMMAR_BYTES + 1))
        with self.assertRaises(a.RejectedGrammar): a.extract(b'lexer grammar X; A: \'\\uZZZZ\';')
        with self.assertRaises(a.RejectedGrammar): a.extract(b'lexer grammar X; A: [a-z]+;')
        self.assertEqual(a._literal_sequence("'\\u263a'"), '☺')
        self.assertIsNone(a._literal_sequence("'a' | 'b'"))
        self.assertIsNone(a._literal_sequence("'a'+"))
        self.assertIsNone(a._literal_sequence("'\\u{1f600}'"))

    def test_ignored_character_sets_do_not_hide_comment_markers(self):
        source = b"lexer grammar X; CHARSET: [/';{}]+; TRUE: 'true';"
        report = a.extract(source)
        self.assertEqual([r['name'] for r in report['literal_candidates']], ['TRUE'])
        self.assertEqual(report['ignored_rules'][0]['declaration'], 'CHARSET')

    def test_exact_utf16_dedupe_and_length_budget(self):
        source = ("lexer grammar X; FACE:'😀'; ALIAS:'\\uD83D\\uDE00';").encode()
        with self.assertRaisesRegex(a.RejectedGrammar, 'duplicate exact token spelling'):
            a.extract(source)
        self.assertIsNone(a._literal_sequence("'" + '😀' * 2049 + "'"))
        self.assertEqual(a._literal_sequence("'" + '😀' * 2048 + "'"), '😀' * 2048)

    def test_source_sealed_create_only_candidate(self):
        src = b"lexer grammar X; TRUE:'true'; FALSE:'false';"
        row = {'format': 'ANTLR4_G4', 'sha256': hashlib.sha256(src).hexdigest(),
               'source_id': 'grammar', 'language': 'Test', 'language_version': 'v1',
               'repository': 'org/grammar', 'revision': 'a'*40,
               'license': 'Apache-2.0', 'attribution': 'Original authors',
               'rights_url': 'https://github.com/org/grammar'}
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / 'candidate.json'
            result = a.publish(src, row, output)
            self.assertEqual(json.loads(output.read_text())['source_sha256'], row['sha256'])
            self.assertEqual(result['status'], 'REFERENCE_ONLY')
            previous = output.read_bytes()
            with self.assertRaises(a.RejectedGrammar): a.publish(src, row, output)
            self.assertEqual(output.read_bytes(), previous)
            with self.assertRaises(a.RejectedGrammar):
                a.publish(src + b' ', row, Path(directory) / 'unwritten.json')
            self.assertFalse((Path(directory) / 'unwritten.json').exists())


if __name__ == '__main__': unittest.main()
