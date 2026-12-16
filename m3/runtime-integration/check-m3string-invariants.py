#!/usr/bin/env python3
"""Fail-closed source invariant gate for M3JDK String representation.

This is intentionally structural and cheap. Runtime/jtreg gates remain authoritative for
behavior, but source changes cannot silently reintroduce donor naming, retained String payload,
or public precompute surfaces.
"""
from pathlib import Path
import json
import re
import os
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]

def read(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")

def fail(message: str) -> None:
    print("M3_STRING_INVARIANT_FAIL:", message, file=sys.stderr)
    raise SystemExit(1)

m3 = read("src/java.base/share/classes/java/lang/M3String.java")
pool = read("src/java.base/share/classes/java/lang/M3StringPool.java")
frozen_index = read("src/java.base/share/classes/java/lang/M3FrozenLexiconIndex.java")
owner = read("src/java.base/share/classes/java/lang/M3StringOwner.java")
atom = read("src/java.base/share/classes/java/lang/M3StringAtom.java")
tuple_ = read("src/java.base/share/classes/java/lang/M3StringTuple.java")
leaf_cursor = read("src/java.base/share/classes/java/lang/M3StringLeafCursor.java")
facts = read("src/java.base/share/classes/java/lang/M3StringFacts.java")
search_precompute = read("src/java.base/share/classes/java/lang/M3StringSearchPrecompute.java")
precompute_bridge = read("src/java.base/share/classes/java/lang/M3StringPrecomputeBridge.java")
position_precompute = read("src/java.base/share/classes/java/lang/M3StringPositionPrecompute.java")
tq = read("src/java.base/share/classes/jdk/internal/mindex/M3TQ.java")
string = read("src/java.base/share/classes/java/lang/String.java")
abstract_builder = read("src/java.base/share/classes/java/lang/AbstractStringBuilder.java")
symbols = read("src/hotspot/share/classfile/vmSymbols.hpp")
classes = read("src/hotspot/share/classfile/vmClassMacros.hpp")
inline = read("src/hotspot/share/classfile/javaClasses.inline.hpp")
stringopts = read("src/hotspot/share/opto/stringopts.cpp")
archive_writer = read("src/hotspot/share/cds/archiveHeapWriter.cpp")
dedup = read("src/hotspot/share/gc/shared/stringdedup/stringDedupTable.cpp")
stringtable = read("src/hotspot/share/classfile/stringTable.cpp")
mapping = read("m3/docs/name-mapping.json")
port_map = read("m3/docs/m3-string-precompute-port-map.tsv")
recipe_authority = read("m3/docs/m3-string-recipe-authority.tsv")
precompute_inventory = read("m3/docs/m3-mindex-precompute-inventory.tsv")
completeness = read("m3/docs/string-precompute-completeness.tsv")
workflow = read(".github/workflows/mindex-string-backing.yml")
native_string = read("src/java.base/share/native/libjava/String.c")
pattern = read("src/java.base/share/classes/java/util/regex/Pattern.java")
matcher = read("src/java.base/share/classes/java/util/regex/Matcher.java")

def check_precompute_completeness(completeness: str) -> None:
    # STRING_PRECOMPUTE_COMPLETENESS: every donor String-precompute responsibility must be
    # either mapped to one internal M3 owner or explicitly classified out of java.lang.String.
    completeness_rows = []
    for line_number, line in enumerate(completeness.splitlines(), start=1):
        if not line or line.startswith("#"):
            continue
        cells = line.split("\t")
        if line_number == 1:
            if cells != [
                "scope",
                "donor_responsibility",
                "m3jdk_owner",
                "disposition",
                "retention",
                "semantic_authority",
                "notes",
            ]:
                fail("String precompute completeness header changed")
            continue
        if len(cells) != 7 or any(not cell for cell in cells):
            fail(f"invalid String precompute completeness row {line_number}")
        completeness_rows.append(cells)

    if not completeness_rows:
        fail("String precompute completeness ledger is empty")

    allowed_dispositions = {
        "IMPLEMENTED_FIXED",
        "IMPLEMENTED_IDENTITY_OWNER",
        "IMPLEMENTED_BOUNDED",
        "IMPLEMENTED_SAFE_SUBSET",
        "IMPLEMENTED_SEMANTIC_SUBSET",
        "IMPLEMENTED_INTERNAL",
        "ADAPTED_BOUNDED",
        "PARTIAL_SAFE_CONSUMPTION",
        "PARTIAL_INTERNAL_STORAGE_COUNTERPART",
        "RESPONSIBILITY_SPLIT_INTERNAL",
        "NOT_JDK_STRING_SEMANTICS",
        "DONOR_ONLY_NO_JDK21_CONSUMER",
        "DO_NOT_PORT_TO_JAVA_LANG_STRING",
        "OPTIONAL_INTERNAL",
    }
    # These rows record holds, advisory facts or isolated higher-layer adaptations.
    # None admits a String runtime replacement. Bind each to its reviewed owner,
    # scope, retention and oracle; a status cannot exempt another responsibility.
    constrained_boundaries = {'MIndexRegexQueryPlan.Result / MIndexRegexMatch (historical RXM responsibility)': ('STRING_RUNTIME',
                                                                                        'no '
                                                                                        'java.util.regex.Matcher '
                                                                                        'substitution',
                                                                                        'HOLD_MATCHER_STATE_GAP',
                                                                                        'immutable '
                                                                                        'source+group '
                                                                                        'span packet '
                                                                                        'only',
                                                                                        'stock Matcher '
                                                                                        'state '
                                                                                        'machine'),
     'MIndexRegexProgram + MIndexHybridRegex (historical RXA responsibility)': ('STRING_RUNTIME',
                                                                                'no general '
                                                                                'Pattern/Matcher '
                                                                                'substitution',
                                                                                'HOLD_MATCHER_STATE_AND_SUBSET_SCOPE',
                                                                                'bounded primitive '
                                                                                'NFA/DFA program only',
                                                                                'stock Pattern/Matcher '
                                                                                'state/capture '
                                                                                'semantics'),
     'MIndexRe2MechanicalFacts.re2ProgramSize/groupCount/namedGroups': ('REGEX_INTERNAL',
                                                                        'java.util.regex.Pattern '
                                                                        'internal compiled-state/cost '
                                                                        'evidence only',
                                                                        'ADVISORY_NO_DUPLICATE_STRING_STATE',
                                                                        'no M3String field; no '
                                                                        'retained RE2/J object',
                                                                        'stock Pattern/Matcher '
                                                                        'semantics'),
     'MIndexTextSignals / MIndexHistogram / IndexTextMetrics': ('HIGHER_LAYER',
                                                                'm3/ports/precompute M3TextSignals',
                                                                'PORT_ADAPTED_SECOND_PASS',
                                                                'isolated composable '
                                                                'histograms/sketches',
                                                                'exact verifier or consumer'),
     'MIndexStringEditDistancePlan': ('HIGHER_LAYER',
                                      'm3/ports/precompute M3EditDistancePlan',
                                      'PORT_ADAPTED_SECOND_PASS',
                                      'bounded exact plan + workspace',
                                      'independent DP differential oracle'),
     'MIndexCodeTextSignals / batch': ('HIGHER_LAYER',
                                       'm3/ports/precompute M3CodeTextSignals + Java/JNI batches',
                                       'PORT_ADAPTED_SECOND_PASS',
                                       'candidate/routing evidence',
                                       'compiler/regex/test authority')}
    restricted_dispositions = {boundary[2] for boundary in constrained_boundaries.values()}
    allowed_dispositions.update(restricted_dispositions)
    seen_responsibilities = set()
    for row in completeness_rows:
        scope, donor, target, disposition, retention, authority, notes = row
        if donor in seen_responsibilities:
            fail(f"duplicate String precompute responsibility: {donor}")
        seen_responsibilities.add(donor)
        actual_boundary = (scope, target, disposition, retention, authority)
        if donor in constrained_boundaries:
            if actual_boundary != constrained_boundaries[donor]:
                fail(f"restricted String precompute boundary changed: {donor}")
        elif disposition in restricted_dispositions:
            fail(f"restricted disposition used for another responsibility: {donor}")
        if disposition not in allowed_dispositions:
            fail(f"unclassified String precompute responsibility: {donor} -> {disposition}")
        if disposition.startswith("IMPLEMENTED") and target.startswith("no current"):
            fail(f"implemented String precompute has no target: {donor}")
        if scope == "STRING_RUNTIME" and disposition in {
            "NOT_JDK_STRING_SEMANTICS",
            "DO_NOT_PORT_TO_JAVA_LANG_STRING",
            "DONOR_ONLY_NO_JDK21_CONSUMER",
        }:
            fail(f"String-runtime responsibility incorrectly classified out: {donor}")
        if any("TODO" in cell or "UNCLASSIFIED" in cell for cell in row):
            fail(f"unfinished String precompute classification: {donor}")

    required_responsibilities = {
        "IndexTextMetrics",
        "MIndexTextPrecomputedFacts",
        "MIndexWhitespaceBoundaries",
        "MIndexWhitespaceBoundaryCache",
        "MIndexStringCanonicalFacts.canonicalTupleId",
        "MIndexStringCanonicalFacts.structuralHash64",
        "MIndexStringCanonicalFacts.tokenCount",
        "MIndexStringCanonicalFacts.tokenHash64",
        "MIndexUtf16RangeFacts",
        "MIndexStringSearchPlan",
        "MIndexPositionMasks / MIndexComposedPositionMasks",
        "MIndexPreparedTrigramQuery",
        "MIndexRegexTrigramQuery",
        "MIndexPatternPrecomputation / RegexComposition*",
        "MIndexStringPrecomputationByteFacts.byteLength",
        "MIndexStringPrecomputationByteFacts.SHA256",
        "MIndexMappedStringFacts / MIndexMappedStringFactsSource",
        "MIndexMappedPrecomputation",
        "MIndexPrecomputedStrings",
        "MIndexPrefixZ / MIndexPrefixZCache",
        "MIndexPalindromeFacts / Manacher facts",
        "MIndexSuffixDecision / suffix DFA facts",
        "LCP range-minimum / suffix-index facts",
    }
    required_responsibilities.update(constrained_boundaries)
    missing_responsibilities = required_responsibilities - seen_responsibilities
    if missing_responsibilities:
        fail("String precompute completeness ledger missing: "
             + ", ".join(sorted(missing_responsibilities)))

    by_responsibility = {row[1]: row for row in completeness_rows}
    expected_dispositions = {
        "MIndexStringCanonicalFacts.canonicalTupleId": "IMPLEMENTED_IDENTITY_OWNER",
        "MIndexStringCanonicalFacts.structuralHash64": "IMPLEMENTED_IDENTITY_OWNER",
        "MIndexStringCanonicalFacts.tokenCount": "NOT_JDK_STRING_SEMANTICS",
        "MIndexStringCanonicalFacts.tokenHash64": "NOT_JDK_STRING_SEMANTICS",
        "MIndexPrefixZ / MIndexPrefixZCache": "DONOR_ONLY_NO_JDK21_CONSUMER",
        "MIndexPalindromeFacts / Manacher facts": "DONOR_ONLY_NO_JDK21_CONSUMER",
        "MIndexSuffixDecision / suffix DFA facts": "DONOR_ONLY_NO_JDK21_CONSUMER",
        "LCP range-minimum / suffix-index facts": "DONOR_ONLY_NO_JDK21_CONSUMER",
    }
    for required_mechanical_boundary in [
        "REGEX_INTERNAL\tMIndexRe2MechanicalFacts.re2ProgramSize/groupCount/namedGroups\tjava.util.regex.Pattern internal compiled-state/cost evidence only\tADVISORY_NO_DUPLICATE_STRING_STATE",
        "HIGHER_LAYER\tMIndexLucenePostingPlan conjunctionOrder/disjunctionHeapOrder/disjunctionLinearOrder\tno java.lang.String owner\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
        "HIGHER_LAYER\tMIndexTweetyGraphQueryIndex / Tweety reasoning precompute\tno java.lang.String owner\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
    ]:
        if required_mechanical_boundary not in completeness:
            fail(f"mechanical String precompute boundary missing: {required_mechanical_boundary}")

    for donor, expected in expected_dispositions.items():
        actual = by_responsibility[donor][3]
        if actual != expected:
            fail(f"String precompute disposition drift: {donor}: {actual} != {expected}")


check_precompute_completeness(completeness)

critical_port_map_rows = [
    "MIndexStringPrecomputationByteFacts.byteLength\tjava.lang.M3StringFacts + M3String.encode*\tIMPLEMENTED_SEMANTIC_SUBSET",
    "MIndexStringPrecomputationByteFacts.SHA256\tinternal artifact/hash service\tNOT_STRING_SEMANTICS",
    "MIndexTupleReferences.concat/balance + MIndexStringIntern.internReferences\tjava.lang.M3StringPool + M3StringTuple\tIMPLEMENTED_UNVERIFIED",
    "MIndexStringSearchPlan\tjava.lang.M3StringSearchPrecompute\tIMPLEMENTED",
    "MIndexPositionMasks / MIndexComposedPositionMasks\tjava.lang.M3StringPositionPrecompute\tIMPLEMENTED",
]
for row in critical_port_map_rows:
    if row not in port_map:
        fail(f"String precompute port/completeness drift: {row}")

if "m3/docs/string-precompute-completeness.tsv" not in workflow:
    fail("M3 String workflow does not trigger on completeness ledger changes")

# Field-level parity for the fixed semantic donor bundle.
for field in [
    "final int utf16Length;",
    "final int utf8Length;",
    "final int codePointCount;",
    "final int unpairedSurrogateCount;",
    "final int javaHash;",
    "final int hash31Power;",
    "final char firstUtf16Unit;",
    "final char lastUtf16Unit;",
    "final long bitSignal64;",
    "final boolean ascii;",
    "final boolean latin1;",
    "final int asciiUpperHash;",
    "final int asciiLowerHash;",
    "final int asciiTitleHash;",
    "final long prefix4;",
    "final long suffix4;",
    "final long bigramSignal64;",
    "final long trigramSignal64;",
    "final int trimStart;",
    "final int trimEnd;",
    "final int stripStart;",
    "final int stripEnd;",
]:
    if field not in facts:
        fail(f"M3 fixed String precompute field missing: {field}")

# Identity/structure facts belong to canonical owners, not the text-fact bundle.
for fragment in [
    "final long structuralHash64;",
    "final long canonicalId;",
]:
    if fragment not in owner and fragment not in tuple_:
        fail(f"M3 owner identity fact missing: {fragment}")
for forbidden in [
    "tokenCount",
    "tokenHash64",
    "canonicalTupleId",
    "structuralHash64",
]:
    if forbidden in facts:
        fail(f"donor identity/tokenization fact leaked into M3StringFacts: {forbidden}")

# M3String must remain owner + coordinate only. Inspect compiler-parsed direct members.
def check_m3string_layout() -> None:
    java = str(Path(os.environ["JAVA_HOME"]) / "bin/java") if os.environ.get("JAVA_HOME") else "java"
    command = [java, "--source", "21",
               str(ROOT / "m3/runtime-integration/src/main/java/M3StringLayout.java"),
               str(ROOT / "src/java.base/share/classes/java/lang/M3String.java")]
    command.extend(str(ROOT / "src/java.base/share/classes/java/lang" / (name + ".java"))
                   for name in ("M3StringOwner", "M3StringAtom", "M3StringTuple", "M3StringFacts"))
    try:
        result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True, timeout=45)
    except (OSError, subprocess.TimeoutExpired) as error:
        fail(f"M3String layout compiler unavailable or timed out: {error}")
    if result.returncode != 0 or result.stdout.strip() != "M3_STRING_LAYOUT_OK":
        fail(f"M3String layout check failed: {result.stderr.strip()} {result.stdout.strip()}")


