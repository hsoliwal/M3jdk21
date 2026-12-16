# SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
# SPDX-License-Identifier: Apache-2.0
import hashlib
import sys
import unittest
from pathlib import Path

SCRIPT = Path(__file__).absolute()
for p in (SCRIPT, *SCRIPT.parents):
    if p.is_symlink() or getattr(p, 'is_junction', lambda: False)():
        raise RuntimeError('aliased qualification path')
ROOT = SCRIPT.parents[4]
OWNER = ROOT / 'm3/collections/recipe/owned-spring-multivalue-map-20261017/src/main/resources/jdk/internal/m3/rewrite/hash-pinned-java/owned-spring-multivalue-map'
EXPECTED={'m3/collections/implementations/spring/src/main/java/jdk/m3/collections/spring/M3MultiValueMap.java': '9417df7099193eaf38723ad21ce83afa35c525de76772ee25f2df41ef4204623', 'm3/collections/implementations/spring/src/main/java/jdk/m3/collections/spring/M3SingleValueMapView.java': '9b5fca3e124034c6e1994cc3f97339e0c98159a77db2706298024b526e434211', 'm3/collections/implementations/spring/src/test/java/jdk/m3/collections/spring/M3MultiValueMapSelfTest.java': 'b59774e0e139a3153f0473b28b7d0236f710aaf81ecdd3f3880cb83577711095'}
SCALAR_VIEW = 'm3/collections/implementations/spring/src/main/java/jdk/m3/collections/spring/M3SingleValueMapView.java'
# This is a new receiver of the immutable original recipe output, not a rewrite
# of the historical template or original three-row manifest.
WIDENED_SHA256 = '81b405b382a65ab16edeca1742463f8a74b2d96dbd0c6320da802f02af0b2a71'
RESTORED_SHA256 = '18a3033d9ca1b89a279349837e83ec64a2bf16c8ba3e0d922f27c444312306e5'
# Widening 55da0724705766ba41304a1b11d38ea7a43c16a0, as named at fe35ea988411.
WIDEN_TARGET = (
    (b"// Modified 2026 by Hitesh Soliwal and contributors: owned scalar-view body and\n// a private serializable one-element Object[] list delta.",
     b"// Modified 2026 by Hitesh Soliwal and contributors: owned scalar-view body,\n// a private serializable one-element Object[] list delta, and a target widened to any list-valued map."),
    (b" * Live first-value Map protocol over an owned M3MultiValueMap.",
     b" * Live first-value Map protocol over a list-valued map: an owned M3MultiValueMap, any Spring\n * MultiValueMap (including an M3MultiValueMapAdapter) or a plain {@code Map<K, List<V>>}."),
    (b"    private final M3MultiValueMap<K, V> targetMap;",
     b"    // Object streams validate the supplied target graph at serialization time, as before the widening.\n    @SuppressWarnings(\"serial\")\n    private final Map<K, List<V>> targetMap;"),
    (b"    public M3SingleValueMapView(final M3MultiValueMap<K, V> targetMap) {",
     b"    /**\n     * Views {@code targetMap}; the view reads only the {@code Map<K, List<V>>} protocol, so the target\n     * needs no particular class. Existing callers passing an M3MultiValueMap compile unchanged.\n     */\n    public M3SingleValueMapView(final Map<K, List<V>> targetMap) {"),
)
# Merge-loss leaf 59, restored at ed13ccd2c4d14341b7e4f72f01efc69a3fd43140.
RESTORE_ABI = (
    (b"        this.targetMap = targetMap;\n    }\n\n    @Override\n    public int size() {",
     b"        this.targetMap = targetMap;\n    }\n\n    //FLLDCIM: MRL - merge-loss leaf 59 (origin 554b4d715e0b, dropped by fold merge fc917d80ea3c): published constructor descriptor\n    /**\n     * Retains the original M3MultiValueMap constructor descriptor for precompiled clients.\n     * The generalized Map constructor remains the single validation/ownership path.\n     */\n    public M3SingleValueMapView(final M3MultiValueMap<K, V> targetMap) {\n        this((Map<K, List<V>>) targetMap);\n    }\n\n    @Override\n    public int size() {"),
)


