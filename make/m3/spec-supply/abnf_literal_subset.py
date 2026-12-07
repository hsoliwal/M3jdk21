# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors
"""Strict RFC 5234/7405 literal-only ABNF -> M3 EBNF/lexicon data recipe.

This is a deliberately bounded, *entire-grammar* lowering, not a general
ABNF interpreter. Unsupported constructs refuse the complete input instead of
being silently omitted. The output still requires the authoritative M3
GrammarImageTool's LL(1) and lexeme-admission checks before publication.

Supported: one physical rule per line, alternatives '/', whitespace
concatenation, case-insensitive *rule names*, explicitly case-sensitive
US-ASCII strings %s"...", numeric character sequences %x.. / %d.. / %b..,
and punctuation-only implicit/%i quoted strings (case independent), plus
strictly positive bounded exact-count repetition of an atom (RFC 5234 3rule).
"""

from __future__ import annotations

import hashlib
import re

SCHEMA = 'm3.abnf.literal-subset.v1'
MAX_SOURCE_BYTES = 1_048_576
MAX_RULES = 4096
MAX_ALTERNATIVES = 32768
MAX_SYMBOLS = 131072
MAX_TERMINALS = 32768
MAX_LITERAL_UNITS = 4096
MAX_FIXED_REPEAT = 128
NAME = re.compile(r'[A-Za-z][A-Za-z0-9-]*\Z')
RULE = re.compile(r'([A-Za-z][A-Za-z0-9-]*)[ \t]*=[ \t]*(.*)\Z')
NUM = re.compile(r'%([xbd])([0-9a-fA-F]+(?:\.[0-9a-fA-F]+)*)', re.ASCII)


class RefusedAbnf(ValueError):
    """ABNF syntax/semantics not provably representable by the exact subset."""


def _literal(value: str) -> str:
    if not value or len(value) > MAX_LITERAL_UNITS or any(not 0x20 <= ord(c) <= 0x7e for c in value):
        raise RefusedAbnf('only nonempty printable US-ASCII literals of bounded size')
    return value


def _bare_string(source: str, start: int) -> tuple[str, int]:
    if start >= len(source) or source[start] != '"':
        raise RefusedAbnf('expected ABNF double-quoted string')
    end = source.find('"', start + 1)
    if end < 0:
        raise RefusedAbnf('unterminated ABNF string')
    spelling = _literal(source[start + 1:end])
    return spelling, end + 1


def _number(source: str, position: int) -> tuple[str, int]:
    match = NUM.match(source, position)
    if not match:
        raise RefusedAbnf('unsupported numeric ABNF syntax')
    radix = {'x': 16, 'd': 10, 'b': 2}[match.group(1)]
    spelling = []
    for component in match.group(2).split('.'):
        try:
            n = int(component, radix)
        except ValueError as ex:
            raise RefusedAbnf('numeric ABNF component invalid') from ex
        if not 0x20 <= n <= 0x7e:
            raise RefusedAbnf('numeric ABNF control or non-ASCII component')
        spelling.append(chr(n))
    return _literal(''.join(spelling)), match.end()


def _strip_comment(line: str) -> str:
    # RFC 5234 uses ';' comments, except inside a string value.
    quoted = False
    for i, char in enumerate(line):
        if char == '"':
            quoted = not quoted
        elif char == ';' and not quoted:
            return line[:i]
    if quoted:
        raise RefusedAbnf('unterminated ABNF string')
    return line