check_m3string_layout()

# Compiler-parsed replacement routes supplement the cheap spelling markers below.
# This proves source structure only; runtime/jtreg remain semantic authority.
def check_m3string_replacement_routes() -> None:
    java = str(Path(os.environ["JAVA_HOME"]) / "bin/java") if os.environ.get("JAVA_HOME") else "java"
    command = [java, "--source", "21",
               str(ROOT / "m3/runtime-integration/src/main/java/M3StringReplacementRoutes.java"),
               str(ROOT / "src/java.base/share/classes/java/lang/String.java")]
    try:
        result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True, timeout=45)
    except (OSError, subprocess.TimeoutExpired) as error:
        fail(f"M3 replacement route compiler unavailable or timed out: {error}")
    if result.returncode != 0 or result.stdout.strip() != "M3_STRING_REPLACEMENT_ROUTES_OK":
        fail(f"M3 replacement route check failed: {result.stderr.strip()} {result.stdout.strip()}")


check_m3string_replacement_routes()

# Replacement-enabled generic encoders reproduce JDK21's ArrayEncoder ASCII-compatible
# fast path without materializing a source byte[]: fixed ASCII facts + canonical bulk projection.
for fragment in [
    "encoder instanceof ArrayEncoder arrayEncoder",
    "arrayEncoder.isASCIICompatible()",
    "if (prepared.ascii)",
    "getBytes(output, 0, 0, String.LATIN1, length);",
]:
    if fragment not in m3:
        fail(f"M3 generic ASCII-compatible encoder fast path missing: {fragment}")

if ("prepared.unpairedSurrogateCount == 0" not in m3
        or "return encodeUtf8();" not in m3):
    fail("M3 strict UTF-8 does not reuse unpaired-surrogate facts")

# Canonical composition follows the Synexia persistent reference-DAG history.
# Binary-tree shape is an implementation detail. Candidate hashes route lookup only;
# exact normalized terminal M3 owner/range coordinates decide canonical reuse.
if "final int height;" not in tuple_:
    fail("M3 tuple canonical DAG height missing")
for fragment in [
    "private static M3String concatBalanced(M3String left, M3String right)",
    "private static M3String balance(M3String left, M3String right)",
    "private static int height(M3String value)",
    "private static M3String internTuple(M3String left, M3String right)",
    "private static long tupleRouteKey(",
    "Long routeKey = tupleRouteKey(left, right, javaHash, totalLength, coder);",
    "private static char joinedCharAt(M3String left, M3String right, int index)",
    "private static boolean sameLeafSequence(",
    "new M3StringLeafCursor(existing, null, true)",
    "new M3StringLeafCursor(left, right, true)",
    "candidateNext != requestedNext",
    "if (!candidateNext) return true;",
    "!sameLeaf(candidate.owner(), requested.owner())",
    "candidate.start() != requested.start()",
    "candidate.length() != requested.length()",
    "return left == right || M3StringImmediate.sameText(left, right);",
]:
    if fragment not in pool:
        fail(f"M3 balanced structural-canonical pool invariant missing: {fragment}")
# The shared cursor owns normalization. Require exact contiguous owner ranges,
# checked geometry and released popped references in that existing owner.
for fragment in [
    "final class M3StringLeafCursor",
    "if (!coalesceAdjacent)",
    "rawOwner == owner && start + length == rawStart",
    "length = Math.addExact(length, rawLength);",
    "Objects.checkFromIndexSize(offset, count, owner.length);",
    "Math.multiplyExact(pendingOwners.length, 2)",
    "if (!(current instanceof M3StringTuple tuple))",
    "Math.addExact(tuple.right.start(), rightStart)",
    "Math.addExact(tuple.left.start(), leftStart)",
    "pendingOwners[top] = null;",
]:
    if fragment not in leaf_cursor:
        fail(f"M3 shared leaf cursor invariant missing: {fragment}")

for forbidden in [
    "geometryEquals(left, right)",
    "tupleHash64(M3String left, M3String right)",
    "left.identityHash64()",
    "sequenceHash64(",
    "combineSequenceHash(",
]:
    if forbidden in pool:
        fail(f"M3 tuple interning regressed to shape/scanning identity: {forbidden}")

# Encoding facts must be executable, not decorative metadata.
for fragment in [
    "if (prepared.ascii) {",
    "(!asciiOnly && prepared.latin1)",
    "if (checked == StandardCharsets.ISO_8859_1) {",
    "if (coder() == String.LATIN1 || facts().latin1) {",
    "if (charAt(index) > 0xff) throw unmappable(index, 1);",
    "getBytes(output, 0, 0, String.LATIN1, length());",
]:
    if fragment not in m3:
        fail(f"M3 byte precompute fast path missing: {fragment}")

# Bulk byte projection validates coder and byte geometry before descending into owner recursion.
for fragment in [
    "destinationCoder != String.LATIN1 && destinationCoder != String.UTF16",
    "(long) destinationBegin << destinationCoder",
    "(long) count << destinationCoder",
]:
    if fragment not in m3:
        fail(f"M3 bulk byte entry validation missing: {fragment}")

if "storage.getBytes(dst, srcBegin, dstBegin, LATIN1, srcEnd - srcBegin);" not in string:
    fail("deprecated String.getBytes range lost M3 bulk projection")

# Byte/char projections must descend through canonical owner geometry, not walk M3 tuple
# charAt one unit at a time.
if "owner.getBytes(" not in m3:
    fail("M3String byte projection no longer delegates to canonical owner")
if "void getBytes(" not in owner:
    fail("M3StringOwner bulk byte projection missing")
for fragment in [
    "void getChars(int start, int end, char[] destination, int destinationStart)",
    "void getBytes(",
    "UNSAFE.getByte(source)",
]:
    if fragment not in atom:
        fail(f"M3StringAtom bulk address projection missing: {fragment}")
for fragment in [
    "void getBytes(",
    "Objects.checkFromToIndex(start, end, length);",
    "M3StringPool.copyCharsFromPath(this, start, end, destination, destinationStart);",
    "M3StringPool.copyBytesFromPath(",
    "this, start, end, destination, destinationStart, destinationCoder);",
]:
    if fragment not in tuple_:
        fail(f"M3StringTuple bulk range projection missing: {fragment}")

# Tuple projections use the same iterative owner/range walk, with scalar bulk
# copies and checked destination advancement; no recursive tuple charAt loop.
for fragment in [
    "new M3StringLeafCursor(root, from, end - from, true)",
    "path.owner().getChars(path.start(), Math.addExact(path.start(), count),",
    "path.owner().getBytes(path.start(), Math.addExact(path.start(), count),",
    "target = Math.addExact(target, count);",
]:
    if fragment not in pool:
        fail(f"M3 tuple cursor bulk projection missing: {fragment}")

# Position masks are a separate bounded weak-owner lane. They store one conservative signal per
# 64 UTF-16 units and may skip blocks only on a negative signal.
for fragment in [
    "catch (OutOfMemoryError unavailable)",
    "return linearIndexOf(source, unit, from, end);",
    "return linearLastIndexOf(source, unit, from);",
]:
    if fragment not in position_precompute:
        fail(f"M3 position precompute fail-open path missing: {fragment}")

for fragment in [
    "final AtomicReferenceArray<ExactBlock> exact;",
    "final byte[] firstOffsets;",
    "final long[] masks;",
    "Arrays.copyOf(offsets, count)",
    "Arrays.copyOf(masks, count)",
    "char candidate = source.charAt(blockStart + firstOffsets[mid]);",
    "Long.numberOfTrailingZeros(positions)",
    "Long.numberOfLeadingZeros(positions)",
    "MAX_SOURCE_UNITS * (Byte.BYTES + Long.BYTES)",
]:
    if fragment not in position_precompute:
        fail(f"M3 exact position-mask layer missing: {fragment}")

# A7 invariant 6: exact block geometry retains byte-sized coordinates and masks,
# never another canonical spelling array. Temporary scratch/units in exactBlock()
# may be allocated only during construction and must not become ExactBlock fields.
if ("private static final class ExactBlock {" not in position_precompute
        or "private static final class Entry {" not in position_precompute):
    fail("M3 exact position-mask owner boundaries missing")
exact_block = position_precompute.split(
    "private static final class ExactBlock {", 1)[1].split(
    "private static final class Entry {", 1)[0]
if re.search(
    r"(?m)^\s*(?:(?:private|public|protected|static|final)\s+)*char\s*\[\s*\]\s+\w+\s*;",
    exact_block,
):
    fail("M3 exact position-mask reintroduced retained char[] spelling")

for fragment in [
    "private static final int BLOCK_SIZE = 1 << BLOCK_SHIFT;",
    "private static final int SLOTS = 64;",
    "private static final int MAX_SOURCE_UNITS = 32_768;",
    "WeakReference<M3StringOwner>",
    "AtomicLongArray signals",
    "M3StringFacts.codeUnitSignal(unit)",
    "static long maximumRetainedPrimitiveBytes()",
    "blockSignal(source, blocks, block)",
    "compareAndSet(block, 0L, computed)",
]:
    if fragment not in position_precompute:
        fail(f"M3 position precompute invariant missing: {fragment}")
for fragment in [
    "M3StringPositionPrecompute.indexOf(this, unit, fromIndex, endIndex)",
    "M3StringPositionPrecompute.lastIndexOf(this, unit, fromIndex)",
]:
    if fragment not in m3:
        fail(f"M3 String position precompute route missing: {fragment}")
if "M3StringPositionPrecompute" not in string:
    # String delegates through M3String methods; do not require direct coupling.
    if "return storage.indexOf((char) ch" not in string or "return storage.lastIndexOf((char) ch" not in string:
        fail("java.lang.String BMP search lost M3 position-precompute route")

for fragment in [
    "int indexOfCodePoint(int codePoint, int fromIndex, int endIndex)",
    "int lastIndexOfCodePoint(int codePoint, int fromIndex)",
    "candidate = indexOf(high, fromIndex",
    "candidate = lastIndexOf(high",
]:
    if fragment not in m3:
        fail(f"M3 supplementary position-precompute route missing: {fragment}")
for fragment in [
    "return storage.indexOfCodePoint(ch, from, storage.length());",
    "return storage.indexOfCodePoint(ch, beginIndex, endIndex);",
    "return storage.lastIndexOfCodePoint(ch, from);",
]:
    if fragment not in string:
        fail(f"String supplementary M3 route missing: {fragment}")

for fragment in [
    "if (checked.length() == 1) return indexOf(checked.charAt(0), from, end);",
    "if (checked.length() == 1) return lastIndexOf(checked.charAt(0), maximumStart);",
]:
    if fragment not in m3:
        fail(f"M3 one-unit literal search lost position-precompute route: {fragment}")

# Prepared literal AUTO search follows the mature Synexia convergence: bounded 256-entry
# conservative BMH skip metadata for long patterns, with existing KMP as the exact adversarial
# fallback. Low-byte collisions may only reduce skips; KMP remains semantic authority.
for fragment in [
    "int[] skip256 = new int[256];",
    "skip256[units.at(index) & 255] = length - 1 - index;",
    "if (plan.patternLength >= 8)",
    "failedComparisonWork > (long) plan.patternLength + 2L * (at - fromIndex)",
    "return kmp(source, pattern, plan, at, endIndex);",
]:
    if fragment not in search_precompute:
        fail(f"M3 adaptive BMH/KMP convergence missing: {fragment}")

# Exact trigram membership is owned by M3TQ.Facts and reused by a separate bounded weak
# source-range cache. Do not duplicate exact trigram arrays in M3StringFacts.
for fragment in [
    "private static final int SOURCE_SLOTS = 64;",
    "private static final int MAX_TRIGRAM_SOURCE_UNITS = 32_768;",
    "M3TQ.Facts trigrams;",
    "precomputeTrigrams(source, MAX_TRIGRAM_SOURCE_UNITS)",
    "sourceFacts(source).containsAll(plan.trigrams)",
]:
    if fragment not in search_precompute:
        fail(f"M3 exact trigram search reuse missing: {fragment}")
for fragment in [
    "static long maximumRetainedPrimitiveBytes()",
    "(long) SLOTS * (",
    "(long) MAX_PATTERN_UNITS * (2L * Integer.BYTES + Long.BYTES)",
    "256L * Integer.BYTES",
    "(long) SOURCE_SLOTS * MAX_TRIGRAM_SOURCE_UNITS * Long.BYTES",
]:
    if fragment not in search_precompute:
        fail(f"M3 search precompute memory ceiling missing: {fragment}")
if "public boolean containsAll(Facts required)" not in tq:
    fail("M3TQ exact trigram fact containment missing")
if "long[] trigram" in facts or "M3TQ.Facts" in facts:
    fail("M3StringFacts illegally owns length-proportional exact trigram state")

# Fixed String facts are opportunistic search filters. Cold search must not force a complete
# M3StringFacts scan before the dedicated bounded search/position owners execute.
for fragment in [
    "M3StringFacts sourceFacts = factsIfPrepared();",
    "M3StringFacts needleFacts = checked.factsIfPrepared();",
    "M3StringFacts prepared = factsIfPrepared();",
]:
    if fragment not in m3:
        fail(f"M3 cold-search prepared-fact reuse missing: {fragment}")
for forbidden in [
    "if (!facts().mayContainCodeUnit(unit))",
    "M3StringFacts prepared = facts();\n        if (!prepared.mayContainCodeUnit",
]:
    if forbidden in m3:
        fail(f"M3 cold search forces whole facts: {forbidden}")

# AUTO literal search owns one compact 256-entry BMH skip table and may restart the existing
# exact KMP lane only at a start already proven unresolved by the conservative skip.
for fragment in [
    "final int[] skip256;",
    "Arrays.fill(skip256, Math.max(1, length));",
    "skip256[units.at(index) & 255] = length - 1 - index;",
    "if (plan.patternLength >= 8)",
    "failedComparisonWork > (long) plan.patternLength + 2L * (at - fromIndex)",
    "return kmp(source, pattern, plan, at, endIndex);",
]:
    if fragment not in search_precompute:
        fail(f"M3 adaptive BMH/KMP search invariant missing: {fragment}")
if "65536" in search_precompute and "skip" in search_precompute:
    fail("M3 literal search must not retain a 65536-entry UTF-16 skip table")

# Length-proportional operation precompute is separate and bounded. It may retain primitive
# algorithm lanes but never canonical spelling/payload or strong M3 owner/value references.
for forbidden in [
    r"\bString\s+\w+\s*;",
    r"\bchar\[\]\s+\w+\s*;",
    r"\bbyte\[\]\s+\w+\s*;",
    r"\bM3String\s+\w+\s*;",
    r"\bM3StringOwner\s+\w+\s*;",
]:
    if re.search(forbidden, search_precompute):
        fail(f"M3StringSearchPrecompute retains forbidden payload/strong owner: {forbidden}")
if "WeakReference<M3StringOwner>" not in search_precompute:
    fail("M3StringSearchPrecompute must weakly key canonical owner")
if "private static final int SLOTS = 256;" not in search_precompute:
    fail("M3StringSearchPrecompute cache bound changed without invariant review")
if "private static final int MAX_PATTERN_UNITS = 8_192;" not in search_precompute:
    fail("M3StringSearchPrecompute pattern budget changed without invariant review")
if "final int[] prefix;" not in search_precompute:
    fail("prepared search plan lost forward KMP metadata")
if "final int[] reversePrefix;" not in search_precompute:
    fail("prepared search plan lost reverse KMP metadata")