def read(p):
    relative = p.relative_to(ROOT)
    q = ROOT
    for part in relative.parts:
        q = q / part
        if q.is_symlink() or getattr(q, 'is_junction', lambda: False)():
            raise RuntimeError('aliased input')
    return p.read_bytes()


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def replay(data, edits):
    for before, after in edits:
        if data.count(before) != 1:
            raise RuntimeError('scalar successor anchor drift')
        data = data.replace(before, after, 1)
    return data


def scalar_successor(template):
    if sha256(template) != EXPECTED[SCALAR_VIEW]:
        raise RuntimeError('scalar historical template drift')
    widened = replay(template, WIDEN_TARGET)
    if sha256(widened) != WIDENED_SHA256:
        raise RuntimeError('scalar widened postimage drift')
    restored = replay(widened, RESTORE_ABI)
    if sha256(restored) != RESTORED_SHA256:
        raise RuntimeError('scalar ABI-restored postimage drift')
    return restored


def verify_live(path, template, live):
    if sha256(template) != EXPECTED[path]:
        raise RuntimeError('qualified source/template drift: ' + path)
    expected = scalar_successor(template) if path == SCALAR_VIEW else template
    if live != expected:
        raise RuntimeError('qualified source/template drift: ' + path)


def main():
    rows = [line.split('\t') for line in read(OWNER / 'manifest.tsv').decode().splitlines()
            if line and not line.startswith('#')]
    if len(rows) != 3 or [row[0] for row in rows] != sorted(EXPECTED):
        raise RuntimeError('manifest ownership drift')
    for path, before, after, template in rows:
        if before != 'ABSENT' or after != EXPECTED[path] or template != Path(path).name + '.txt':
            raise RuntimeError('manifest lineage drift')
        verify_live(path, read(OWNER / template), read(ROOT / path))
    print('PASS OWNED_SPRING_RECEIVER: original template/oracle seals and exact scalar ABI successor')


# Keep receiver regression checks in this existing build entry point.
class ScalarSuccessorTest(unittest.TestCase):
    def setUp(self):
        self.template = read(OWNER / 'M3SingleValueMapView.java.txt')
        self.live = read(ROOT / SCALAR_VIEW)

    def test_exact_two_stage_replay_matches_live_owner(self):
        widened = replay(self.template, WIDEN_TARGET)
        self.assertEqual(WIDENED_SHA256, sha256(widened))
        self.assertEqual(self.live, scalar_successor(self.template))
        self.assertEqual(RESTORED_SHA256, sha256(self.live))
        verify_live(SCALAR_VIEW, self.template, self.live)

    def test_historical_and_widened_only_states_are_not_current(self):
        widened = replay(self.template, WIDEN_TARGET)
        for candidate in (self.template, widened, self.live + b'\n'):
            with self.subTest(candidate_sha=sha256(candidate)):
                with self.assertRaisesRegex(RuntimeError, 'qualified source/template drift'):
                    verify_live(SCALAR_VIEW, self.template, candidate)

    def test_tampered_original_refuses(self):
        with self.assertRaisesRegex(RuntimeError, 'historical template drift'):
            scalar_successor(self.template + b'\n')

    def test_anchor_absence_or_duplicate_refuses(self):
        anchor, _ = WIDEN_TARGET[0]
        for source in (b'', anchor + anchor):
            with self.assertRaisesRegex(RuntimeError, 'anchor drift'):
                replay(source, WIDEN_TARGET)

    def test_other_original_owners_still_require_exact_templates(self):
        for path in EXPECTED:
            if path == SCALAR_VIEW:
                continue
            template = read(OWNER / (Path(path).name + '.txt'))
            verify_live(path, template, read(ROOT / path))
            with self.assertRaisesRegex(RuntimeError, 'qualified source/template drift'):
                verify_live(path, template, template + b'\n')


if __name__ == '__main__':
    if sys.argv[1:] == ['--self-test']:
        unittest.main(argv=[sys.argv[0]])
    else:
        main()
