# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors
"""Conservative ANTLR4 fixed-token candidate harvest, never an authoritative lexer.

This parser recognizes only isolated top-level lexer rules whose entire body is
one or more adjacent single-quoted string literals. Non-literal rules, parser
rules, fragments, and commands are *not* translated. Prequels that could change
lexer semantics (imports, actions, options, modes, channels) fail closed.

The output is a source-bound REVIEW CANDIDATE. It never assigns M3 token IDs,
registers a runtime grammar, or invokes downloaded grammar code.
"""

from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import re
import tempfile

MAX_GRAMMAR_BYTES = 1_048_576
MAX_RULES = 4096
MAX_TERMINAL_UNITS = 4096
HEADER = re.compile(r'(lexer\s+grammar|grammar)\s+([A-Za-z_][A-Za-z_0-9]*)\Z')
LEXER = re.compile(r'(?:(fragment)\s+)?([A-Z][A-Z_0-9]*)\s*:\s*(.*)\Z', re.DOTALL)
PARSER = re.compile(r'[a-z][a-zA-Z0-9_]*\s*:', re.DOTALL)


class RejectedGrammar(ValueError):
    """Unsupported or potentially contextual ANTLR declaration."""


def _statements(source: str) -> list[str]:
    """Scan comments/quotes/character-sets before recognizing top-level ';'."""
    statements: list[str] = []
    current: list[str] = []
    index = 0
    char_set = False
    while index < len(source):
        char = source[index]
        next_ch = source[index + 1] if index + 1 < len(source) else ''
        if char_set:
            current.append(char)
            if char == '\\':
                if index + 1 == len(source):
                    raise RejectedGrammar('unfinished character set escape')
                index += 1
                current.append(source[index])
            elif char == ']':
                char_set = False
            index += 1
            continue
        if char == '/' and next_ch == '/':
            index += 2
            while index < len(source) and source[index] not in '\r\n':
                index += 1
            current.append(' ')
            continue
        if char == '/' and next_ch == '*':
            end = source.find('*/', index + 2)
            if end < 0:
                raise RejectedGrammar('unterminated block comment')
            index = end + 2
            current.append(' ')
            continue
        if char == "'":
            begin = index
            index += 1
            while index < len(source):
                if source[index] == '\\':
                    index += 2
                elif source[index] == "'":
                    index += 1
                    break
                else:
                    index += 1
            else:
                raise RejectedGrammar('unterminated ANTLR literal')
            current.append(source[begin:index])
            continue
        if char == '[':
            char_set = True
        elif char == ']' and char_set:
            char_set = False
        elif char in '{}@' and not char_set:
            # Options/actions/embedded code and grammars with lexical commands
            # altering recognition must not pass the bounded adapter.
            raise RejectedGrammar('semantic prequel or grammar action not supported')
        if char == ';' and not char_set:
            text = ''.join(current).strip()
            if not text:
                raise RejectedGrammar('empty grammar declaration')
            statements.append(text)
            current.clear()
            if len(statements) > MAX_RULES + 1:
                raise RejectedGrammar('grammar rule budget')
        else:
            current.append(char)
        index += 1
    if char_set or ''.join(current).strip():
        raise RejectedGrammar('unterminated grammar declaration')
    return statements


def _literal_sequence(rhs: str) -> str | None:
    """Accept only a series of quoted literals, no alternatives or modifiers."""
    length = len(rhs)
    position = 0
    pieces: list[str] = []
    utf16_units = 0
    while True:
        while position < length and rhs[position].isspace():
            position += 1
        if position == length:
            break
        if rhs[position] != "'":
            return None
        position += 1
        chars: list[str] = []
        while position < length and rhs[position] != "'":
            c = rhs[position]
            if c == '\\':
                position += 1
                if position == length:
                    return None
                escape = rhs[position]
                known = {'n': '\n', 'r': '\r', 't': '\t', 'b': '\b', 'f': '\f',
                         "'": "'", '\\': '\\'}
                if escape in known:
                    c = known[escape]
                elif escape == 'u':
                    digits = rhs[position + 1:position + 5]
                    if len(digits) != 4 or not re.fullmatch('[0-9a-fA-F]{4}', digits):
                        return None
                    c = chr(int(digits, 16))
                    position += 4
                else:
                    return None
            chars.append(c)
            utf16_units += 1 + (ord(c) > 0xffff)
            if utf16_units > MAX_TERMINAL_UNITS:
                return None
            position += 1
        if position == length:
            return None
        position += 1
        pieces.append(''.join(chars))
    if not pieces:
        return None
    text = ''.join(pieces)
    return text or None