if "return index;" not in search_precompute or "reverseUnit(pattern, matched)" not in search_precompute:
    fail("prepared reverse KMP execution path missing")
for encoding_marker in [
    "byte[] encode(Charset charset)",
    "private byte[] encodeUtf8()",
    "private byte[] encodeSingleByte(boolean asciiOnly)",
    "private byte[] encodeWithEncoder(Charset charset)",
    "byte[] encodeNoRepl(Charset charset)",
    "byte[] encodeUtf8NoRepl()",
    "private byte[] encodeWithEncoderNoRepl(Charset charset)",
]:
    if encoding_marker not in m3:
        fail(f"M3String direct byte projection missing: {encoding_marker}")
if "prepared.utf8Length" not in m3 or "prepared.codePointCount" not in m3:
    fail("M3String direct byte projection no longer consumes canonical length facts")
if "final int utf8Length;" not in facts or "final boolean ascii;" not in facts or "final boolean latin1;" not in facts:
    fail("M3StringFacts lost byte-encoding geometry")

for fragment in [
    "int found = indexOf(oldChar, 0, length());",
    "found = cursor < length() ? indexOf(oldChar, cursor, length()) : -1;",
]:
    if fragment not in m3:
        fail(f"M3 char replacement lost position-precompute reuse: {fragment}")
if "M3String replace(char oldChar, char newChar)" not in m3:
    fail("M3String canonical char replacement path missing")
# Literal replacement is deliberately split into bounded atoms: the JDK caller
# searches the mixed-side target first, then chooses an admitted M3 needle or a
# transient flat String needle. Do not require the removed monolithic overload.
for fragment in [
    "M3String replaceAt(M3String target, M3String replacement, int found)",
    "M3String replaceFlatTarget(String receiver, String target, M3String replacement, int found)",
    "private M3String replaceMatches(M3String target, String receiver, String flatTarget,",
    "found = !firstOnly && cursor <= length() - targetLength",
]:
    if fragment not in m3:
        fail(f"M3String literal replacement atom missing: {fragment}")
for fragment in [
    "sourceM3.replaceAt(targetM3, replacement, found)",
    "sourceM3.replaceFlatTarget(this, trgtStr, replacement, found)",
    "int found = indexOf(trgtStr);",
    "if (found < 0) return this;",
]:
    if fragment not in string:
        fail(f"String literal replacement dispatch contract missing: {fragment}")
if "Required length exceeds implementation limit" not in m3:
    fail("M3String literal replacement lost expansion OOME contract")
if "M3StringSearchPrecompute.prepare(checked)" not in m3:
    fail("M3String canonical search no longer reuses prepared operation metadata")
if "trigramSignal64" not in facts or "bigramSignal64" not in facts:
    fail("M3StringFacts lost canonical n-gram candidate facts")
if "prefixMayMatch" not in facts or "suffixMayMatch" not in facts:
    fail("M3StringFacts lost canonical boundary candidate facts")

if "private volatile M3String m3;" not in string:
    fail("java.lang.String no longer owns M3String")

# Decisions 47, 50 and 51 (doc/m3/string-lane/STRING_LAYOUT_INVARIANT.md): value holds the real bytes of every String,
# the zero-length sentinel is retired, and the byte and char shadows are fresh arrays filled in Java by the owners' bulk
# reads. The canonical text stays with the M3 owners; no shadow is cached by M3String.
def java_method(source: str, signature: str, where: str) -> str:
    """The body of the one method declared with this signature, up to its closing brace."""
    start = source.find(signature)
    if start < 0 or source.find(signature, start + 1) >= 0:
        fail(f"{where} must declare exactly one {signature}")
    line = source[source.rfind("\n", 0, start) + 1:start]
    indent = line[:len(line) - len(line.lstrip())]
    end = source.find(f"\n{indent}}}", start)
    if end < 0:
        fail(f"{where} lost the end of {signature}")
    return source[start:end]

if "String.COMPACT_STRINGS ? String.LATIN1 : String.UTF16" not in m3:
    fail("M3 canonical empty owner ignores CompactStrings mode")
for retired in ["nativeByteShadow", "nativeCharShadow"]:
    if retired in m3 or retired in native_string or retired in string:
        fail(f"retired JNI shadow returned: {retired}")
if "M3String" in native_string:
    fail("String.c is the upstream file again; M3 String code does not belong in it")
if re.search(r"^\s*(?:private|protected|static|final|volatile|transient|@Stable|\s)*(?:byte|char)\[\]\s+\w+\s*(?:;|=)",
             re.sub(r"(?m)^ {5,}.*$", "", m3), re.MULTILINE):
    fail("M3String retains a text array in a field")

# M3String may allocate caller-owned byte[] results because getBytes/charset encoding requires real Java arrays. Its
# char[] uses are the caller-owned char shadow and the bounded chunk of the case mapping; it never stages a whole text.
char_arrays = re.findall(r"new char\[([^\]]*)\]", m3)
if sorted(char_arrays) != ["1024", "length"]:
    fail("M3String stages canonical text through a Java char[]")
char_shadow = java_method(m3, "char[] charShadow()", "M3String")
for fragment in [
    "int length = length();",
    "char[] chars = new char[length];",
    "if (length != 0) getChars(0, length, chars, 0);",
    "return chars;",
]:
    if fragment not in char_shadow:
        fail(f"M3 char shadow is not a fresh bulk-filled array: {fragment}")
byte_shadow = java_method(m3, "byte[] materialize()", "M3String")
for fragment in [
    "boolean latin1Owner = coder() == String.LATIN1;",
    "if (String.COMPACT_STRINGS && (latin1Owner || prepared != null && prepared.latin1)) {",
    "if (length != 0) getBytes(latin1, 0, 0, String.LATIN1, length);",
    "byte[] utf16 = StringUTF16.newBytesFor(length);",
    "getBytes(utf16, 0, 0, String.UTF16, length);",
    "return StringUTF16.compress(utf16, 0, latin1, 0, length) == length ? latin1 : utf16;",
]:
    if fragment not in byte_shadow:
        fail(f"M3 byte shadow lost its bulk fill or canonical coder: {fragment}")
for label, body in [("byte", byte_shadow), ("char", char_shadow)]:
    if re.search(r"\b(?:for|while)\s*\(|charAt\(|\.at\(", body):
        fail(f"M3 {label} shadow reads its text one unit at a time")
if "CharBuffer.wrap(this)" not in m3:
    fail("generic charset encoding no longer reads canonical M3 String directly")

# Every constructor that admits its payload keeps value and coder in agreement with the admitted owner.
for fragment in [
    "private final byte[] value;",
    "this.value = direct.materialize();",
    "this.value = construction.storage.materialize();",
    "this.coder = shadowCoder(this.value, construction.storage.length());",
    "this.value = admittedBytes(construction.value, construction.coder, storage);",
    ": shadowCoder(this.value, storage.length());",
]:
    if fragment not in string:
        fail(f"String construction lost the real value bytes of decision 47: {fragment}")

# chValue is derived, filled once on the first whole-string demand and never handed out.
if not re.search(r"@Stable\s+private char\[\] chValue;", string):
    fail("String.chValue is no longer a @Stable derived array")
const_chars = java_method(string, "char[] constChars()", "String")
if "compareAndSetReference(this, ConstChars.OFFSET, null, chars)" not in const_chars \
        or "chars = layoutChars(value, coder);" not in const_chars:
    fail("String.constChars no longer publishes one array filled from value")
if "return constChars().clone();" not in java_method(string, "public char[] toCharArray()", "String"):
    fail("String.toCharArray hands out the shared const chars")

# Regex TQ integration is candidate-only and deliberately narrow. Literal find/search may
# reject proven absence, but anchored match/lookingAt and case-insensitive literal semantics stay
# entirely with the stock node engine.
for fragment in [
    "transient M3TQ m3Tq;",
    "has(LITERAL) && !has(CASE_INSENSITIVE)",
    "M3TQ.fromExact(List.of(pattern))",
]:
    if fragment not in pattern:
        fail(f"Pattern literal TQ compilation boundary missing: {fragment}")
for fragment in [
    "private static final int M3_TQ_MAX_UTF16_UNITS = 32_768;",
    "!(text instanceof String)",
    "M3TQ.precompute(text, this.from, to, M3_TQ_MAX_UTF16_UNITS)",
    "if (!m3TqAllowsSearch())",
    "this.hitEnd = true;",
]:
    if fragment not in matcher:
        fail(f"Matcher literal TQ search boundary missing: {fragment}")
match_method = re.search(
    r"boolean\s+match\(int from, int anchor\)\s*\{(?P<body>.*?)\n\s*\}",
    matcher,
    flags=re.DOTALL,
)
if not match_method or "m3TqAllowsSearch" in match_method.group("body"):
    fail("anchored Matcher.match must not use M3TQ candidate gate")

if "catch (OutOfMemoryError unavailable)" not in pattern:
    fail("Pattern literal TQ compile must fail open on precompute OOME")
if matcher.count("catch (OutOfMemoryError unavailable)") < 1:
    fail("Matcher literal TQ source precompute must fail open on OOME")
if "m3TqFactsText" in matcher:
    fail("Matcher TQ cache must not retain a duplicate strong input reference")
if "m3TqFacts = null;" not in matcher or "m3TqFactsFrom = -1;" not in matcher:
    fail("Matcher reset must invalidate cached TQ facts")

# Ordinary StringTable hashing must consume M3's exact Java hash directly. Defensive alternate
# halfsiphash remains UTF-16 based, and intern identity/equality stays with the existing table.
for fragment in [
    "if (!_alt_hash)",
    "return java_lang_String::hash_code_noupdate(val_oop);",
    "jchar* chars = java_lang_String::as_unicode_string_or_null(val_oop, length);",
    "return hash_string(chars, length, true);",
]:
    if fragment not in stringtable:
        fail(f"M3 StringTable hash path missing: {fragment}")

# Expensive donor facts with no JDK21 semantic consumer are intentional NO_PORTs. Adding one of
# these java.lang owners requires an explicit architecture/invariant revision and a real consumer.
for forbidden_path in [
    "src/java.base/share/classes/java/lang/M3StringLucenePostingPrecompute.java",
    "src/java.base/share/classes/java/lang/M3StringTweetyPrecompute.java",
    "src/java.base/share/classes/java/lang/M3StringReasoningPrecompute.java",
    "src/java.base/share/classes/java/lang/M3StringPrefixZ.java",
    "src/java.base/share/classes/java/lang/M3StringPalindromePrecompute.java",
    "src/java.base/share/classes/java/lang/M3StringSuffixDecision.java",
    "src/java.base/share/classes/java/lang/M3StringLcpPrecompute.java",
    "src/java.base/share/classes/java/lang/M3StringSuffixIndex.java",
    "src/java.base/share/classes/java/lang/M3StringPrecomputedStrings.java",
    "src/java.base/share/classes/java/lang/M3StringMappedPrecomputation.java",
    "src/java.base/share/classes/java/lang/M3StringLiteralSearchSummary.java",
    "src/java.base/share/classes/java/lang/M3StringPrefixFrontier.java",
    "src/java.base/share/classes/java/lang/M3StringExactWeightPrecomputation.java",
    "src/java.base/share/classes/java/lang/M3StringJoinedNativeSearch.java",
    "src/java.base/share/classes/java/lang/M3StringUtf16SearchImage.java",
]:
    if (ROOT / forbidden_path).exists():
        fail(f"unreviewed no-port String precompute owner appeared: {forbidden_path}")

for required_live_donor_family in [
    "IndexDictionary* / IndexLexicon*Image / MappedIndexDictionary / MappedIndexLexicon*\tSynexia/M3 mapped lexicon and index layer\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
    "IndexNGram* / MappedIndexNGram* / MIndexMutableNGramIndex / MIndexScopedNgrams\tjdk.internal.mindex.M3TQ only for exact String/regex trigram subset; otherwise donor index layer\tPARTIAL_SAFE_CONSUMPTION",
    "MIndexLiteralAutomaton / MIndexLiteralRangeEffects / MIndexLiteralSkipTable / MIndexLiteralEffectImage / MIndexLiteralNative\tjava.lang.M3StringSearchPrecompute + exact String search where semantically equivalent\tPARTIAL_SAFE_CONSUMPTION",
    "MIndexRegex* / IndexRegex* / MatIndexRegex* / Mapped*Regex* / regex accelerator providers\tjava.util.regex Pattern/Matcher + jdk.internal.mindex.M3TQ + optional internal accelerators\tPARTIAL_SAFE_CONSUMPTION",
    "IndexMask* / MIndexMask* / MIndexMasked* / MIndexCaseComposition\tjava.lang.M3StringPositionPrecompute for exact code-unit position facts; otherwise donor view/index layer\tPARTIAL_SAFE_CONSUMPTION",
    "IndexArtifactHash* / MIndexBlake3* / MIndexTreeHash256 / Mat*Hash* / MatMerkleHash / MIndexSignatureImage\tinternal artifact/hash service\tNOT_STRING_SEMANTICS",
    "MIndexPageableTree* / MIndexTokenSearchTree / MIndexVocabularySearchTree / MIndexCompositeSearchTrie / MIndex*SearchIndex / MIndexSearchEngine / MIndexSearchProgram / MIndexSearchQuery\tSynexia search/index/service layer\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
    "IndexWord* / LexicalFacts / LexiconFactsImage / MappedLexiconFacts / IndexPos* / language/model vocabulary images\tSynexia language/lexicon layer\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
    "MIndexMappedArrays / MIndexMappedByteStore / MIndexMappedBytes / MIndexMappedResolver / MIndexMappedStringResolver / MappedIndexStringStore / MappedMatIndexString*\tinternal storage/mapping adapters only where needed; otherwise donor storage layer\tPARTIAL_INTERNAL_STORAGE_COUNTERPART",
    "MIndexGpu* / Jni*Search* / Java*SearchAccelerator / CppPrepared* / GpuByteAutomaton*\toptional jdk.internal accelerator boundary\tOPTIONAL_INTERNAL",
    "MIndexBatchImage / MIndexSearchImage / MIndexPatternTruthImage / MIndexRegexTruthImage / MIndexBloom* / MIndexCodeTextSignalTrialImage / MIndexLongPostingImage / MIndexImageLimits\tSynexia batch/search publication layer\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
    "MatIndex*Image / MappedMat* / MappedMIndexStructuralBundle / MatIndexStringPositionIndex / MatIndexSuffixTrie\tSynexia materialized structural/index layer\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
]:
    if required_live_donor_family not in port_map:
        fail(f"live Synexia precompute family classification missing: {required_live_donor_family}")

for required_live_donor_mapping in [
    "MIndexPrecomputedStrings\tM3StringPool + M3MappedStringBacking + M3StringOwner.rangeFacts\tRESPONSIBILITY_SPLIT_INTERNAL",
    "MIndexMappedPrecomputation\tM3MappedStringBacking + M3StringPool mapped lexicon + internal fact owners\tPARTIAL_INTERNAL_STORAGE_COUNTERPART",
    "MIndexLiteralSearchSummary\tM3StringFacts + M3StringSearchPrecompute operations\tNO_RETAINED_SUMMARY_OBJECT",
    "MIndexMaskLiteralSearch\tM3StringPositionPrecompute + exact String search\tIMPLEMENTED",
    "MIndexPrefixFrontier\tno java.lang.String owner\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
    "MIndexExactWeightPrecomputation\tno java.lang.String owner\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
    "MIndexJoinedNativeSearch\toptional jdk.internal accelerator only\tOPTIONAL_INTERNAL",
    "IndexUtf16SearchImage\tno java.lang.String owner\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
    "MIndexPrecomputationLayout / MIndexLanguagePrecomputeStats\tno java.lang.String owner\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
]:
    if required_live_donor_mapping not in port_map:
        fail(f"live Synexia precompute classification missing: {required_live_donor_mapping}")