def _tokenize(expr: str) -> list[list[tuple[str, str]]]:
    """Return ordered alternatives, each containing fixed terminals or rule refs."""
    position = 0
    alternatives: list[list[tuple[str, str]]] = []
    sequence: list[tuple[str, str]] = []
    previous_was_atom = False
    while position < len(expr):
        start = position
        while position < len(expr) and expr[position] in ' \t':
            position += 1
        spaced = position != start
        if position == len(expr):
            break
        ch = expr[position]
        if ch == '/':
            if not previous_was_atom:
                raise RefusedAbnf('missing alternative before slash')
            alternatives.append(sequence)
            sequence = []
            previous_was_atom = False
            position += 1
            continue
        if previous_was_atom and not spaced:
            raise RefusedAbnf('ABNF concatenation requires SP or HTAB')
        # RFC 5234: n(element) has precisely n consecutive occurrences. This
        # token-level lowering is exact only for our admitted nonempty atoms.
        # Optional/ranged/unbounded repetition stays outside this subset.
        count = 1
        if '0' <= ch <= '9':
            end = position
            while end < len(expr) and '0' <= expr[end] <= '9':
                end += 1
            digits = expr[position:end]
            if len(digits) > 4 or not 1 <= int(digits) <= MAX_FIXED_REPEAT:
                raise RefusedAbnf('exact ABNF repetition count limit')
            count = int(digits)
            position = end
            if position >= len(expr) or expr[position] in ' 	*/':
                raise RefusedAbnf('unsupported ABNF repetition suffix')
            ch = expr[position]
        if ch == '%':
            if expr.startswith('%s"', position) or expr.startswith('%i"', position):
                # Repetition digits may precede this marker; always inspect
                # the actual marker, not the beginning of the whole atom.
                prefix = expr[position:position + 2]
                spelling, position = _bare_string(expr, position + 2)
                if prefix == '%i' and any('A' <= c <= 'Z' or 'a' <= c <= 'z'
                                          for c in spelling):
                    raise RefusedAbnf('case-insensitive alphabetic literal not exact')
            else:
                spelling, position = _number(expr, position)
            token = ('literal', spelling)
        elif ch == '"':
            spelling, position = _bare_string(expr, position)
            if any('A' <= c <= 'Z' or 'a' <= c <= 'z' for c in spelling):
                raise RefusedAbnf('unprefixed alphabetic ABNF string is case-insensitive')
            token = ('literal', spelling)
        else:
            match = re.match(r'[A-Za-z][A-Za-z0-9-]*', expr[position:])
            if match is None:
                raise RefusedAbnf('unsupported ABNF atom (repetition/grouping/range/prose)')
            name = match.group(0).lower()
            position += len(match.group(0))
            token = ('reference', name)
        if position < len(expr) and expr[position] not in ' \t/':
            raise RefusedAbnf('unsupported ABNF suffix or adjacent token')
        if len(sequence) + count > MAX_SYMBOLS:
            raise RefusedAbnf('sequence symbol limit')
        sequence.extend([token] * count)
        previous_was_atom = True
    if not previous_was_atom:
        raise RefusedAbnf('empty ABNF alternative')
    alternatives.append(sequence)
    return alternatives


def _m3_quoted(spelling: str) -> str:
    # M3 EbnfGrammar.quoted() supports double quotes, backslashes and these escapes.
    return '"' + spelling.replace('\\', '\\\\').replace('"', '\\"') + '"'