def extract(source: bytes) -> dict[str, object]:
    if len(source) > MAX_GRAMMAR_BYTES:
        raise RejectedGrammar('ANTLR source byte budget')
    try:
        decoded = source.decode('utf-8', 'strict')
    except UnicodeDecodeError as exc:
        raise RejectedGrammar('source must be exact UTF-8') from exc
    if decoded.startswith('\ufeff'):
        raise RejectedGrammar('unexpected UTF-8 BOM')
    statements = _statements(decoded)
    if not statements:
        raise RejectedGrammar('missing grammar header')
    header = HEADER.fullmatch(statements[0])
    if not header:
        raise RejectedGrammar('requires standalone lexer or combined ANTLR4 grammar')
    kind, grammar_name = header.groups()
    literals: list[dict[str, object]] = []
    ignored: list[dict[str, str]] = []
    names: set[str] = set()
    values: set[bytes] = set()
    for ordinal, statement in enumerate(statements[1:], start=1):
        # Don't treat parser rules or fragment helpers as standalone tokens.
        if PARSER.match(statement):
            ignored.append({'declaration': statement.split(':', 1)[0].strip(),
                            'reason': 'parser rule'})
            continue
        match = LEXER.fullmatch(statement)
        if not match:
            raise RejectedGrammar('unsupported lexer declaration or mode/directive')
        fragment, name, expression = match.groups()
        if name in names:
            raise RejectedGrammar('duplicate lexer rule name: ' + name)
        names.add(name)
        if fragment:
            ignored.append({'declaration': name, 'reason': 'fragment'})
            continue
        spelling = _literal_sequence(expression)
        if spelling is None:
            ignored.append({'declaration': name, 'reason': 'not an isolated literal rule'})
            continue
        utf16_spelling = spelling.encode('utf-16-be', 'surrogatepass')
        if utf16_spelling in values:
            raise RejectedGrammar('duplicate exact token spelling')
        values.add(utf16_spelling)
        literals.append({'name': name, 'spelling': spelling, 'source_rule_ordinal': ordinal})
    if not literals:
        raise RejectedGrammar('no isolated literal lexer rules')
    return {'schema': 'm3.antlr.literal-candidates.v1', 'status': 'REFERENCE_ONLY',
            'grammar_name': grammar_name, 'grammar_kind': kind.replace(' ', '_'),
            'source_sha256': hashlib.sha256(source).hexdigest(),
            'all_declarations_are_isolated_literals': len(ignored) == 0,
            'literal_candidates': literals, 'ignored_rules': ignored,
            'warning': ('Candidates are not executable M3 lexicons. Token IDs, lexical '
                        'precedence, modes, Unicode rules, boundaries, parser semantics '
                        'and complete language acceptance require independent proof.')}


def publish(source: bytes, row: dict[str, str], target: Path) -> dict[str, object]:
    if row['format'] != 'ANTLR4_G4':
        raise RejectedGrammar('ANTLR4_G4 source required')
    report = extract(source)
    if report['source_sha256'] != row['sha256']:
        raise RejectedGrammar('source identity mismatch')
    report['source_id'] = row['source_id']
    report['language'] = row['language']
    report['language_version'] = row['language_version']
    report['upstream_repository'] = row['repository']
    report['upstream_revision'] = row['revision']
    report['license'] = row['license']
    report['attribution'] = row['attribution']
    report['rights_evidence'] = row['rights_url']
    payload = (json.dumps(report, ensure_ascii=True, sort_keys=True, indent=2) + '\n').encode('ascii')
    if target.exists() or target.is_symlink():
        raise RejectedGrammar('candidate output already exists')
    parent = target.absolute().parent
    if not parent.is_dir():
        raise RejectedGrammar('candidate parent must exist')
    with tempfile.NamedTemporaryFile(prefix='.m3-antlr-', dir=parent, delete=False) as stream:
        stream.write(payload)
        staging = Path(stream.name)
    try:
        os.link(staging, target)
    finally:
        staging.unlink(missing_ok=True)
    return report