for required_mechanical_mapping in [
    "MIndexRe2MechanicalFacts.re2ProgramSize / re2GroupCount / re2NamedGroups\tjava.util.regex internal planning evidence only\tADVISORY_NO_EXTERNAL_DEPENDENCY",
    "MIndexLucenePostingPlan cost-led conjunction/disjunction schedule\tno java.lang.String owner\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
    "MIndexTweetyGraphQueryIndex / Tweety precompute families\tno java.lang.String owner\tDO_NOT_PORT_TO_JAVA_LANG_STRING",
]:
    if required_mechanical_mapping not in port_map:
        fail(f"mechanical donor mapping missing: {required_mechanical_mapping}")

for required_no_port in [
    "MIndexPrefixZ / MIndexPrefixZCache\tno current M3JDK21 owner\tDONOR_ONLY_NO_JDK21_CONSUMER",
    "MIndexPalindromePrecompute / Manacher facts\tno current M3JDK21 owner\tDONOR_ONLY_NO_JDK21_CONSUMER",
    "MIndexSuffixDecision / suffix DFA facts\tno current M3JDK21 owner\tDONOR_ONLY_NO_JDK21_CONSUMER",
    "LCP range-minimum precompute\tno current M3JDK21 suffix-index owner\tDONOR_ONLY_NO_JDK21_CONSUMER",
]:
    if required_no_port not in port_map:
        fail(f"String donor no-port classification missing: {required_no_port}")

# Donor class naming must not leak back into live VM symbols/layout.
for path, text in [
    ("vmSymbols.hpp", symbols),
    ("vmClassMacros.hpp", classes),
    ("javaClasses.inline.hpp", inline),
]:
    if "MIndexString" in text:
        fail(f"stale donor runtime name in {path}")

# HotSpot must consume canonical M3 coordinates, not String.value for M3 char access.
char_at = re.search(
    r"jchar\s+java_lang_String::char_at\([^)]*\)\s*\{(?P<body>.*?)\n\}",
    inline,
    flags=re.DOTALL,
)
if not char_at or "java_lang_M3String::char_at(storage, index)" not in char_at.group("body"):
    fail("HotSpot String::char_at does not route M3 values through M3String")

# Precompute is implementation-internal: String must expose none.
if re.search(r"\bpublic\b[^\n{;]*\bprecompute\s*\(", string, flags=re.IGNORECASE):
    fail("java.lang.String exposes precompute API")

# Critical String surfaces must remain M3-aware. We deliberately check named semantic
# entry points instead of trying to parse Java with regular expressions.
critical_surfaces = {
    "length": "M3String storage = m3();",
    "charAt": "M3String storage = m3();",
    "codePointAt": "if (m3() != null)",
    "codePointBefore": "if (m3() != null)",
    "codePointCount": "M3String storage = m3();",
    "getChars": "M3String storage = m3();",
    "equals": "M3String leftStorage = m3();",
    "compareTo": "if (leftM3 != null && leftM3.sameCoordinate(anotherString.m3())) {",
    "regionMatches": "M3String rightM3 = other.m3();",
    "startsWith": "M3String sourceM3 = m3();",
    "hashCode": "M3String storage = m3();",
    "indexOf(String)": "M3String sourceM3 = m3();",
    "bounded indexOf(String)": "sourceM3, str, beginIndex, endIndex);",
    "lastIndexOf(String)": "M3String storage = m3();",
    "prepared reverse search": "return M3StringPrecomputeBridge.lastIndexOf(storage, str, fromIndex);",
    "replace(char,char)": "M3String replaced = storage.replace(oldChar, newChar);",
    "replace(CharSequence,CharSequence)": "String replaced = m3Replace(storage, trgtStr, targetM3, replStr, replacementM3);",
    "replaceFirst(String,String)": "String replaced = storage.replaceLiteralRegex(this, regex, replacement, true);",
    "replaceAll(String,String)": "String replaced = storage.replaceLiteralRegex(this, regex, replacement, false);",
    "substring": "return M3StringPrecomputeBridge.substring(storage, beginIndex, endIndex);",
    "concat": "m3Concat(this, str)",
    "trim": "return M3StringPrecomputeBridge.trim(this, storage);",
    "strip": "return M3StringPrecomputeBridge.strip(this, storage);",
    "stripLeading": "return M3StringPrecomputeBridge.stripLeading(this, storage);",
    "stripTrailing": "return M3StringPrecomputeBridge.stripTrailing(this, storage);",
    "indexOfNonWhitespace": "if (storage != null) return M3StringPrecomputeBridge.edgeStart(storage, true);",
    "lastIndexOfNonWhitespace": "if (storage != null) return M3StringPrecomputeBridge.edgeEnd(storage, true);",
    "chars": "return storage.charsStream();",
    "codePoints": "return storage.codePointsStream();",
    "toCharArray": "return constChars().clone();",
    "getBytes(Charset)": "return storage != null ? storage.encode(charset) : encode(charset, coder(), value());",
    "getBytes(String)": "return storage != null ? storage.encode(charset) : encode(charset, coder(), value());",
    "getBytesUTF8NoRepl": "return storage != null ? storage.encodeUtf8NoRepl()",
    "getBytesNoRepl": "return storage.encodeNoRepl(cs);",
}
for surface, marker in critical_surfaces.items():
    if marker not in string:
        fail(f"critical String surface lost M3 route: {surface}")
# Decision 47: the value bytes are real for M3-backed Strings too, so value() is a plain field read.
if not re.search(r"\n    byte\[\] value\(\) \{\s*return value;\s*\}", string):
    fail("critical String surface lost M3 route: value")

# Recovered indexed regex replacement is a conservative literal atom, not a regex engine.
literal_history = read("m3/history/string-literal-replacement-lineage.tsv")
literal_test = read("test/jdk/java/lang/String/M3StringRegexReplacementTest.java")
if "Apache-2.0" not in read("m3/history/string-literal-replacement-notice.md"):
    fail("indexed literal replacement lost donor attribution")
if "Apache License" not in read("m3/history/licenses/Synexia-Apache-2.0.txt"):
    fail("indexed literal replacement lost retained donor license")
for pin in [
    "55af6236dc304042094fe05b26dceb4264ba0707",
    "866e3a99fd4101f7e21dd67f7db502f70cb38073",
    "3f49d5427c6060a0f76a9811f917900babe31c61",
    "a81137c8d8ea78031af9c1382de9170e9d051f518c023afa58fd4df2c148a76f",
    "Apache-2.0",
]:
    if pin not in literal_history:
        fail(f"indexed literal replacement history lost donor pin: {pin}")
literal_start = m3.find("    static boolean isLiteralRegex(String regex)")
literal_end = m3.find("    static int pow31(", literal_start)
if literal_start < 0 or literal_end < 0:
    fail("indexed literal replacement owner atom is absent")
literal_atom = m3[literal_start:literal_end]
literal_rules = java_method(m3, "static int literalRegex(String regex)", "M3String")
for marker in [
    "if (regex == null) return 0;",
    "regex.isEmpty() ? LITERAL_MATCHES : LITERAL_MATCHES | LITERAL_SEARCH;",
    "if (REGEX_METACHARACTERS.indexOf(unit) >= 0) return 0;",
    "if (Character.isSurrogate(unit)) rules &= ~LITERAL_SEARCH;",
]:
    if marker not in literal_rules:
        fail(f"literal regex rules lost a refusal: {marker}")
if r'REGEX_METACHARACTERS = "\\.^$|?*+()[]{}";' not in m3:
    fail("literal regex rules lost a metacharacter")
for marker in [
    "static boolean isLiteralRegex(String regex)",
    "static boolean isLiteralRegexReplacement(String regex, String replacement)",
    "return (literalRegex(regex) & LITERAL_SEARCH) != 0;",
    "if (!isLiteralRegex(regex) || replacement == null) return false;",
    "if (unit == '$' || unit == '\\\\') return false;",
    "String replaceLiteralRegex(String original, String regex, String replacement, boolean firstOnly)",
    "int found = original.indexOf(regex);",
    "if (found < 0) return original;",
    "M3String admitted = canonicalize(replacement);",
    "if (admitted == null) return null;",
    "return new String(replaceMatches(null, original, regex, admitted, found, firstOnly));",
    "found = !firstOnly && cursor <= length() - targetLength",
]:
    if marker not in literal_atom:
        fail(f"indexed literal replacement owner lost guard/composition: {marker}")
for marker in [
    "compiledRegex(regex).matcher(this).replaceFirst(replacement)",
    "compiledRegex(regex).matcher(this).replaceAll(replacement)",
    "return Pattern.compile(regex);",
    "return RegexMemo.compiled(regex);",
    "Pattern compiled = Pattern.compile(regex);",
]:
    if marker not in string:
        fail(f"regex replacement lost JDK semantic fallback: {marker}")
for marker in ["InMemoryJavaCompiler", "ByteCodeLoader", "Pattern.compile", "surrogate", "replaceFirst", "replaceAll"]:
    if marker not in literal_test:
        fail(f"indexed literal replacement test lost discriminator: {marker}")
if workflow.count("test/jdk/java/lang/String/M3StringRegexReplacementTest.java") != 2:
    fail("indexed literal replacement jtreg test must trigger and run in the existing workflow")

# Decision 50: a comparison first asks the O(1) gates of the M3 owners, then compares the value bytes exactly the way
# the JDK does. A gate may only prove a result; whatever it leaves open reaches the exact compare below it.
compare_to = java_method(string, "public int compareTo(String anotherString)", "String")
region = java_method(string, "public boolean regionMatches(int toffset, String other, int ooffset, int len)", "String")
for label, method, fragments in [
    ("compareTo", compare_to, [
        "if (leftM3 != null && leftM3.sameCoordinate(anotherString.m3())) {",
        "byte[] v1 = value();",
        "byte[] v2 = anotherString.value();",
        "if (coder == anotherString.coder()) {",
        "StringLatin1.compareTo(v1, v2)",
        "StringUTF16.compareTo(v1, v2)",
        "StringLatin1.compareToUTF16(v1, v2)",
        "StringUTF16.compareToLatin1(v1, v2)",
    ]),
    ("regionMatches", region, [
        "if (leftRange.sameCoordinate(rightRange)) return true;",
        "byte[] tv = value();",
        "byte[] ov = other.value();",
        "if (coder == other.coder()) {",
        "return ArraysSupport.mismatch(tv, toffset, ov, ooffset, len) < 0;",
        "if (StringLatin1.getChar(tv, toffset++) != StringUTF16.getChar(ov, ooffset++)) return false;",
        "if (StringUTF16.getChar(tv, toffset++) != StringLatin1.getChar(ov, ooffset++)) return false;",
    ]),
]:
    at = 0
    for fragment in fragments:
        at = method.find(fragment, at)
        if at < 0:
            fail(f"M3 exact comparison route missing or out of order in {label}: {fragment}")

# M3 direct stream traversal must remain array-free and exact.
for fragment in [
    "IntStream charsStream()",
    "IntStream codePointsStream()",
    "private static final class CharsSpliterator implements Spliterator.OfInt",
    "private static final class CodePointsSpliterator implements Spliterator.OfInt",
    "Character.isLowSurrogate(units.at(mid))",
    "Character.isHighSurrogate(units.at(mid - 1))",
    "Character.toCodePoint(first, second)",
]:
    if fragment not in m3:
        fail(f"M3 direct stream traversal missing: {fragment}")
if "Spliterator.SIZED\n                    | Spliterator.SUBSIZED" not in m3:
    fail("M3 chars spliterator lost exact sizing")
codepoint_start = m3.find("private static final class CodePointsSpliterator")
codepoint_end = m3.find("private boolean isWholeOwner()", codepoint_start)
if codepoint_start < 0 or codepoint_end < 0:
    fail("M3 code-point spliterator block missing")
codepoint_block = m3[codepoint_start:codepoint_end]
if "Spliterator.SIZED" in codepoint_block or "Spliterator.SUBSIZED" in codepoint_block:
    fail("M3 code-point spliterator must not claim code-unit size as code-point size")

# Canonical equality may use Java hash only as a negative filter. Equal hashes still require
# exact UTF-16 comparison because collisions are part of the String.hashCode contract.
gate = java_method(m3, "static int equalityGate(", "M3String")
for fragment in [
    "if (leftStorage == null || rightStorage == null) {",
    "return flat.length() != storage.length() || flat.cachedHashDiffers(storage)",
    "if (leftStorage.sameCoordinate(rightStorage)) return GATE_EQUAL;",
    "boolean whole = leftStorage.isWholeOwner() && rightStorage.isWholeOwner();",
    "if (whole && M3StringImmediate.sameText(leftStorage.owner, rightStorage.owner)) {",
    "if (leftStorage.length() != rightStorage.length()) return GATE_UNEQUAL;",
    "return leftStorage.owner.javaHash != rightStorage.owner.javaHash",
    "M3StringFacts leftFacts = leftStorage.factsIfPrepared();",
    "M3StringFacts rightFacts = rightStorage.factsIfPrepared();",
    "return leftFacts != null && rightFacts != null && leftFacts.javaHash != rightFacts.javaHash",
]:
    if fragment not in gate:
        fail(f"M3 collision-safe equality path missing: {fragment}")
# GATE_EQUAL comes from the same coordinate or the same immediate text only, never from an equal hash.
if (gate.count("GATE_EQUAL") != 2 or len(re.findall(r"\? GATE_UNEQUAL : GATE_UNKNOWN;", gate)) != 3
        or re.search(r"\bfor\b|\bwhile\b|\.facts\(\)", gate)):
    fail("M3 equality gate no longer answers in O(1) or accepts an equal hash as equal text")
equals_method = java_method(string, "public boolean equals(Object anObject)", "String")
at = 0
for fragment in [
    "int known = M3String.equalityGate(this, leftStorage, aString, rightStorage);",
    "if (known != M3String.GATE_UNKNOWN) {",
    "return known == M3String.GATE_EQUAL;",
    "return (!COMPACT_STRINGS || this.coder == aString.coder)",
    "&& StringLatin1.equals(value, aString.value);",
]:
    at = equals_method.find(fragment, at)
    if at < 0:
        fail(f"M3 collision-safe equality path missing or out of order in String.equals: {fragment}")

# codePointCount is executable geometry: when it equals UTF-16 length there are no surrogate
# pairs, so code-point offsets are identical to code-unit offsets. All other cases delegate to
# Character.offsetByCodePoints for exact JDK boundary/exception behavior.
for fragment in [
    "M3StringFacts prepared = storage.factsIfPrepared();",
    "storage.coder() == LATIN1",
    "prepared.codePointCount == storage.length()",
    "long result = (long) index + codePointOffset;",
    "return Character.offsetByCodePoints(this, index, codePointOffset);",
]:
    if fragment not in string:
        fail(f"M3 code-point offset fact route missing: {fragment}")

# Negative filters must reuse existing range facts; they must not force an O(n) fact scan before
# an O(n) exact comparison.
for fragment in [
    "M3StringFacts factsIfPrepared()",
    "owner.rangeFactsIfPrepared(value)",
    "final M3StringFacts rangeFactsIfPrepared(long coordinate)",
]:
    if fragment not in (m3 + owner):
        fail(f"M3 prepared-fact reuse path missing: {fragment}")

