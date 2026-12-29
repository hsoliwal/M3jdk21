#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Contributors to the M3JDK21 qualification project
# SPDX-License-Identifier: Apache-2.0
"""Read-only, exact-artifact verification of real source-built M3JDK21 range jtreg.

This is a historical evidence verifier for GitHub run 46268823763, not a
source generator or a claim that newer JDK builds passed. Usage:
  python3 m3/collections/qualification/range-preflight-20261116/native-jtr-20261129/verify_dual_native_jtreg.py artifact.zip --self-test
"""
from __future__ import annotations
import argparse
import hashlib
import io
import json
import re
from pathlib import Path
import warnings
from zipfile import ZIP_DEFLATED, ZipFile

RUN_ID = 46268823763
ARTIFACT_SHA256 = 'd0adb2ed5238c976c26b591d2b2899ee612b7f039a93e09b1e58f5c71be2bf8d'
PRODUCT_BLOB = 'f51f4e8f1f020b37fc75533eca4be1788f43111e'
BASE_TEST_BLOB = '91ec27cbbdd8386f53f7c4596c3771cf45be710b'
RANDOM_TEST_BLOB = '901783a2e532e7454548a34ec4b233af50918c56'
MODES = ('normal', 'interpreter')
JTR_TAIL = 'test result: Passed. Execution successful'
SUITES = (
    ('CollectionViewsRangeCompatibilityTest', 46,
     'M3_STATIC_RANGE_COMPAT_PASS checks=46',
     'M3_RANGE_INSTALLED_JTREG_PROOF.json',
     'PASS_ACTUAL_INSTALLED_JDK_JTREG', BASE_TEST_BLOB),
    ('CollectionViewsRangeRandomizedTest', 129024,
     'M3_RANGE_RANDOMIZED_PASS seed=5562880405172340018 assertions=129024',
     'M3_RANGE_RANDOMIZED_INSTALLED_JTREG_PROOF.json',
     'PASS_ACTUAL_INSTALLED_M3JDK_RANGE_RANDOMIZED_JTREG', RANDOM_TEST_BLOB),
)
EXPECTED_FILES = {x[3] for x in SUITES}
for m in MODES:
    for cls, _, _, _, _, _ in SUITES:
        EXPECTED_FILES.add(f'{m}-{cls}.jtr')
        EXPECTED_FILES.add(f'{m}-build.log' if cls == SUITES[0][0] else f'{m}-randomized-build.log')


def sha(raw: bytes) -> str:
    return hashlib.sha256(raw).hexdigest()


def no_duplicate_json(raw: bytes) -> dict:
    def pairs(items):
        result = {}
        for key, value in items:
            if key in result:
                raise ValueError(f'duplicate JSON key: {key}')
            result[key] = value
        return result
    return json.loads(raw.decode('utf-8'), object_pairs_hook=pairs)


