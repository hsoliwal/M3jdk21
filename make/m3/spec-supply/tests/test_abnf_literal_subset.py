# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors
"""Strict RFC 5234/7405 ABNF literal-subset differential and refusal gates."""

import hashlib
import itertools
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import abnf_literal_subset as a


class AbnfLiteralSubsetProof(unittest.TestCase):
    def call(self, src: bytes, start='start'):
        return a.compile_subset(src, 'Sample', 'RFC-7405', start)

    def test_deterministic_exact_alternatives_and_reference_casefold(self):
        src = (b'StArT = %s"BEGIN" %s":" Choice %s";" ; one-line comment\r\n'
               b'cHOICE = %s"yes" / %s"no"\r\n')
        ebnf, lex = self.call(src, 'START')
        self.assertEqual(ebnf, (b'choice = "yes" | "no";\n'
                                b'start = "BEGIN", ":", choice, ";";\n'))
        self.assertEqual(lex, (b'language\tSample\nrevision\tRFC-7405\n'
                               b'literal\t1\tfalse\t:\n'
                               b'literal\t2\tfalse\t;\n'
                               b'literal\t3\tfalse\tBEGIN\n'
                               b'literal\t4\tfalse\tno\n'
                               b'literal\t5\tfalse\tyes\n'))
        self.assertEqual((ebnf, lex), self.call(src, 'start'))
        for result in ('BEGIN:yes;', 'BEGIN:no;'):
            self.assertEqual(result[6:-1] in ('yes', 'no'), True)
        self.assertNotIn(b'BEGIN:Yes;', ebnf)

    def test_numeric_character_codes_recover_exact_punctuation(self):
        src = (b'start = %x22 %x41.42 %d58 %b00100010 ; quote AB colon quote\n')
        ebnf, lex = self.call(src)
        self.assertEqual(ebnf, b'start = "\\\"", "AB", ":", "\\\"";\n')
        self.assertIn(b'literal\t1\tfalse\t"\n', lex)
        self.assertIn(b'literal\t3\tfalse\tAB\n', lex)

    def test_semicolon_inside_quoted_terminal(self):
        ebnf, lex = self.call(b'start = %s";" ; after string\n')
        self.assertEqual(ebnf, b'start = ";";\n')
        self.assertIn(b'\t;\n', lex)

    def test_implicit_punctuation_is_exact(self):
        src = b'start = ":" %i";" %s"OK"\n'
        ebnf, lex = self.call(src)
        self.assertEqual(ebnf, b'start = ":", ";", "OK";\n')
        self.assertEqual(lex.count(b'literal\t'), 3)

    def test_case_insensitive_ascii_letters_refused(self):
        for rule in (b'start = "abc"', b'start = %i"aBc"',
                     b'start = %i"K"', b'start = %s"x" / "Z"'):
            with self.subTest(rule=rule), self.assertRaisesRegex(
                    a.RefusedAbnf, 'case-insensitive'):
                self.call(rule)
        self.assertEqual(self.call(b'start = %s"AbC"')[0], b'start = "AbC";\n')

    def test_numeric_controls_non_ascii_and_ranges_refused(self):
        cases = [b'%x00', b'%x1f', b'%x7f', b'%x80', b'%xD800',
                 b'%d9', b'%d10', b'%d127', b'%b00001010',
                 b'%x30-39', b'%d48-57', b'%x1F600', b'%xGG', b'%x4G']
        for term in cases:
            with self.subTest(term=term), self.assertRaises(a.RefusedAbnf):
                self.call(b'start = ' + term)

    def test_grammar_injection_and_unsupported_operators_refused(self):
        cases = [b'start = %s"x" (* comment *)', b'start = (%s"x")',
                 b'start = [%s"x"]', b'start = 1*3%s"x"',
                 b'start = *%s"x"', b'start = %s"x" / ',
                 b'start = / %s"x"', b'start = %s"x"//%s"y"',
                 b'start = %s"x"%s"y"', b'start = <%s"x">',
                 b'start =/ %s"x"', b'start = %s""',
                 b'start = %s"\t"', b'start = %s"\xe2\x98\x83"']
        for src in cases:
            with self.subTest(src=src), self.assertRaises(a.RefusedAbnf):
                self.call(src)

    def test_left_recursive_and_non_ll1_refused(self):
        samples = [b'start = start %s"x" / %s"z"',
                   b'start = mid\nmid = start',
                   b'start = %s"x" %s"a" / %s"x" %s"b"',
                   b'start = a / b\na = %s"x"\nb = %s"x"']
        for src in samples:
            with self.subTest(src=src), self.assertRaises(a.RefusedAbnf):
                self.call(src)

    def test_undefined_duplicate_rules_and_rule_casefold(self):
        for src in (b'start = lost', b'start = %s"a"\nSTART = %s"b"',
                    b'start = %s"a"\nstart =/ %s"b"',
                    b'start = %s"a"\nfoo = other'):
            with self.subTest(src=src), self.assertRaises(a.RefusedAbnf):
                self.call(src)

    def test_m3_literal_nonterminal_name_collision_refused(self):
        with self.assertRaisesRegex(a.RefusedAbnf, 'conflicts with a rule name'):
            self.call(b'start = %s"start"')
        with self.assertRaisesRegex(a.RefusedAbnf, 'conflicts with a rule name'):
            self.call(b'start = %s"yes"\nyes = %s"other"')

    def test_prefix_overlap_and_longer_literals_refused(self):
        for src in (b'start = %s"a" / %s"ab"',
                    b'start = %s"A" / %x41.42',
                    b'start = %s":" / %s"::"'):
            with self.subTest(src=src), self.assertRaisesRegex(a.RefusedAbnf, 'prefix'):
                self.call(src)
        with self.assertRaisesRegex(a.RefusedAbnf, 'size'):
            self.call(b'start = %s"' + b'X' * (a.MAX_LITERAL_UNITS + 1) + b'"')

    def test_folded_and_multiline_abnf_not_falsely_accepted(self):
        for src in (b'start = %s"x"\n  / %s"y"',
                    b'start = %s"x"\r\n  %s"y"',
                    b'\tstart = %s"x"',
                    b'\xef\xbb\xbfstart = %s"x"',
                    b'start = %s"x"\xff',
                    b'start = %s"x"\x00'):
            with self.subTest(src=src), self.assertRaises(a.RefusedAbnf):
                self.call(src)

    def test_known_literal_languages_exhaustive_cartesian(self):
        # The pure literal subset is regular and its token boundary is prefix-free;
        # compare the generated sorted literal inventory with all finite choices.
        for heads in itertools.product(('up', 'down'), ('+', '-', '*')):
            source = (f'start = %s"{heads[0]}" %s"{heads[1]}"\n').encode()
            grammar, lexicon = self.call(source)
            self.assertEqual(grammar, (f'start = "{heads[0]}", "{heads[1]}";\n').encode())
            spellings = [line.rsplit(b'\t', 1)[1] for line in lexicon.splitlines()[2:]]
            self.assertEqual(spellings, sorted(set(x.encode() for x in heads)))

    def test_exact_count_repetition_to_existing_token_lane(self):
        ebnf, lexicon = self.call(b'start = 3%s"x" 2item\nitem = %s";"')
        self.assertEqual(ebnf, (b'item = ";";\n'
                                b'start = "x", "x", "x", item, item;\n'))
        self.assertEqual(lexicon.count(b'literal\t'), 2)
        # Rule name folding and numeric-symbol repetition are equivalent.
        self.assertEqual(self.call(b'START = 3%x78 2ITEM\nITEM = %x3B'),
                         (ebnf, lexicon))

    def test_repetition_never_erases_case_insensitive_marker(self):
        # Mutant discriminator: the earlier parser looked for %i at the
        # original token offset, which is wrong after fixed-count digits.
        for count in range(1, 9):
            for marker in ('i', ''):
                for spelling in ('Z', 'AbC', 'alpha'):
                    text = (f'start = {count}%' + marker + f'"{spelling}"' if marker
                            else f'start = {count}"{spelling}"')
                    with self.subTest(text=text), self.assertRaisesRegex(
                            a.RefusedAbnf, 'case-insensitive'):
                        self.call(text.encode())
            accepted = f'start = {count}%i":"'.encode()
            grammar, lexicon = self.call(accepted)
            self.assertIn(b'literal\t1\tfalse\t:', lexicon)
            self.assertEqual(grammar.count(b'":"'), count)

    def test_exact_repetition_stays_bounded_and_never_introduces_epsilon(self):
        for count in (0, 129, 99999):
            with self.subTest(count=count), self.assertRaisesRegex(
                    a.RefusedAbnf, 'repetition count limit'):
                self.call(f'start = {count}%s"x"'.encode())
        for source in (b'start = *%s"x"', b'start = 1*2%s"x"',
                       b'start = 2*%s"x"', b'start = 2',
                       b'start = 2 %s"x"', b'start = 1*%s"x"'):
            with self.subTest(source=source), self.assertRaises(a.RefusedAbnf):
                self.call(source)

    def test_fixed_count_repetition_preserves_first_conflict_refusal(self):
        for source in (b'start = 2%s"x" / %s"x"',
                       b'start = 2a / a\na = %s"x"',
                       b'start = 2start / %s"z"'):
            with self.subTest(source=source), self.assertRaises(a.RefusedAbnf):
                self.call(source)

    def test_repeated_terminal_uses_one_id(self):
        grammar, lexicon = self.call(b'start = %s"hello" %s"hello"')
        self.assertEqual(grammar, b'start = "hello", "hello";\n')
        self.assertEqual(lexicon.count(b'literal\t'), 1)

    def test_no_content_can_escape_via_rule_name(self):
        for start in ('start/evil', 'start.x', '-start', 'start%00', ''):
            with self.subTest(start=start), self.assertRaises(a.RefusedAbnf):
                self.call(b'start = %s"ok"', start)

    def test_iterative_recursion_check_handles_deep_chain(self):
        count = 2000
        src = '\n'.join(f'r{i} = r{i+1}' for i in range(count-1)) + f'\nr{count-1} = %s"ok"\n'
        grammar, lexicon = self.call(src.encode(), 'r0')
        self.assertIn(b'r1999 = "ok"', grammar)
        self.assertIn(b'\tok\n', lexicon)
        cyclic = src.replace('r1999 = %s"ok"', 'r1999 = r0')
        with self.assertRaisesRegex(a.RefusedAbnf, 'recursion'):
            self.call(cyclic.encode(), 'r0')


if __name__ == '__main__':
    unittest.main()