# Range hashes and ASCII case hashes are negative filters only; exact comparison remains in
# String.regionMatches for every surviving candidate.
for fragment in [
    "leftRange.factsIfPrepared()",
    "rightRange.factsIfPrepared()",
    "leftFacts.javaHash != rightFacts.javaHash",
    "leftFacts.asciiLowerHash != rightFacts.asciiLowerHash",
    "leftFacts.asciiUpperHash != rightFacts.asciiUpperHash",
    "leftFacts.asciiTitleHash != rightFacts.asciiTitleHash",
]:
    if fragment not in string:
        fail(f"M3 region precompute filter missing: {fragment}")
region_ci = java_method(string, "public boolean regionMatches(boolean ignoreCase, int toffset,", "String")
for label, method, gate_end, exact in [
    ("exact", region, "leftFacts.javaHash != rightFacts.javaHash", "ArraysSupport.mismatch(tv, toffset, ov, ooffset, len) < 0"),
    ("case-insensitive", region_ci, "leftFacts.asciiTitleHash != rightFacts.asciiTitleHash",
     "StringLatin1.regionMatchesCI(tv, toffset, ov, ooffset, len)"),
]:
    if not 0 <= method.find(gate_end) < method.find(exact):
        fail(f"{label} region comparison missing after precompute filter")
    if re.search(r"Hash == ", method):
        fail(f"{label} region comparison accepts an equal hash")
for fragment in [
    "&& leftFacts.ascii && rightFacts.ascii",
    "StringUTF16.regionMatchesCI(tv, toffset, ov, ooffset, len)",
    "StringLatin1.regionMatchesCI_UTF16(tv, toffset, ov, ooffset, len)",
    "StringUTF16.regionMatchesCI_Latin1(tv, toffset, ov, ooffset, len)",
]:
    if fragment not in region_ci:
        fail(f"case-insensitive region comparison lost a guard or coder pair: {fragment}")

# Case conversion of an M3-backed String runs on its canonical units for every locale. The conditional mappings
# (Turkish, Azeri, Lithuanian, final sigma, dotted I) stay with the JDK's own rule owner.
for signature, mapper in [
    ("public String toLowerCase(Locale locale) {", "M3String mapped = storage.caseMap(this, locale, false);"),
    ("public String toUpperCase(Locale locale) {", "M3String mapped = storage.caseMap(this, locale, true);"),
]:
    method = java_method(string, signature, "String")
    for fragment in [
        "if (storage != null) {",
        mapper,
        "return mapped == storage ? this : new String(mapped);",
    ]:
        if fragment not in method:
            fail(f"M3 locale-case boundary missing in {signature}: {fragment}")
case_map = java_method(m3, "M3String caseMap(String source, java.util.Locale locale, boolean upper)", "M3String")
for fragment in [
    'language == "tr" || language == "az" || language == "lt"',
    "String language = locale.getLanguage();",
    "if (first == length) return this;",
    r"(!upper && (codePoint == '\u03a3' || codePoint == '\u0130'))",
    "ConditionalSpecialCasing.toUpperCaseEx(source, index, locale)",
    "ConditionalSpecialCasing.toLowerCaseEx(source, index, locale)",
    "Character.toUpperCaseCharArray(codePoint)",
    "ConditionalSpecialCasing.toLowerCaseCharArray(source, index, locale)",
    "output = new char[1024];",
]:
    if fragment not in case_map:
        fail(f"M3 locale-case mapper lost an exact rule: {fragment}")
if "M3String asciiCase(boolean upper)" not in m3:
    fail("M3 ASCII case mapper missing")

# Builder coder selection may use exact M3 range facts locally. This does not change the
# String/HotSpot coder; it only avoids inflating a Latin1 builder for a Latin1-only M3 range.
for fragment in [
    "M3String storage = input.m3();",
    "if (storage.coder() != LATIN1 && !storage.facts().latin1) {",
]:
    if fragment not in abstract_builder:
        fail(f"AbstractStringBuilder M3 range-coder decision missing: {fragment}")

# AbstractStringBuilder must not materialize M3 String.value() while appending String ranges.
for fragment in [
    "M3String storage = s.m3();",
    "s.getBytes(this.value, off, this.count, LATIN1, end - off);",
    "s.getBytes(this.value, i, j, UTF16, end - i);",
    "s.getBytes(this.value, off, this.count, UTF16, end - off);",
]:
    if fragment not in abstract_builder:
        fail(f"AbstractStringBuilder M3 bulk String append route missing: {fragment}")

# Existing M3 storage remains the execution owner for repeat; the admission/join feature gate
# controls creation of M3 storage, not operations on a String that already owns it.
if ("M3String storage = m3();" not in string
        or "return new String(storage.repeat(count));" not in string):
    fail("M3-backed repeat no longer executes on canonical storage")

# Once a String is already M3-backed, range preservation is not optional composition.
# substring must keep the same canonical owner+coordinate regardless of the admission/join gate.
if ("M3String storage = m3();" not in string
        or "return M3StringPrecomputeBridge.substring(storage, beginIndex, endIndex);" not in string
        or "return new String(source.slice(beginIndex, endIndex));" not in precompute_bridge):
    fail("M3-backed substring no longer preserves canonical owner+coordinate directly")

if "if (java_lang_String::is_m3_joined(java_string))" not in dedup:
    fail("String deduplication is not fail-closed for M3-backed values")
if "if (UseM3StringStorage)" not in stringopts:
    fail("legacy C2 StringConcat optimization is not disabled for M3 storage")
if "if (java_lang_String::is_m3_joined(string))" not in archive_writer:
    fail("CDS String sizing is not fail-closed for M3 values")


# Escape translation must scan canonical M3 storage and rebuild from slices/unit atoms; the
# stock char[] implementation remains fallback-only for non-M3 Strings.
for fragment in [
    "M3String translateEscapes()",
    "pieces.add(M3StringPool.internUnit(escaped))",
    "return new String(storage.translateEscapes());",
]:
    if fragment not in (m3 + string):
        fail(f"M3 translateEscapes canonical route missing: {fragment}")

if ("if (M3String.admissionEnabled())" not in string
        or "return new String(M3StringPool.internUnit(c));" not in string):
    fail("String.valueOf(char) does not use direct M3 unit interning after activation")

# Exact single-byte charset ingress may bypass decoded compact byte[] staging only when the
# mapping is exact: ISO-8859-1, or all-ASCII UTF-8/US-ASCII. Other decoding stays stock-authority.
for fragment in [
    "maybeAdmitDecodedSingleByte(charset, bytes, offset, length)",
    "charset == ISO_8859_1.INSTANCE",
    "charset == UTF_8.INSTANCE || charset == US_ASCII.INSTANCE",
    "StringCoding.countPositives(bytes, offset, length) == length",
    "M3String.admitLatin1Bytes(bytes, offset, length)",
    "M3StringPool.internLatin1Bytes(source, offset, length)",
    "M3StringAtom.localLatin1Bytes(",
]:
    if fragment not in (string + m3 + pool + atom):
        fail(f"M3 exact byte-array ingress missing: {fragment}")

# Mutable code-point input is snapshotted once before the pool reads it in multiple passes.
# The private snapshot is ingress, not a retained second canonical spelling store.
for fragment in [
    "M3String direct = maybeAdmitCodePoints(codePoints, offset, count);",
    "M3String.admitCodePoints(Arrays.copyOfRange(value, offset, offset + count), 0, count)",
    "M3StringPool.internCodePoints(source, offset, count)",
    "M3StringAtom.localCodePoints(",
    "throw new IllegalArgumentException(Integer.toString(cp));",
]:
    if fragment not in (string + m3 + pool + atom):
        fail(f"M3 direct code-point ingress missing: {fragment}")

# StringBuilder ingress reads its compact backing directly and snapshots once into M3.
for fragment in [
    "M3String direct =",
    "maybeAdmitCompact(",
    "M3String.admitCompactBytes(value, sourceOffset, length, sourceCoder)",
    "M3StringPool.internCompactBytes(source, sourceOffset, length, sourceCoder)",
    "M3StringAtom.localCompactBytes(",
]:
    if fragment not in (string + m3 + pool + atom):
        fail(f"M3 direct StringBuilder ingress missing: {fragment}")

if "return internCompactBytes(value, 0, value.length >> coder, coder);" not in pool:
    fail("M3 scalar ingress bypasses canonical coder normalization")

# Mutable char[] ingress snapshots the selected range before multipass native admission.
# Preserve this JDK-8311906 safety boundary; do not feed a concurrently mutable caller array
# into separate coder-selection and payload-copy passes or stage through compact byte[].
for fragment in [
    "M3String direct = maybeAdmit(value, off, len);",
    "M3String.admit(Arrays.copyOfRange(value, offset, offset + length), 0, length)",
    "M3StringPool.internChars(source, offset, length)",
    "M3StringAtom.localChars(source, offset, length, coder, id, hash64)",
]:
    if fragment not in (string + m3 + pool + atom):
        fail(f"M3 direct char-array ingress missing: {fragment}")

# Empty-target literal replacement is defined at every UTF-16 code-unit boundary, including
# between surrogate halves. M3 preserves that exact contract without StringBuilder flattening.
for fragment in [
    "M3String replaceEmptyTarget(M3String replacement)",
    "pieces.add(slice(index, index + 1));",
    "return new String(sourceM3.replaceEmptyTarget(replacementM3));",
]:
    if fragment not in (m3 + string):
        fail(f"M3 empty-target replacement route missing: {fragment}")

# Canonical single-unit transforms must re-enter the native pool directly rather than create
# temporary one-character String/byte[] payloads.
if ("String.COMPACT_STRINGS" not in pool
        or "&& mappedLatin1(address, lengths[row], bigEndian)" not in pool):
    fail("mapped M3 lexicon coder ignores CompactStrings mode")
if "String.COMPACT_STRINGS && StringLatin1.canEncode(unit)" not in pool:
    fail("M3 direct unit interning ignores CompactStrings mode")

for fragment in [
    "static M3String internUnit(char unit)",
    "active.findUnit(unit)",
    "return M3String.whole(active.atom(row))",
    "M3StringAtom.localUnit(unit, coder, id, hash64)",
    "existing.charAt(0) == unit",
    "int findUnit(char unit)",
]:
    if fragment not in pool:
        fail(f"M3 direct unit interning missing: {fragment}")
for fragment in [
    "M3StringPool.internUnit(mapped)",
    "M3StringPool.internUnit(newChar)",
]:
    if fragment not in m3:
        fail(f"M3 canonical transform still detours through String: {fragment}")
if "canonicalize(String.valueOf(mapped))" in m3 or "canonicalize(String.valueOf(newChar))" in m3:
    fail("M3 canonical single-unit transform reintroduced one-char String churn")

# VM-local native atoms are weakly indexed and released exactly once when their owners die.
# Mask Java comments and literals before checking token/brace structure so prose cannot satisfy
# a lifecycle invariant and braces in strings cannot forge a monitor scope.
def java_mask_non_code(source: str, *, allow_non_code_unicode: bool = False) -> str:
    unicode_escapes = {match.start(): int(match.group()[match.group().rfind("u") + 1:], 16)
                       for match in re.finditer(r"\\u+[0-9a-fA-F]{4}", source)}
    seen_unicode_escapes = set()
    if unicode_escapes and not allow_non_code_unicode:
        fail("VM-local M3 pool uses Java Unicode escapes; lifecycle review required")
    chars = list(source)
    state = "code"
    index = 0

    def blank(position: int) -> None:
        if chars[position] not in "\r\n":
            chars[position] = " "

    while index < len(source):
        char = source[index]
        pair = source[index:index + 2]
        if index in unicode_escapes:
            unit = unicode_escapes[index]
            # Unicode translation precedes Java tokenization. Never admit a scope
            # delimiter or a translated escape inside a quoted literal. Unicode
            # in identifiers, code, text blocks or skipped escape positions needs
            # a separate review; the existing String owner uses none of these.
            if (state not in ("line_comment", "block_comment", "string", "character")
                    or unit in (0x000A, 0x000D, 0x0022, 0x0027, 0x002A, 0x002F)
                    or (unit == 0x005C and state not in ("line_comment", "block_comment"))):
                fail("M3 cursor owner has a structural Java Unicode escape; review required")
            seen_unicode_escapes.add(index)
        if state == "line_comment":
            blank(index)
            if char == "\n":
                state = "code"
            index += 1
        elif state == "block_comment":
            blank(index)
            if pair == "*/":
                blank(index + 1)
                state = "code"
                index += 2
            else:
                index += 1
        elif state in ("string", "character"):
            blank(index)
            if char == "\\":
                if index + 1 < len(source):
                    blank(index + 1)
                index += 2
            elif (state == "string" and char == '"') or (state == "character" and char == "'"):
                state = "code"
                index += 1
            else:
                index += 1
        elif state == "text_block":
            blank(index)
            if char == "\\":
                if index + 1 < len(source):
                    blank(index + 1)
                index += 2
            elif source.startswith('"""', index):
                blank(index + 1)
                blank(index + 2)
                state = "code"
                index += 3
            else:
                index += 1
        elif pair == "//":
            blank(index)
            blank(index + 1)
            state = "line_comment"
            index += 2
        elif pair == "/*":
            blank(index)
            blank(index + 1)
            state = "block_comment"
            index += 2
        elif source.startswith('"""', index):
            blank(index)
            blank(index + 1)
            blank(index + 2)
            state = "text_block"
            index += 3
        elif char == '"':
            blank(index)
            state = "string"
            index += 1
        elif char == "'":
            blank(index)
            state = "character"
            index += 1
        else:
            index += 1
    if state in ("block_comment", "string", "character", "text_block"):
        fail("VM-local M3 pool has unterminated Java comment or literal")
    if seen_unicode_escapes != set(unicode_escapes):
        fail("M3 cursor owner has an unreviewed Java Unicode escape position")
    return "".join(chars)

pool_code = java_mask_non_code(pool)
for fragment in [
    "ReferenceQueue<M3StringAtom> LOCAL_QUEUE",
    "ArrayList<LocalRef> values",
    "extends WeakReference<M3StringAtom>",
    "AtomicLong LOCAL_NATIVE_BYTES",
    "final long retainedBytes;",
    "created.nativePayloadBytes()",
    "private boolean released;",
]:
    if fragment not in pool_code:
        fail(f"VM-local M3 atom lifecycle missing: {fragment}")
if "ArrayList<M3StringAtom> values" in pool_code:
    fail("VM-local M3 atom pool strongly retains native atoms")

def java_block_end(code: str, opening: int) -> int:
    depth = 0
    for index in range(opening, len(code)):
        if code[index] == "{":
            depth += 1
        elif code[index] == "}":
            depth -= 1
            if depth == 0:
                return index
    return -1

local_release_start = pool_code.find("void releaseNative()")
local_release_open = pool_code.find("{", local_release_start)
local_release_end = java_block_end(pool_code, local_release_open)
if local_release_start < 0 or local_release_open < 0 or local_release_end < 0:
    fail("VM-local M3 atom native release method missing")
local_release = pool_code[local_release_start:local_release_end + 1]
if re.sub(r"\s+", "", local_release) != (
        "voidreleaseNative(){if(!released){released=true;"
        "if(address!=0L)UNSAFE.freeMemory(address);release(retainedBytes);}}"):
    fail("VM-local M3 release method control flow changed")

accounting_start = pool_code.find("private static void release(long bytes)")
accounting_open = pool_code.find("{", accounting_start)
accounting_end = java_block_end(pool_code, accounting_open)
if accounting_start < 0 or accounting_open < 0 or accounting_end < 0:
    fail("VM-local M3 native budget release helper missing")
accounting = pool_code[accounting_start:accounting_end + 1]
if re.sub(r"\s+", "", accounting) != (
        "privatestaticvoidrelease(longbytes){LOCAL_NATIVE_BYTES.addAndGet(-bytes);}"):
    fail("VM-local M3 native budget release control flow changed")