def audit(archive: bytes, check_outer_hash: bool = True) -> dict:
    if check_outer_hash and sha(archive) != ARTIFACT_SHA256:
        raise ValueError('unrecognized GitHub artifact SHA-256')
    with ZipFile(io.BytesIO(archive)) as z:
        names = z.namelist()
        if len(names) != len(set(names)) or set(names) != EXPECTED_FILES:
            raise ValueError('missing, unexpected or duplicated archive members')
        if any(not name.isascii() or '/' in name or '\\' in name or '..' in name
               for name in names):
            raise ValueError('untrusted archive member path')
        summary = {}
        for cls, count, marker, proof_file, proof_status, test_blob in SUITES:
            proof = no_duplicate_json(z.read(proof_file))
            expected_head = {
                'status': proof_status,
                'product_git_blob': PRODUCT_BLOB,
                'generalReleaseQualification': 'NOT_PROVEN',
            }
            for key, expected in expected_head.items():
                if proof.get(key) != expected:
                    raise ValueError(f'{cls} proof identity/status drift: {key}')
            if cls == SUITES[0][0]:
                if proof.get('test_git_blob') != test_blob or proof.get('assertions') != 92:
                    raise ValueError('original range proof test/count mismatch')
            elif (proof.get('source_git_blob') != test_blob
                  or proof.get('totalAssertions') != 258048):
                raise ValueError('randomized source/total assertion mismatch')
            if set(proof.get('results', {})) != set(MODES):
                raise ValueError(f'{cls} missing individual JVM mode records')
            per_mode = {}
            for mode in MODES:
                name = f'{mode}-{cls}.jtr'
                jtr = z.read(name)
                text = jtr.decode('utf-8', errors='strict')
                claimed = proof['results'][mode]
                if (claimed.get('status') != 'PASSED'
                    or claimed.get('assertions') != count
                    or claimed.get('jtr_sha256') != sha(jtr)):
                    raise ValueError(f'{name}: JTR digest, status or count is false')
                if text.count(marker) != 1 or not text.rstrip().endswith(JTR_TAIL):
                    raise ValueError(f'{name}: stdout or jtreg PASS is invalid')
                if ('#Test Results (version 2)' not in text
                    or 'execStatus=Passed. Execution successful' not in text
                    or f'run=USER_SPECIFIED main/othervm {cls}' not in text
                    or 'modules=jdk.m3.collections' not in text
                    or 'testJDK=' not in text
                    or '/bundles/jdk/' not in text
                    or 'fastdebug build 21.0.14-internal' not in text):
                    raise ValueError(f'{name}: genuine source-built JDK/jtreg binding absent')
                # Parse ONLY the main action's recorded Java rerun command.
                # A standalone -Xint in a compile/configuration section does
                # not attest that the tested JVM actually ran interpreted.
                if text.count('#section:main') != 1:
                    raise ValueError(f'{name}: missing or duplicated jtreg main section')
                main_section = text.split('#section:main', 1)[1]
                if main_section.count('----------rerun:') != 1:
                    raise ValueError(f'{name}: missing or duplicated main rerun command')
                rerun = main_section.split('----------rerun:', 1)[1]
                command = rerun.split('\nresult:', 1)[0]
                # Ignore pre-command environment setup and compiler reruns:
                # only JVM arguments after the executable and before the
                # MainWrapper entrypoint attest the executed VM mode.
                java_lines = re.findall(
                    r'(?m)^[ \t]*/[^\s]+/bin/java[ \t]+\\+[ \t]*$', command)
                if len(java_lines) != 1:
                    raise ValueError(f'{name}: unique executable Java command missing')
                java_tail = command.split(java_lines[0], 1)[1]
                wrapper = 'com.sun.javatest.regtest.agent.MainWrapper'
                if java_tail.count(wrapper) != 1:
                    raise ValueError(f'{name}: unique MainWrapper entrypoint missing')
                java_options = java_tail.split(wrapper, 1)[0]
                actual_xint = re.findall(
                    r'(?m)^[ \t]*-Xint[ \t]+\\+[ \t]*$', java_options)
                if len(actual_xint) != (1 if mode == 'interpreter' else 0):
                    raise ValueError(f'{name}: executed JVM argument differs from mode')
                logname = (f'{mode}-build.log' if cls == SUITES[0][0]
                           else f'{mode}-randomized-build.log')
                logfile = z.read(logname).decode('utf-8', errors='strict')
                if ('TEST SUCCESS' not in logfile or f'{cls}.java' not in logfile
                    or ' 1     1     0     0' not in logfile):
                    raise ValueError(f'{logname}: actual test-prebuilt receipt incomplete')
                per_mode[mode] = {'jtr_sha256': sha(jtr), 'assertions': count,
                                  'jtreg': 'PASSED', 'buildLog': 'TEST SUCCESS'}
            summary[cls] = {'assertions': count * len(MODES), 'modes': per_mode,
                            'test_git_blob': test_blob}
    return {
        'status': 'INDEPENDENT_EXACT_NATIVE_JTREG_ARTIFACT_VERIFIED',
        'run_id': RUN_ID, 'archive_sha256': sha(archive),
        'product_git_blob': PRODUCT_BLOB,
        'source_built_image': 'linux-x64-fastdebug-21.0.14-internal',
        'totalAssertions': sum(x['assertions'] for x in summary.values()),
        'suites': summary, 'sdkOpenRewrite': 'NOT_PROVEN',
        'fullReleaseAdmission': 'NOT_PROVEN',
    }