def compile_subset(source: bytes, language: str, revision: str,
                   start_rule: str) -> tuple[bytes, bytes]:
    if len(source) > MAX_SOURCE_BYTES:
        raise RefusedAbnf('ABNF source exceeds 1MiB')
    try:
        decoded = source.decode('utf-8', 'strict')
    except UnicodeDecodeError as exc:
        raise RefusedAbnf('ABNF source must be UTF-8') from exc
    if '\ufeff' in decoded or '\x00' in decoded:
        raise RefusedAbnf('BOM/NUL not supported')
    if not NAME.fullmatch(start_rule) or not language or not revision or any(
            c in '\t\r\n' for c in language + revision):
        raise RefusedAbnf('invalid language/revision/start-rule identity')
    rules: dict[str, list[list[tuple[str, str]]]] = {}
    alt_count = 0
    symbol_count = 0
    literals: set[str] = set()
    for ordinal, line in enumerate(decoded.splitlines(), start=1):
        line = _strip_comment(line).rstrip(' \t')
        if not line:
            continue
        if line[0] in ' \t':
            raise RefusedAbnf('folded or indented rule requires full ABNF parser at line ' + str(ordinal))
        match = RULE.fullmatch(line)
        if match is None:
            raise RefusedAbnf('unsupported ABNF rule declaration at line ' + str(ordinal))
        name = match.group(1).lower()
        if name in rules:
            raise RefusedAbnf('duplicate or incremental ABNF rule: ' + name)
        alternatives = _tokenize(match.group(2))
        alt_count += len(alternatives)
        symbol_count += sum(len(seq) for seq in alternatives)
        if len(rules) + 1 > MAX_RULES or alt_count > MAX_ALTERNATIVES or symbol_count > MAX_SYMBOLS:
            raise RefusedAbnf('grammar size limit')
        rules[name] = alternatives
        for seq in alternatives:
            literals.update(value for kind, value in seq if kind == 'literal')
    start = start_rule.lower()
    if not rules or start not in rules:
        raise RefusedAbnf('missing grammar or start rule')
    if len(literals) > MAX_TERMINALS:
        raise RefusedAbnf('literal count limit')
    for seqs in rules.values():
        for seq in seqs:
            for kind, symbol in seq:
                if kind == 'reference' and symbol not in rules:
                    raise RefusedAbnf('undefined ABNF nonterminal: ' + symbol)
    # M3's EbnfGrammar rejects a name that is both a rule and terminal;
    # refuse the source *before* it can produce an incompatible image pair.
    if any(value in rules for value in literals):
        raise RefusedAbnf('literal spelling conflicts with a rule name')
    # An independent consuming lexer can deterministically split every string
    # into canonical tokens only when spellings are prefix-free. Refuse ambiguous
    # lexical boundary rather than silently assuming an arbitrary tokenization.
    values = sorted(literals)
    for left, right in zip(values, values[1:]):
        if right.startswith(left):
            raise RefusedAbnf('overlapping literal-prefix token spellings')
    # Neither epsilon nor optional repetition is supported, so the first edge
    # of each production is the only possible source of left recursion.
    first_edges = {name: {seq[0][1] for seq in seqs if seq[0][0] == 'reference'}
                   for name, seqs in rules.items()}
    status: dict[str, int] = {name: 0 for name in rules}
    for root in sorted(rules):
        if status[root]:
            continue
        stack = [(root, False)]
        while stack:
            name, finished = stack.pop()
            if finished:
                status[name] = 2
                continue
            if status[name] == 1:
                raise RefusedAbnf('non-consuming ABNF recursion')
            if status[name] == 2:
                continue
            status[name] = 1
            stack.append((name, True))
            for child in sorted(first_edges[name], reverse=True):
                stack.append((child, False))
    # Conservative LL(1) FIRST intersection check; M3's own table compiler
    # performs the definitive conflict and recursion checks before image output.
    first: dict[str, set[str]] = {name: set() for name in rules}
    changed = True
    while changed:
        changed = False
        for name, seqs in rules.items():
            for seq in seqs:
                kind, head = seq[0]
                additions = {head} if kind == 'literal' else first[head]
                if not additions <= first[name]:
                    first[name].update(additions)
                    changed = True
    for name, seqs in rules.items():
        seen: set[str] = set()
        for seq in seqs:
            kind, head = seq[0]
            lookahead = {head} if kind == 'literal' else first[head]
            if lookahead & seen:
                raise RefusedAbnf('not LL(1) at ' + name)
            seen.update(lookahead)
    grammar = '\n'.join(
        name + ' = ' + ' | '.join(', '.join(_m3_quoted(value) if kind == 'literal'
                                                  else value for kind, value in seq)
                                   for seq in rules[name]) + ';'
        for name in sorted(rules)) + '\n'
    lexicon = ('language\t' + language + '\nrevision\t' + revision + '\n' +
               ''.join('literal\t' + str(i) + '\tfalse\t' + spelling + '\n'
                       for i, spelling in enumerate(values, start=1)))
    grammar_bytes = grammar.encode('utf-8')
    lexicon_bytes = lexicon.encode('utf-8')
    if len(grammar_bytes) > MAX_SOURCE_BYTES or len(lexicon_bytes) > MAX_SOURCE_BYTES:
        raise RefusedAbnf('derived M3 grammar or lexicon exceeds compiler byte budget')
    return grammar_bytes, lexicon_bytes


def digest(source: bytes) -> str:
    return hashlib.sha256(source).hexdigest()