# Every local admission publishes through the one exception-safe retain helper.
if pool_code.count("new LocalRef(") != 1:
    fail("VM-local M3 LocalRef construction paths changed")
retain_start = pool_code.find("private static M3String retain(")
retain_open = pool_code.find("{", retain_start)
retain_end = java_block_end(pool_code, retain_open)
if retain_start < 0 or retain_open < 0 or retain_end < 0:
    fail("VM-local M3 LocalRef retain path missing")
retain_method = pool_code[retain_start:retain_end + 1]
if re.sub(r"\s+", "", retain_method) != (
        "privatestaticM3Stringretain(LocalBucketbucket,Fingerprintfingerprint,"
        "M3StringAtomcreated,longbytes){LocalRefreference=null;booleanretained=false;"
        "try{reference=newLocalRef(created,fingerprint,bucket,bytes);"
        "bucket.values.add(reference);retained=true;returnM3String.whole(created);"
        "}finally{if(!retained){if(reference==null){UNSAFE.freeMemory(created.address);"
        "release(bytes);}else{reference.releaseNative();}}}}"):
    fail("VM-local M3 retain path lost owner binding or exception-safe publication cleanup")
local_ref_class = pool_code.find("static final class LocalRef extends WeakReference<M3StringAtom>")
constructor_start = pool_code.find("LocalRef(", local_ref_class)
constructor_open = pool_code.find("{", constructor_start)
constructor_end = java_block_end(pool_code, constructor_open)
if local_ref_class < 0 or constructor_start < 0 or constructor_open < 0 or constructor_end < 0:
    fail("VM-local M3 LocalRef constructor ownership missing")
constructor = pool_code[constructor_start:constructor_end + 1]
if re.sub(r"\s+", "", constructor) != (
        "LocalRef(M3StringAtomvalue,Fingerprintfingerprint,LocalBucketbucket,"
        "longretainedBytes){super(value,LOCAL_QUEUE);this.fingerprint=fingerprint;"
        "this.bucket=bucket;this.address=value.address;this.retainedBytes=retainedBytes;}"):
    fail("VM-local M3 LocalRef constructor no longer binds its owning bucket")
if re.search(r"::\s*retain\b", pool_code) or len(re.findall(r"\bretain\s*\(", pool_code)) != 6:
    fail("VM-local M3 retain helper escaped or its complete caller set changed")

# Every call must remain a direct invocation; an escaping bound method reference is unsafe.
if re.search(r"::\s*releaseNative\b", pool_code):
    fail("VM-local M3 native release method reference escaped its monitor")
release_calls = list(re.finditer(r"\breference\.releaseNative\(\)\s*;", pool_code))
release_invocations = list(re.finditer(r"\.\s*releaseNative\s*\(\s*\)\s*;", pool_code))
if len(release_calls) != 7 or len(release_invocations) != len(release_calls):
    fail("VM-local M3 native release call sites changed or use another receiver")
bucket_monitors = []
for monitor in re.finditer(r"\bsynchronized\s*\(\s*bucket\s*\)\s*\{", pool_code):
    opening = pool_code.find("{", monitor.start())
    closing = java_block_end(pool_code, opening)
    if closing < 0:
        fail("VM-local M3 bucket monitor has unbalanced Java braces")
    bucket_monitors.append((monitor.start(), opening, closing))
def require_bucket_locked_owner(position: int, label: str) -> None:
    enclosing = [scope for scope in bucket_monitors
                 if scope[1] < position < scope[2]]
    if not enclosing:
        fail(f"VM-local M3 {label} escaped its LocalBucket monitor")
    monitor_start, _, _ = max(enclosing, key=lambda scope: scope[0])
    canonical_bucket = (
        "LocalBucket bucket = LOCAL.computeIfAbsent(fingerprint, ignored -> new LocalBucket());"
    )
    declaration_start = pool_code.rfind(
        "LocalBucket bucket", max(0, monitor_start - 512), monitor_start)
    if declaration_start < 0 or not pool_code.startswith(canonical_bucket, declaration_start):
        fail(f"VM-local M3 {label} is not under its canonical bucket")
    declaration_end = declaration_start + len(canonical_bucket)
    if pool_code[declaration_end:monitor_start].strip():
        fail(f"VM-local M3 {label} bucket is not locked immediately after canonical lookup")
    body_before_owner_use = pool_code[monitor_start:position]
    if re.search(r"\bbucket\s*=(?!=)", body_before_owner_use):
        fail(f"VM-local M3 {label} reassigns the locked bucket")
    if re.search(r"->|\bnew\b|\bclass\b", body_before_owner_use):
        fail(f"VM-local M3 {label} is deferred or nested")

retain_calls = list(re.finditer(
    r"\bretain\(bucket, fingerprint, created, (?:byteLength|retainedBytes)\)", pool_code))
if len(retain_calls) != 5:
    fail(f"VM-local M3 retain call count changed: {len(retain_calls)}")
for retain_call in retain_calls:
    require_bucket_locked_owner(retain_call.start(), "retain call")
# No caller publishes directly: each of the five checked calls transfers the same locked
# bucket into retain(), whose exact body above owns allocation-failure rollback.
if re.search(r"bucket\.values\.add\(new LocalRef", pool_code):
    fail("VM-local M3 direct publication bypasses exception-safe retain")

canonical_release_calls = 0
queued_release_calls = 0
retained_failure_release_calls = 0
for call in release_calls:
    if retain_open < call.start() < retain_end:
        # This helper inherits its monitor from every exhaustively checked call site.
        # Its exact finally/retained/reference-null control flow was checked above.
        retained_failure_release_calls += 1
        continue
    enclosing = [scope for scope in bucket_monitors
                 if scope[1] < call.start() < scope[2]]
    if not enclosing:
        fail("VM-local M3 native release call escaped its LocalBucket monitor")
    monitor_start, _, _ = max(enclosing, key=lambda scope: scope[0])
    prefix = pool_code[max(0, monitor_start - 512):monitor_start]
    body_before_call = pool_code[monitor_start:call.start()]
    normalized_body = re.sub(r"\s+", "", body_before_call)
    iterated_bucket_ref = (
        "LocalBucket bucket = LOCAL.computeIfAbsent(fingerprint, ignored -> new LocalBucket());" in prefix
        and normalized_body == (
            "synchronized(bucket){if(bucket.retired)continue;try{"
            "for(Iterator<LocalRef>iterator=bucket.values.iterator();iterator.hasNext();){"
            "LocalRefreference=iterator.next();M3StringAtomexisting=reference.get();"
            "if(existing==null){iterator.remove();"
        )
        and len(re.findall(r"\breference\s*=(?!=)", body_before_call)) == 1
    )
    queue_loop = pool_code.rfind(
        "while ((reference = (LocalRef) LOCAL_QUEUE.poll()) != null)", 0, monitor_start)
    queued_bucket_ref = (
        queue_loop >= 0
        and "LocalBucket bucket = reference.bucket;" in prefix
        and normalized_body == "synchronized(bucket){bucket.values.remove(reference);"
        and len(re.findall(r"\breference\s*=(?!=)", pool_code[queue_loop:call.start()])) == 1
    )
    if iterated_bucket_ref:
        canonical_release_calls += 1
    elif queued_bucket_ref:
        queued_release_calls += 1
    else:
        fail("VM-local M3 release is not protected by its LocalRef-owning bucket")
if canonical_release_calls != 5 or queued_release_calls != 1 or retained_failure_release_calls != 1:
    fail("VM-local M3 owner-to-bucket release paths changed")

# The frozen index is optional metadata over exact UTF-16 payloads. Check code tokens,
# not comments, and keep the previous native-owner lifecycle checks above intact.
def check_pool_precompute(source: str, frozen_index_source: str) -> None:
    from hashlib import sha256
    code = java_mask_non_code(source)
    compact = re.sub(r"\s+", "", code)

    def require(fragment: str, label: str) -> None:
        if fragment not in compact:
            fail("M3 pool precompute invariant: " + label)

    def body(signature: str) -> str:
        start = code.find(signature)
        if start < 0 or code.find(signature, start + len(signature)) >= 0:
            fail("M3 pool precompute method missing or duplicated: " + signature)
        opening = code.find("{", start)
        closing = java_block_end(code, opening)
        if opening < 0 or closing < 0:
            fail("M3 pool precompute method scope invalid: " + signature)
        return code[opening + 1:closing]

    def normalized(signature: str) -> str:
        return re.sub(r"\s+", "", body(signature))

    local_helper = normalized("private static void retireEmptyLocalBucket(")
    if sha256(local_helper.encode("utf-8")).hexdigest() != (
            'b9c8a1b968d29738855a1b16a9636f932aca5a00e13d49ddcc3b9b6c3ce959d7'):
        fail("M3 empty local bucket must retire under exact bucket identity")
    tuple_helper = normalized("private static void retireEmptyTupleBucket(")
    if sha256(tuple_helper.encode("utf-8")).hexdigest() != (
            '673217bddf52b9f9c81620ed181923c12dbd6cc392054b326bc604c2fc036d72'):
        fail("M3 empty tuple bucket must retire under exact bucket identity")
    require("retireEmptyTupleBucket(LongrouteKey,TupleBucketbucket)",
            "tuple cleanup reuses its existing boxed map key")
    require("LongrouteKey=tupleRouteKey(left,right,javaHash,totalLength,coder);",
            "tuple map key is boxed once before retries and cleanup")

    for signature, retirement in [
        ("static M3String internCodePoints(", "retireEmptyLocalBucket(fingerprint,bucket);"),
        ("static M3String internCompactBytes(", "retireEmptyLocalBucket(fingerprint,bucket);"),
        ("static M3String internLatin1Bytes(", "retireEmptyLocalBucket(fingerprint,bucket);"),
        ("static M3String internChars(", "retireEmptyLocalBucket(fingerprint,bucket);"),
        ("static M3String internUnit(", "retireEmptyLocalBucket(fingerprint,bucket);"),
        ("private static M3String internTuple(", "retireEmptyTupleBucket(routeKey,bucket);"),
    ]:
        method = body(signature)
        monitors = list(re.finditer(r"\bsynchronized\s*\(\s*bucket\s*\)\s*\{", method))
        if len(monitors) != 1:
            fail("M3 pool admission monitor changed: " + signature)
        opening = method.find("{", monitors[0].start())
        closing = java_block_end(method, opening)
        monitor = method[opening + 1:closing]
        if not re.match(r"\s*if\s*\(bucket\.retired\)\s*continue;\s*try\s*\{", monitor):
            fail("M3 empty bucket retirement must retain the guarded retry before try")
        try_open = monitor.find("{", monitor.find("try"))
        try_close = java_block_end(monitor, try_open)
        remainder = re.sub(r"\s+", "", monitor[try_close + 1:])
        if remainder != "finally{" + retirement + "}":
            fail("M3 empty bucket retirement must be unconditional inside the owner monitor")
    if compact.count("retireEmptyLocalBucket(fingerprint,bucket);") != 5:
        fail("M3 empty local bucket retirement call paths changed")
    if compact.count("retireEmptyTupleBucket(routeKey,bucket);") != 1:
        fail("M3 empty tuple bucket retirement call paths changed")

    for fragment, label in [
        ("privatefinalint[]exactRows;", "immutable primitive slots"),
        ("privatefinalbyte[]coders;", "immutable coder rows"),
        ("privatefinalM3FrozenLexiconIndexexactIndex;", "one frozen index owner"),
        ("this.exactIndex=preparedIndex!=null?preparedIndex:M3FrozenLexiconIndex.buildExact(offsets.length,this::exactKeyForRow,this::sameExactRows);", "complete immutable UTF-16 key and exact duplicate authority"),
        ("this.exactRows=exactIndex.rows();", "same immutable row lane"),
        ("privatestaticfinallongLATIN1_GEOMETRY=1L<<Integer.SIZE;", "coder geometry bit"),
    ]:
        require(fragment, label)

    if sha256(normalized("private static int[] buildExactIndex(").encode("utf-8")).hexdigest() != (
            'c72607c29367d88b05f518ce743755cfb1e51774f7cb151b2a9b46d2088962cb'):
        fail("M3 frozen compatibility hook must reuse the same complete index owner")
    if sha256(normalized("private static byte[] allocateCoders(").encode("utf-8")).hexdigest() != (
            'bd68f7fee13680a70f29e9c1a7109ecd5ae19b2ae1a865b95bc021409f0c1c05'):
        fail("M3 coder metadata allocation must retain exact fallback on optional allocation failure")
    if sha256(normalized("private static byte coderFromGeometry(").encode("utf-8")).hexdigest() != (
            '46e575d3f427b8c3148f0afb966f49bebb6f33aedfe4470362dfc32650bfbe4d'):
        fail("M3 prepared coder must honor CompactStrings and validated Latin-1 geometry")
    if sha256(normalized("private static boolean mappedLatin1(").encode("utf-8")).hexdigest() != (
            'b57a20a8f8cfcf46f1e05f36df23726bc1fedd6a0a1d140b5f98c181872f7581'):
        fail("M3 cold mapped coder fallback must preserve endian and exact Latin-1 eligibility")
    geometry = normalized("private static long scanMappedGeometry(")
    for fragment in [
        "intat=byteOffset+(index<<1);",
        "intfirst=mapped.get(at)&0xff;intsecond=mapped.get(at+1)&0xff;",
        "charunit=bigEndian?(char)((first<<8)|second):(char)(first|(second<<8));",
        "hash=31*hash+unit;latin1&=unit<=0xff;",
        "returnInteger.toUnsignedLong(hash)|(latin1?LATIN1_GEOMETRY:0L);",
    ]:
        if fragment not in geometry:
            fail("M3 mapped coder/hash validation changed: " + fragment)
    require("longgeometry=scanMappedGeometry(mapped,(int)payload+(offset<<1),length,false);",
            "M3LEX validated little-endian geometry")
    require("longgeometry=scanMappedGeometry(map,position+80,units,true);",
            "SYNARR validated big-endian geometry")
    require("javaHashes[row]=version>=2?mapped.getInt(entry+8):actualHash;if(javaHashes[row]!=actualHash){",
            "existing image Java hash authority")
    require("if(coders!=null)coders[row]=coderFromGeometry(geometry);", "validated coder publication")
    # A version-3 image may bring its index ready-made. It replaces the built index only when its digest is bound to
    # the authenticated payload, its slots hold every row exactly once and every row's own key selects that row.
    require("M3FrozenLexiconIndexprepared=mappedExactIndex(mapped,size,(int)textEnd,count,actual);if(prepared!=null){",
            "prepared index comes from the version-3 trailer of the same authenticated image")
    require("coders,generation64,false,prepared);if(result.exactIndexSelectsEveryRow())returnresult;}",
            "prepared index is published only after every row selects itself")
    if compact.count("mappedExactIndex(") != 2 or compact.count("exactIndexSelectsEveryRow()") != 2:
        fail("M3 prepared index gained a second admission path")
    trailer = normalized("private static M3FrozenLexiconIndex mappedExactIndex(")
    for fragment in [
        "||indexedRows!=count||flags!=0){returnnull;}",
        "if(indexStart+LEXICON_INDEX_HEADER+displacementBytes+rowBytes!=size){returnnull;}",
        "if(!MessageDigest.isEqual(bound,digestIndex(mapped,indexStart,payloadDigest))){returnnull;}",
        "if(encoded<0||encoded>count)returnnull;if(encoded!=0)occupied++;",
        "returnoccupied==count?prepared:null;",
    ]:
        if fragment not in trailer:
            fail("M3 prepared index admission lost a refusal: " + fragment)
    self_select = normalized("private boolean exactIndexSelectsEveryRow(")
    if "if(exactIndex.candidateExact(exactKeyForRow(row,seed))!=row+1){returnfalse;}" not in self_select:
        fail("M3 prepared index no longer proves that every row selects itself")
    require("records.add(newint[]{position+80,units,hash,packedRecord});",
            "shared sorted row coder travels with its record")
    require("intpackedRecord=position|((geometry&LATIN1_GEOMETRY)!=0L?Integer.MIN_VALUE:0);",
            "shared record offset packs only validated Latin-1 eligibility")
    require("ids[i]=r[3]&Integer.MAX_VALUE;", "shared published record identity excludes geometry bit")
    require("if(coders!=null)coders[i]=String.COMPACT_STRINGS&&r[3]<0?String.LATIN1:String.UTF16;",
            "shared sorted row coder publication")
    require("M3StringAtom[]atoms=newM3StringAtom[count];byte[]coders=allocateCoders(count);",
            "normal mandatory atom lane precedes optional coder allocation")
    require("M3StringAtom[]atoms=newM3StringAtom[n];byte[]coders=allocateCoders(n);",
            "shared mandatory atom lane precedes optional coder allocation")
    require("this.atoms=atoms;this.bigEndian=bigEndian;this.exactIndex=preparedIndex!=null?preparedIndex:M3FrozenLexiconIndex.buildExact(offsets.length,this::exactKeyForRow,this::sameExactRows);"
            "this.exactRows=exactIndex.rows();",
            "mandatory atom lane precedes optional slot allocation")
    atom_body = normalized("M3StringAtom atom(int row)")
    if ("coders!=null?coders[row]:String.COMPACT_STRINGS"
            "&&mappedLatin1(address,lengths[row],bigEndian)?String.LATIN1:String.UTF16") not in atom_body:
        fail("M3 reverse lookup must use prepared coder or exact CompactStrings-aware scan")

    # Complete scoped bodies below use reviewed normalized SHA-256 admission identities.
    # Owner/signature/source provenance is recorded in NORMALIZED_BODY_DIGESTS.json.
    # Bind every caller, key, ambiguous group fallback and exact payload comparison.
    # The old probe loop now lives in admission: runtime selects one candidate.
    def require_owned_atom(owner_source: str, signature: str, expected_sha256: str, label: str) -> None:
        from hashlib import sha256
        code = java_mask_non_code(owner_source)
        declaration = r"\s*".join(re.escape(token) for token in signature.split())
        matches = list(re.finditer(declaration, code))
        if len(matches) != 1:
            fail("M3 frozen index lost unique owner declaration: " + label)
        opening = code.find("{", matches[0].end())
        if opening < 0 or code[matches[0].end():opening].strip():
            fail("M3 frozen index declaration boundary changed: " + label)
        closing = java_block_end(code, opening)
        if closing < 0:
            fail("M3 frozen index lost complete owner body: " + label)
        normalized = re.sub(r"\s+", "", code[opening + 1:closing])
        if sha256(normalized.encode("utf-8")).hexdigest() != expected_sha256:
            fail("M3 frozen index control flow changed: " + label)

    # Review the complete immutable payload readers that prepare index keys and confirm duplicates.
    require_owned_atom(source, 'private long exactKeyForRow(int row, long seed)', '74c19940a423c94d06cb9efc30d1b2f14460d9e682e49149c708dbbf86d661de', 'same seeded complete spelling at freeze and lookup')
    require_owned_atom(source, 'private boolean sameExactRows(int leftRow, int rightRow)', 'ed2c3b92a85e02f026a19f0320a37c45e3f77612613f4ba92516fd1fe8f09566', 'full UTF-16 duplicate authority before row-marker grouping')

    require_owned_atom(source, 'int findUnit(char unit)', '31d22592ae00bccd4331b9fc7552d920af0488f34ad7fb60b2efdae4206b3d81', 'single unit exact candidate and ambiguous binary fallback')

    require_owned_atom(source, 'int findCodePoints(int[] value, int offset, int count, int utf16Length)', '892932c4ed11bc362be11eea82a0b6a0e6bb2fd0e31ff77aae924f33e05f5f5f', 'code point UTF-16 key and exact candidate authority')

    require_owned_atom(source, 'int findCompactBytes(byte[] value, int sourceOffset, int logicalLength, byte sourceCoder)', '58b25463681c08624794ab1d516826d4246ccbee4784dad993adaede87fe21f6', 'compact source hash, coder and exact candidate authority')

    require_owned_atom(source, 'int findLatin1Bytes(byte[] value, int offset, int logicalLength)', 'a8d50b6d06e3422020e134923170df05450cb6b0ed87638b6d471cac2291a97e', 'Latin-1 delegates the identical compact source range')

    require_owned_atom(source, 'int find(char[] value, int offset, int logicalLength)', '34e409e9e3deb49d8a9010d07767fdbb87166d3d48369be450ffca379a0c00ba', 'char source range, key, ambiguity and exact candidate authority')

    require_owned_atom(source, 'private static Lexicon openFixed(Path path, String fixed) throws IOException', '3e7ed2fdfe2a2d599cca0b24be74303b851c87ba3fbd5414fac7edfbc6adaf20', 'fixed-address SHA pin, direct index admission and unpublished cleanup')

    # This small immutable owner is an explicit admission/runtime contract. It binds
    # allocation and seed/displacement caps, complete-key grouping, ambiguity bits,
    # aliased-base rejection, one-candidate addressing and all helper arithmetic.
    # The constructor and field layout are included; detached good methods cannot qualify.
    require_owned_atom(frozen_index_source, 'final class M3FrozenLexiconIndex', '4cda1041fc189a0c5ca1e8a4be9ce9466f63a047af9a983ef9c5397d0f5ec66f', "complete frozen displacement index owner")

    if sha256(normalized("private boolean equalsChars(").encode("utf-8")).hexdigest() != (
            'f15fc968d1250b4e3d2d12b29f1a48283c7ceb67d78d93699fb264eb8e9afe61'):
        fail("M3 frozen char candidate must compare every exact UTF-16 unit")
    if sha256(normalized("private boolean equalsCompactBytes(").encode("utf-8")).hexdigest() != (
            '6b9402fbb3de800aab93f3f15ec5ab917942080178b04db31d8d0338dc4216e4'):
        fail("M3 frozen compact candidate must compare every exact UTF-16 unit")