def packed(entries: list[tuple[str, bytes]]) -> bytes:
    b = io.BytesIO()
    with warnings.catch_warnings():
        warnings.simplefilter('ignore', UserWarning)
        with ZipFile(b, 'w', compression=ZIP_DEFLATED) as z:
            for name, data in entries:
                z.writestr(name, data)
    return b.getvalue()


def self_test(archive: bytes) -> int:
    with ZipFile(io.BytesIO(archive)) as z:
        contents = [(x, z.read(x)) for x in z.namelist()]
    def change(name, tweak):
        return packed([(n, tweak(data) if n == name else data)
                       for n, data in contents])
    def rejected(label, data, strict=False):
        try:
            audit(data, check_outer_hash=strict)
        except (ValueError, UnicodeError, KeyError, json.JSONDecodeError):
            print('EXPECTED_REJECTION ' + label)
            return 1
        raise AssertionError('tampering was accepted: ' + label)
    checks = 0
    checks += rejected('archive SHA-256', archive[:-1] + bytes([archive[-1] ^ 1]), True)
    checks += rejected('missing random JTR', packed([(n,d) for n,d in contents
                  if n != 'interpreter-CollectionViewsRangeRandomizedTest.jtr']))
    checks += rejected('duplicate archive member', packed(contents + [contents[0]]))
    checks += rejected('unexpected file', packed(contents + [('extra.txt', b'x')]))
    checks += rejected('forged passed result', change('normal-CollectionViewsRangeRandomizedTest.jtr',
                     lambda x: x.replace(JTR_TAIL.encode(), b'test result: Failed.')))
    checks += rejected('forged random assertion count', change('normal-CollectionViewsRangeRandomizedTest.jtr',
                     lambda x: x.replace(b'assertions=129024', b'assertions=129023')))
    checks += rejected('wrong original source identity', change('M3_RANGE_INSTALLED_JTREG_PROOF.json',
                     lambda x: x.replace(BASE_TEST_BLOB.encode(), b'0' * 40)))
    checks += rejected('invalid JTR digest', change('M3_RANGE_RANDOMIZED_INSTALLED_JTREG_PROOF.json',
                     lambda x: x.replace(b'"jtr_sha256": "', b'"jtr_sha256": "f')))
    checks += rejected('missing actual JDK binding', change('interpreter-CollectionViewsRangeCompatibilityTest.jtr',
                     lambda x: x.replace(b'testJDK=', b'fakeJDK=')))
    checks += rejected('missing build success', change('normal-randomized-build.log',
                     lambda x: x.replace(b'TEST SUCCESS', b'TEST FAILURE')))
    # Rebase the JTR digest to isolate forged interpreter mode evidence.
    # With the old verifier this passes despite no actual executed -Xint.
    def mode_attestation_forgery():
        original = dict(contents)
        name = 'interpreter-CollectionViewsRangeCompatibilityTest.jtr'
        proof_name = 'M3_RANGE_INSTALLED_JTREG_PROOF.json'
        data = original[name]
        match = re.search(rb'(?m)^[ \t]*-Xint[ \t]+\\+[ \t]*$', data)
        if match is None:
            raise AssertionError('native interpreter option missing from fixture')
        altered = (data[:match.start()]
                   + match.group(0).replace(b'-Xint', b'-Xbogus')
                   + data[match.end():])
        forged_proof = no_duplicate_json(original[proof_name])
        forged_proof['results']['interpreter']['jtr_sha256'] = sha(altered)
        encoded_proof = json.dumps(forged_proof, indent=2).encode('utf-8')
        return packed([(n, altered if n == name else
                        encoded_proof if n == proof_name else data)
                       for n, data in contents])
    checks += rejected('false interpreter flag with matching JTR digest',
                       mode_attestation_forgery())
    # A forged standalone -Xint in a DIFFERENT JTR section must not
    # qualify a main Java command lacking -Xint, even with a rebased
    # per-JTR SHA and intact jtreg success footer/source identity.
    def misplaced_xint_forgery():
        original = dict(contents)
        name = 'interpreter-CollectionViewsRangeCompatibilityTest.jtr'
        proof_name = 'M3_RANGE_INSTALLED_JTREG_PROOF.json'
        data = original[name]
        found = re.search(rb'(?m)^[ \t]*-Xint[ \t]+\\+[ \t]*$', data)
        if found is None or data.count(b'#section:main\n') != 1:
            raise AssertionError('original interpreter/main section not found')
        changed = (data[:found.start()]
                   + found.group(0).replace(b'-Xint', b'-Xbogus')
                   + data[found.end():])
        changed = changed.replace(b'#section:main\n',
                                  found.group(0) + b'\n#section:main\n', 1)
        if len(re.findall(rb'(?m)^[ \t]*-Xint[ \t]+\\+[ \t]*$', changed)) != 1:
            raise AssertionError('forged non-main marker unexpectedly missing')
        forged_proof = no_duplicate_json(original[proof_name])
        forged_proof['results']['interpreter']['jtr_sha256'] = sha(changed)
        encoded_proof = json.dumps(forged_proof, indent=2).encode('utf-8')
        return packed([(n, changed if n == name else
                        encoded_proof if n == proof_name else data)
                       for n, data in contents])
    checks += rejected('misplaced interpreter flag with matching JTR digest',
                       misplaced_xint_forgery())
    # A standalone -Xint in the rerun environment preamble is NOT a JVM
    # option. Recompute its proof digest to isolate this from hash refusal.
    def pre_java_xint_forgery():
        original = dict(contents)
        name = 'interpreter-CollectionViewsRangeCompatibilityTest.jtr'
        proof_name = 'M3_RANGE_INSTALLED_JTREG_PROOF.json'
        data = original[name]
        flag = re.search(rb'(?m)^[ \t]*-Xint[ \t]+\\+[ \t]*$', data)
        if flag is None:
            raise AssertionError('source executed -Xint missing')
        altered = (data[:flag.start()]
                   + flag.group(0).replace(b'-Xint', b'-Xbogus')
                   + data[flag.end():])
        java_line = next((line for line in altered.splitlines(keepends=True)
                          if b'/fastdebug/bin/java ' in line), None)
        if java_line is None or altered.count(java_line) != 1:
            raise AssertionError('source-built java invocation ambiguous')
        altered = altered.replace(java_line, flag.group(0) + b'\n' + java_line, 1)
        if len(re.findall(rb'(?m)^[ \t]*-Xint[ \t]+\\+[ \t]*$', altered)) != 1:
            raise AssertionError('pre-java fake standalone option missing')
        forged_proof = no_duplicate_json(original[proof_name])
        forged_proof['results']['interpreter']['jtr_sha256'] = sha(altered)
        encoded_proof = json.dumps(forged_proof, indent=2).encode('utf-8')
        return packed([(n, altered if n == name else
                        encoded_proof if n == proof_name else data)
                       for n, data in contents])
    checks += rejected('pre-java interpreter flag with rebased JTR digest',
                       pre_java_xint_forgery())
    print('DUAL_NATIVE_NEGATIVE_CONTROLS_PASS count=' + str(checks))
    return checks


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    parser.add_argument('--self-test', action='store_true')
    parser.add_argument('--out', type=Path)
    args = parser.parse_args()
    data = args.archive.read_bytes()
    result = audit(data)
    if args.self_test:
        result['negativeTamperingControls'] = self_test(data)
    result_text = json.dumps(result, indent=2, sort_keys=True) + '\n'
    if args.out:
        args.out.write_text(result_text, encoding='utf-8')
    print(result_text)

if __name__ == '__main__':
    main()