check_pool_precompute(pool, frozen_index)


for required_mechanical_name_mapping in [
    '"source": "com.synexia.indexstring.precompute.MIndexRe2MechanicalFacts"',
    '"source": "com.synexia.indexstring.precompute.MIndexLucenePostingPlan"',
    '"source": "com.synexia.indexstring.precompute.MIndexTweetyGraphQueryIndex"',
    '"source_revision": "f07aa85ba83749bbb2b6fa4a7a169b38aaac8ba2"',
    '"status": "selective internal mapping; no RE2/J runtime dependency"',
    '"status": "do not port to java.lang.String"',
]:
    if required_mechanical_name_mapping not in mapping:
        fail(f"mechanical donor name mapping missing: {required_mechanical_name_mapping}")

# Frozen cursor/bridge refinements keep the original search and String contracts.
# Bind complete small control-flow atoms after masking non-code; a stale spelling, comment,
# detached method or fast-path name alone cannot satisfy the refined invariant.
def check_cursor_refinements(m3: str, search_precompute: str, string: str,
                             precompute_bridge: str) -> None:
    sources = {
        "m3": java_mask_non_code(m3, allow_non_code_unicode=True),
        "search_precompute": java_mask_non_code(search_precompute),
        "string": java_mask_non_code(string, allow_non_code_unicode=True),
        "precompute_bridge": java_mask_non_code(precompute_bridge),
    }
    compact = {name: re.sub(r"\s+", "", code) for name, code in sources.items()}

    def require_atom(owner: str, signature: str, expected_sha256: str, label: str) -> None:
        from hashlib import sha256
        code = compact[owner]
        declaration = re.sub(r"\s+", "", signature)
        if code.count(declaration) != 1:
            fail("M3 cursor refinement lost unique owner declaration: " + label)
        opening = code.find(declaration) + len(declaration)
        if opening >= len(code) or code[opening] != "{":
            fail("M3 cursor refinement changed declaration boundary: " + label)
        closing = java_block_end(code, opening)
        if (closing < 0 or sha256(code[opening + 1:closing].encode("utf-8")).hexdigest()
                != expected_sha256):
            fail("M3 cursor refinement control flow changed: " + label)

    # Mutable caller arrays are snapshotted once before coder/hash/native copy passes.
    require_atom('string', 'private static M3String maybeAdmitCodePoints(int[] value, int offset, int count)', 'f1fe3b916bd4a47a95008332bf3ecbbdad7262a3a0319f4023f6b80b9491ccb0', 'code-point snapshot, original gates and exact selected range')
    require_atom('string', 'private static M3String maybeAdmit(char[] value, int offset, int length)', '2e0019dc6beabde5648658ab99e0cca13e5fa75618f511e65eb598c7ab3ef847', 'UTF-16 snapshot, original gates and exact selected range')
    require_atom('m3', 'boolean contentEquals(String other)', '79e9040630a2b9cdc8babd1e77cfb1897011e8dfd395e9971abba5e994da84ce', 'hash rejection only, immediate owner and exact scalar-run/flat comparison')
    require_atom('m3', 'int comparePrefix(M3String other, int count)', '78fab78d7a8a9ae38a44235563b55c944dd44f628116699d3b106bccd7cd0427', 'canonical scalar runs, exact coordinates and nonzero difference')
    require_atom('m3', 'private static int compareScalarRange(M3StringOwner left, int leftStart, M3StringOwner right, int rightStart, int count)', '4bc27393d9edcc7483e62f64bcc805fe1290cb483f251eb2b81e23c1354ccb56', 'same-owner coordinate shortcut then exact atom or UTF-16 difference')
    require_atom('m3', 'int compareFlatPrefix(String other, int count)', 'ebdb761566cc10b31a20ca608b180ee4c01854957b067dc897bc5bb59363f786', 'bounded mixed prefix through actual owner units without admission')

    require_atom('m3', 'static final class CodeUnitCursor implements IntUnaryOperator', 'f9b878450275cbc65fd24faae3c5f1b4ee7350246fa32b6d856324a53f7f239a', 'logical cursor bounds and tuple coordinate descent')

    require_atom('search_precompute', 'static Plan prepare(M3String pattern)', '835ccc22c52012ec5434a5b3d203b31b0757b87921af22caf740bba0041f9a60', 'optional bounded pattern admission')

    require_atom('search_precompute', 'private static Plan prepareAllocated(M3String pattern, int length)', '0b17764e3a1e06448ce5b3cf0ea4c113d9143c5dab93ea12e8bb6a6d7271a910', 'pattern cursor, exact prefix metadata and conservative BMH table')

    require_atom('search_precompute', 'static boolean mayContain(M3String source, Plan plan)', 'c984cf040df4fe87577ccf9a19659dba8c4dd995d1388df777354fad0ab94548', 'optional bounded source trigram filter')

    require_atom('search_precompute', 'private static M3TQ.Facts sourceFacts(M3String source)', '56b9339953f5c255702a478e68bfe9cfc06de59470d95db8d5ea5cd8bcd2b877', 'capped source dispatch and weak coordinate cache')

    require_atom('search_precompute', 'private static M3TQ.Facts precomputeTrigrams(M3String value, int maxUtf16Units)', '8f06da439cfb6cbc45f3064e93525422c8ea1963090572cc152f898790ddf34b', 'trigram cursor view and unchanged caller cap')

    require_atom('search_precompute', 'private static final class CursorCharSequence implements CharSequence', 'ffee73093eff63322b1d83feb95a3149cb8940f5557a619574a7218d28433123', 'temporary cursor view with exact nested offset bounds')

    require_atom('string', 'public int compareTo(String anotherString)', 'fc9fa307680059debb7e613a4febc269049b804652a79b386b9d89f458d6aff4', 'String receiver binding and original flat fallback')

    require_atom('precompute_bridge', 'static int compareTo( String left, String right, M3String leftStorage, M3String rightStorage)', 'c9b94087e764a0916ea04f57574fb77fae6df3c2c3f49441817b9cef325d71a8', 'coordinate shortcut followed by exact UTF-16 comparison and length fallback')

    require_atom('m3', 'private static final class CodePointsSpliterator implements Spliterator.OfInt', 'ed6d48af66dfddcaf739d9bc332ab0edc9a97692f49f593dfa5115e0e09f8e4a', 'both surrogate split guards, midpoint repair and exact traversal')


    if "privatestaticfinalintFLAT_NEEDLE_GATE_UNITS=2048;" not in compact["search_precompute"]:
        fail("M3 repeated-source flat-needle admission threshold changed")

    require_atom('search_precompute', 'static boolean mayContain(M3String source, String needle)', '046e23cfce239501042ff426e18694e9e26d919183fc3e08489516f453b29cf9', 'flat needle rejection-only trigram gate, bounded source and OOME fallback')

    require_atom('search_precompute', 'private static long trigramKey(String needle, int at)', '4c69bf98ae7389f99d440438b50f599de19ce03709463c348b526baee68f6636', 'exact ordered UTF-16 trigram packing')

    require_atom('search_precompute', 'private static M3TQ.Facts repeatSourceFacts(M3String source)', '939f953f1031b3f29c84fd396822c106d10d524ee1a2088e7b46b5619ab0eafc', 'weak exact-owner coordinate registration then facts construction')



check_cursor_refinements(m3, search_precompute, string, precompute_bridge)


# The remaining critical surfaces dispatch through the same existing internal bridge.
# Keep both complete caller and callee contracts; an unrelated route mention cannot qualify.
def check_critical_surface_refinements(m3: str, string: str, precompute_bridge: str) -> None:
    sources = {"m3": m3, "string": string, "precompute_bridge": precompute_bridge}
    masked = {name: java_mask_non_code(source, allow_non_code_unicode=(name in ("string", "m3")))
              for name, source in sources.items()}

    def require_atom(owner: str, signature: str, expected_sha256: str, empty_returns: int, label: str) -> None:
        from hashlib import sha256
        code = masked[owner]
        declaration = r"\s*".join(re.escape(token) for token in signature.split())
        matches = list(re.finditer(declaration, code))
        if len(matches) != 1:
            fail("M3 critical surface lost unique owner declaration: " + label)
        opening = code.find("{", matches[0].end())
        if opening < 0 or code[matches[0].end():opening].strip():
            fail("M3 critical surface changed declaration boundary: " + label)
        closing = java_block_end(code, opening)
        if closing < 0:
            fail("M3 critical surface lost complete owner body: " + label)
        body = code[opening + 1:closing]
        normalized = re.sub(r"\s+", "", body)
        if sha256(normalized.encode("utf-8")).hexdigest() != expected_sha256:
            fail("M3 critical surface control flow changed: " + label)
        # Masked literals alone cannot distinguish an empty result from another String.
        # Bind every sole-literal return slot to its raw empty literal in this same body.
        returns = list(re.finditer(r"\breturn(?P<literal>\s+);", body))
        if len(returns) != empty_returns:
            fail("M3 critical surface empty-result return slots changed: " + label)
        raw_body = sources[owner][opening + 1:closing]
        for result in returns:
            literal = raw_body[result.start("literal"):result.end("literal")]
            if not re.fullmatch(r'\s*""\s*', literal):
                fail("M3 critical surface changed the exact empty String result: " + label)

    require_atom('string', 'static void checkBoundsBeginEnd(int begin, int end, int length)', '649fe826a28888c7bd00b7e59cf33504b021739ef94094b2536396de16d72de5', 0, 'String bounds exception authority')

    require_atom('m3', 'M3String slice(int beginIndex, int endIndex)', 'aa7814035d0aebb50f0d35c681b0007280dc868ddd1dbf1da5c68c11b65169bd', 0, 'logical slice bounds and checked owner-relative origin')

    require_atom('string', 'public int indexOf(String str, int beginIndex, int endIndex)', 'b51f427234ddf52a48dda7ca0490dc792f13a9ea3449d24ffad8d5ed9d3fc77d', 0, 'bounded forward search caller and original flat fallback')

    require_atom('precompute_bridge', 'static int indexOf(M3String source, String target, int fromIndex, int endIndex)', '821943fcae9efd03e6295e5c1e993944762719f38bc33ce81e06227460922ca7', 0, 'bounded forward search exact canonical and mixed routes')

    require_atom('string', 'public int lastIndexOf(String str, int fromIndex)', '6bf0c69153d198435412bb320ad0310e9594e585aead27a8f0efcd8d2aa6dc58', 0, 'reverse search null contract and receiver binding')

    require_atom('precompute_bridge', 'static int lastIndexOf(M3String source, String target, int fromIndex)', '3bc28305117b304972d8b78465bad84de0a62721b4a758395788cfeebf652f53', 0, 'reverse bounds, empty target, exact candidate and canonical reuse')

    require_atom('string', 'public String substring(int beginIndex, int endIndex)', 'c07fc5d6cc36fd2de8ca6d1926613dde91e81d49170e164b954ea2a24f37c59a', 1, 'substring bounds, whole identity, empty result and flat fallback')

    require_atom('precompute_bridge', 'static String substring(M3String source, int beginIndex, int endIndex)', 'e0a434193a2b02623ce041a759ae949e0ae4e8daf850d6272638eac77f5e10c8', 0, 'substring unchanged canonical slice projection')

    require_atom('string', 'public String trim()', 'bd8b5202c4e9f8df9565c95dd8831ec028955fd45b1e413e994f01392572225a', 0, 'trim receiver binding and original flat fallback')

    require_atom('precompute_bridge', 'static String trim(String original, M3String source)', 'b569e3ca77dca7842d4bc2d9e48c6cd68f4de1700968a2268df36fe361929276', 1, 'trim geometry, unchanged identity and empty result')

    require_atom('string', 'public String strip()', '58d83bfa4922c0d4416d81faad686ee6c7661605313401cb77989a82138df52a', 0, 'strip receiver binding and original flat fallback')

    require_atom('precompute_bridge', 'static String strip(String original, M3String source)', 'd502ba811e71e834ec384b8bc15f7dfa4b6f33b0e807c06ee7734bc154161fde', 1, 'Unicode whitespace geometry, unchanged identity and empty result')


check_critical_surface_refinements(m3, string, precompute_bridge)


# Mapping authority must preserve donor->target lineage and shadow names.
required_mapping_fragments = [
    '"source": "com.synexia.indexstring.MIndexString"',
    '"target": "java.lang.M3String"',
    '"target": "java.lang.M3StringOwner / java.lang.M3StringAtom / java.lang.M3StringTuple"',
    '"target": "java.lang.M3StringFacts plus owner-internal bounded range facts"',
    '"shadow only; never canonical M3String payload"',
]
for fragment in required_mapping_fragments:
    if fragment not in mapping:
        fail(f"name mapping missing: {fragment}")

for fragment in [
    '"recipe_id": "synexia.m3jdk.string.canonical-dag.20261006"',
    '"source_repo": "hsoliwal/com.synexia"',
    '"source_path": "synexia-indexstring/recipes/m3jdk-string-canonical-dag-20261006"',
    '"target_packet_role": "generated executable/hash-pinned application copy"',
    '"portable_semantics_owner": "Synexia"',
    '"executable_verifier_recipe": "com.synexia.rewrite.M3StringCanonicalDagInvariant"',
    '"executable_verifier_path": "synexia-openrewrite-recipes/src/main/java/com/synexia/rewrite/M3StringCanonicalDagInvariantRecipe.java"',
    '"source_lock_commit": "5fb52a051fa0e2722c2f69f2e22ac7f330c91ce2"',
    '"source_lock_blob": "0230b1a0864266d9243c161f7541c01492c9626e"',
    '"executable_verifier_implementation_blob": "5129fe4f7367486496f028a4d0339b84998cf7a0"',
    '"executable_verifier_declarative_blob": "a4e7a9f358f19be12109a39281882cb0b937db94"',
]:
    if fragment not in mapping:
        fail(f"Synexia String recipe authority binding missing from name map: {fragment}")

for fragment in [
    "recipe_id\tsynexia.m3jdk.string.canonical-dag.20261006",
    "authority_repo\thsoliwal/com.synexia",
    "authority_path\tsynexia-indexstring/recipes/m3jdk-string-canonical-dag-20261006",
    "target_packet_role\tgenerated executable/hash-pinned application copy",
    "target_runtime_owner\tM3JDK",
    "precompute_rule\timplementation-internal in both worlds; never canonical spelling",
    "authority_origin_commit\t1b954f886f0a40684c84bac443851d9fe4af1764",
    "authority_source_lock_path\tsynexia-indexstring/recipes/m3jdk-string-canonical-dag-20261006/source-lock.json",
    "authority_source_lock_commit\t5fb52a051fa0e2722c2f69f2e22ac7f330c91ce2",
    "authority_source_lock_blob\t0230b1a0864266d9243c161f7541c01492c9626e",
    "executable_verifier_recipe\tcom.synexia.rewrite.M3StringCanonicalDagInvariant",
    "executable_verifier_path\tsynexia-openrewrite-recipes/src/main/java/com/synexia/rewrite/M3StringCanonicalDagInvariantRecipe.java",
    "executable_verifier_pr\thsoliwal/com.synexia#9524",
]:
    if fragment not in recipe_authority:
        fail(f"Synexia String recipe authority receipt missing: {fragment}")

# Reusable M3 String history-convergence recipe custody is Synexia-only. M3JDK 21 is a
# thin receiver/runtime owner and must not recreate a second local recipe descriptor, crate or test.
for forbidden_recipe_path in [
    "m3/tooling/migration-recipes/src/main/resources/META-INF/rewrite/m3-string-history-convergence.yml",
    "m3/tooling/migration-recipes/src/test/java/jdk/m3/rewrite/backport/M3StringHistoryConvergenceRecipeTest.java",
    "m3/tooling/migration-recipes/src/main/resources/jdk/m3/rewrite/backport/jdk21-hash-pinned/jdk22-m3-string-history-convergence",
    "m3/tooling/migration-recipes/src/main/resources/jdk/m3/rewrite/backport/jdk21-hash-pinned-text/m3-string-history-convergence",
]:
    if (ROOT / forbidden_recipe_path).exists():
        fail(f"duplicate Synexia-owned M3 String history recipe reappeared: {forbidden_recipe_path}")

# Synexia is the full qualified donor/convergence workspace. Recipes/postimages/tests are
# first-class donor candidates, but licensing/provenance follows every copied artifact and
# M3JDK 21 retains target/runtime ownership.
for fragment in [
    '"id": "M3-JDK-DONOR-ARTIFACTS-1"',
    '"candidate_source": "whole qualified hsoliwal/com.synexia workspace"',
    '"recipe"',
    '"generated-postimage"',
    '"third_party_rule"',
    '"target_license_rule"',
    '"runtime_dependency_rule"',
]:
    if fragment not in mapping:
        fail(f"Synexia donor artifact policy missing: {fragment}")

for required_mechanical_family in [
    "RE2/J mechanical program facts",
    "Lucene cost-led posting schedules",
    "Tweety query/reasoning precompute",
]:
    if required_mechanical_family not in precompute_inventory:
        fail(f"mechanical donor inventory missing: {required_mechanical_family}")

for required_family in [
    "Generic precompute engine",
    "Universal precompute API",
    "AST precompute",
    "File/source facts",
    "DAG precompute",
    "Regex precompute",
    "Hardware precompute",
    "Distributed/Jini precompute",
    "String relation/unary projection",
    "Bigram/relation precompute",
]:
    if required_family not in precompute_inventory:
        fail(f"broader MIndex precompute inventory missing: {required_family}")

for fragment in [
    "MIndexWhitespaceBoundaries\tjava.lang.M3StringFacts\tIMPLEMENTED",
    "MIndexUtf16RangeFacts\tM3StringOwner.rangeFacts\tIMPLEMENTED",
    "MIndexRegexTrigramQuery\tjdk.internal.mindex.M3TQ + java.util.regex.Pattern/Matcher\tIMPLEMENTED",
    "MIndexStringSearchPlan\tjava.lang.M3StringSearchPrecompute\tIMPLEMENTED",
    "DO_NOT_PORT_TO_JAVA_LANG_STRING",
]:
    if fragment not in port_map:
        fail(f"precompute port map missing: {fragment}")



if "M3StringHistoryConvergenceRecipeTest" in workflow:
    fail("M3 String workflow must not restore Synexia-owned history recipe proof locally")

# Copyright 2026 Hitesh Soliwal and contributors: workflow coverage additions.
def check_string_jtreg_schedule(workflow: str, triggers: list) -> None:
    """Require actual make-test selectors, not merely mentions in path filters."""
    import shlex

    commands = re.findall(r'^\s+run: (make test TEST=.*)$', workflow, flags=re.MULTILINE)
    if len(commands) != 1:
        fail("M3 String workflow must have one explicit matched-image jtreg command")
    try:
        tokens = shlex.split(commands[0])
    except ValueError as error:
        fail(f"M3 String jtreg command has invalid quoting: {error}")
    if len(tokens) != 3 or tokens[:2] != ["make", "test"] or not tokens[2].startswith("TEST="):
        fail("M3 String jtreg command changed its explicit make-test contract")
    selected = tokens[2][len("TEST="):].split()
    if len(selected) != len(set(selected)):
        fail("M3 String jtreg command contains duplicate tests")
    required = {
        'test/jdk/java/lang/String/M3MappedStringBackingTest.java',
        'test/jdk/java/lang/String/MapGuardTest.java',
        'test/jdk/java/lang/String/MapFactsTest.java',
        'test/jdk/java/lang/String/MapUtfTest.java',
        'test/jdk/java/lang/String/M3StringFactsCompositionTest.java',
        'test/jdk/java/lang/String/M3StringCanonicalDagTest.java',
        'test/jdk/java/lang/String/M3StringStreamsTest.java',
        'test/jdk/java/lang/String/M3StringPrecomputeSearchTest.java',
        'test/jdk/java/lang/String/M3StringRegexReplacementTest.java',
        'test/jdk/java/lang/String/M3StringInternTest.java',
        'test/jdk/java/lang/String/M3StringCharArrayHistoryTest.java',
        'test/jdk/java/lang/String/M3StringConcatReferenceDagTest.java',
        'test/jdk/java/lang/String/M3StringConcatLengthOverflowTest.java',
        'test/jdk/java/lang/String/M3StringJoinCarryTest.java',
        'test/jdk/java/lang/String/M3StringBinaryConcatTest.java',
        'test/jdk/java/lang/String/M3StringCodePointGeometryTest.java',
        'test/jdk/java/lang/String/M3StringLiteralMatchesTest.java',
        'test/jdk/java/lang/String/M3StringBuilderRangeBulkTest.java',
        'test/jdk/java/lang/String/M3StringByteSourceNeedleTest.java',
        'test/jdk/java/lang/String/M3StringMixedLiteralReplaceTest.java',
        'test/jdk/java/lang/String/M3StringRegexSplitHistoryTest.java',
        'test/jdk/jdk/internal/mindex/M3TQFactsTest.java',
        'test/jdk/java/util/regex/M3RegexLiteralTQTest.java',
        'test/jdk/java/util/regex/M3RegexReuseTest.java',
        'test/jdk/java/lang/String/M3StringConcatTupleTest.java',
        'test/jdk/java/lang/String/M3StringFactsMixedConsumersTest.java',
        'test/jdk/java/lang/String/M3StringFactsScanWindowTest.java',
        'test/jdk/java/lang/String/M3StringJniShadowLifetimeTest.java',
        'test/jdk/java/lang/String/M3StringLiteralSplitTest.java',
        'test/jdk/java/lang/String/M3StringMixedEqualityGatesTest.java',
        'test/jdk/java/lang/String/M3StringOwnerRangeLifetimeTest.java',
        'test/jdk/java/lang/String/M3StringPoolBoundsTest.java',
        'test/jdk/java/lang/String/M3StringPositionInvariant6Test.java',
        'test/jdk/java/lang/String/M3StringRegexSplitCurrentTest.java',
        'test/jdk/java/lang/String/M3StringUtf16DifferentialTest.java',
        'test/jdk/java/lang/String/M3TQSparseContainmentTest.java',
        'test/jdk/java/lang/String/M3TQTest.java',
    }
    missing = required - set(selected)
    if missing:
        fail("M3 String jtreg coverage lost: " + ", ".join(sorted(missing)))
    for trigger in ["test/jdk/java/lang/String/M3*.java", "test/jdk/java/lang/String/libM3TQTest.cpp"]:
        if trigger not in triggers:
            fail(f"M3 String workflow lost source/support trigger: {trigger}")
    if not re.search(r'^\s+run: python3 m3/runtime-integration/check-m3string-regex-split-current\.py\s*$',
                     workflow, re.MULTILINE):
        fail("M3 String workflow lost current regex-split source check")


def check_string_workflow_contract(workflow: str, triggers: list) -> None:
    if any(re.match(r"^\s*-\s*['\"]test/jdk/", line)
           and "M3StringPrecomputeSearchTest.java test/jdk/" in line
           for line in workflow.splitlines()):
        fail("M3 String workflow contains concatenated path entries")
    check_string_jtreg_schedule(workflow, triggers)
    for required_gate in [
        "M3StringFactsCompositionTest.java",
        "M3StringPrecomputeSearchTest.java",
        "M3StringInternTest.java",
        "M3StringCanonicalDagTest.java",
        "M3StringStreamsTest.java",
        "M3TQFactsTest.java",
        "M3RegexLiteralTQTest.java",
    ]:
        if required_gate not in workflow:
            fail(f"M3 String workflow lost verification gate: {required_gate}")
    # Canonical recipe tests execute privately in Synexia. Historical target
    # residue is not an authorized product-CI entry point. Preserve every actual
    # jtreg schedule assertion above while rejecting recipe execution downstream.
    for forbidden_recipe in [
        "M3StringCanonicalDagMasterRepairRecipeTest",
        "M3StringDirectStreamTraversalRecipeTest",
        "M3StringHistoryConvergenceRecipeTest",
    ]:
        if forbidden_recipe in workflow:
            fail(f"M3 String workflow reintroduced private recipe execution: {forbidden_recipe}")


# The source workflow is dispatch-only; the checks-superset registry owns the paths that start its jobs.
string_member = json.loads(read(".github/checks-superset/filters.json"))["members"]["mindex-string-backing"]
if string_member["file"] != "mindex-string-backing.yml":
    fail("checks-superset registry lost the M3 String runtime workflow")
string_triggers = string_member["pull_request"]["paths"]
check_string_workflow_contract(workflow, string_triggers)

if "STRING_RECIPE_EXECUTABLE_VERIFIER_IS_SYNEXIA_OPENREWRITE" not in read("m3/docs/m3-runtime-invariants.tsv"):
    fail("M3 String runtime invariant lost Synexia executable verifier binding")

if "SYNEXIA_PORTABLE_HISTORY_CONVERGENCE_RECIPE_AUTHORITY" not in read("m3/docs/m3-runtime-invariants.tsv"):
    fail("M3 String runtime invariant lost Synexia history-convergence authority binding")

print("M3_STRING_SOURCE_INVARIANTS_PASS")
