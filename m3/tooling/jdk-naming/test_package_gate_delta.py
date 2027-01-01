#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Self-test the additive PR gate; preserve the independent full-release gate."""
import sys
import types
from pathlib import Path
sys.path.insert(0, str(Path(__file__).parent))
import package_gate as g
import package_gate_delta as d

BASE=[
  'm3/search/pom.xml', 'm3/search/src/main/java/jdk/m3/search/Search.java',
  'm3/search/src/main/java/jdk/m3/search/M3Old.java',
  'm3/arrays/pom.xml','m3/arrays/src/main/java/jdk/m3/arrays/Array.java',
]
# Pin one clean preimage; the base tree intentionally has one grandfathered violation.
BASELINE='\n'.join(g.baseline_rows([p for p in BASE if not p.endswith('M3Old.java')]))
checks=0

def expect(candidate, introduced=0, preexisting=1, resolved=0):
    global checks
    new, old, fixed = d.delta(BASE,candidate,BASELINE)
    assert (len(new),len(old),len(fixed))==(introduced,preexisting,resolved), (new,old,fixed)
    checks+=1

expect(BASE)
expect(BASE+['m3/search/src/main/java/jdk/m3/search/More.java'])
expect(BASE+['m3/search/src/main/java/jdk/m3/search/M3New.java'],introduced=1)
expect(BASE+['m3/search/src/main/java/jdk/m3/search/newarea/Helper.java'],introduced=1)
expect(BASE+['m3/newmodule/pom.xml','m3/newmodule/src/main/java/jdk/m3/newmodule/N.java'],introduced=2)
expect([p for p in BASE if not p.endswith('M3Old.java')],preexisting=0,resolved=1)
expect([p for p in BASE if not p.endswith('M3Old.java')] +
       ['m3/search/src/main/java/jdk/m3/search/M3Replacement.java'],introduced=1,preexisting=0,resolved=1)
# Splitting an existing package into a third root after the base's two roots is new,
# even if the original baseline already includes its first split.
base=BASE+['m3/other/pom.xml','m3/other/src/main/java/jdk/m3/search/Other.java']
new, old, fixed=d.delta(base,base+['m3/new/pom.xml','m3/new/src/main/java/jdk/m3/search/New.java'],BASELINE)
assert len(new)>=2 and len(fixed)>=1 and any('SPLIT_GROWS' in r for r in new)
checks+=1
print(f'PACKAGE_LAYOUT_DELTA_SELF_TEST checks={checks} PASS')

# Integration smoke: the CLI must refuse a tampered policy baseline and detect
# new prefixed types even when preexisting violations were present at merge base.
import subprocess
import tempfile
with tempfile.TemporaryDirectory() as scratch:
    r=Path(scratch)
    def git(*args):
        return subprocess.check_output(['git','-C',str(r),*args],text=True).strip()
    git('init','-q')
    git('config', 'core.autocrlf', 'false')
    git('config','user.email','ci@example.org')
    git('config','user.name','CI')
    bpath=r/'m3/tooling/jdk-naming/PACKAGE_BASELINE.tsv'
    bpath.parent.mkdir(parents=True)
    bpath.write_bytes((BASELINE + '\n').encode('utf-8'))
    for name in BASE:
        f=r/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text('// baseline\n')
    git('add','.')
    git('commit','-qm','baseline with historic violation')
    base_sha=git('rev-parse','HEAD')
    cmd=[sys.executable,str(Path(__file__).with_name('package_gate_delta.py')),
         '--base-tree',base_sha,'--head-tree','HEAD','--baseline',str(bpath)]
    p=r/'m3/search/src/main/java/jdk/m3/search/M3New.java';p.write_text('// new\n')
    git('add','.');git('commit','-qm','new violation')
    bad=subprocess.run(cmd,cwd=r,capture_output=True,text=True)
    assert bad.returncode==1 and 'introduced=1' in bad.stdout,bad
    checks+=1
    # The candidate changed outside the caller's working directory.
    nested = subprocess.run(cmd, cwd=bpath.parent, capture_output=True, text=True)
    if (nested.returncode, nested.stdout) != (bad.returncode, bad.stdout):
        raise AssertionError(f'working directory changed PR admission: {nested!r}')
    checks += 1
    p.unlink();git('add','.');git('commit','-qm','undo')
    good=subprocess.run(cmd,cwd=r,capture_output=True,text=True)
    assert good.returncode==0 and 'introduced=0' in good.stdout,good
    checks+=1
    bpath.write_text(BASELINE+'\n# unreviewed baseline mutation\n')
    git('add','.');git('commit','-qm','tamper baseline')
    badpolicy=subprocess.run(cmd,cwd=r,capture_output=True,text=True)
    assert badpolicy.returncode==2 and 'baseline changed' in badpolicy.stdout,badpolicy
    checks+=1

    # A restored working copy must not conceal a change to the selected head.
    original = (BASELINE + '\n').encode('utf-8')

    def policy(expected, label):
        global checks
        run = subprocess.run(cmd, cwd=bpath.parent, capture_output=True, text=True)
        if (run.returncode != expected or
                (expected == 2 and 'PACKAGE_LAYOUT_DELTA refused' not in run.stdout + run.stderr)):
            raise AssertionError((label, expected, run))
        checks += 1

    bpath.write_bytes(original)
    policy(2, 'changed committed baseline with clean working copy')
    bpath.write_bytes(original.replace(b'\n', b'\r\n'))
    git('add', '.')
    git('commit', '-qm', 'change committed line endings')
    bpath.write_bytes(original)
    policy(2, 'changed committed line endings')
    bpath.unlink()
    git('add', '.')
    git('commit', '-qm', 'remove committed baseline')
    bpath.write_bytes(original)
    policy(2, 'missing committed baseline')
    git('add', '.')
    git('commit', '-qm', 'restore baseline')
    policy(0, 'restored baseline')
    bpath.write_bytes(original.replace(b'\n', b'\r\n'))
    policy(2, 'changed local line endings')
    bpath.unlink()
    policy(2, 'missing local baseline')

    # Compare a PR tree from a separate checkout (from #3726). A clean local baseline must
    # not hide an edited or missing policy in either tree, and a refusal prints no delta.
    bpath.write_bytes(original)
    clean_sha = git('rev-parse', 'HEAD')
    changed_sha = git('rev-parse', ':/tamper baseline')
    missing_sha = git('rev-parse', ':/remove committed baseline')
    git('checkout', '-q', '--detach', clean_sha)

    def check_policy(base, head, status, marker):
        global checks
        call = [sys.executable, '-I', '-B', str(Path(__file__).with_name('package_gate_delta.py')),
                '--base-tree', base, '--head-tree', head, '--baseline', str(bpath)]
        result = subprocess.run(call, cwd=bpath.parent, capture_output=True, text=True)
        if result.returncode != status or marker not in result.stdout + result.stderr:
            raise AssertionError(f'policy comparison expected {status}, got {result!r}')
        if status == 2 and ('INTRODUCED' in result.stdout or 'introduced=' in result.stdout):
            raise AssertionError('computed a delta after policy refusal')
        checks += 1

    refused = 'PACKAGE_LAYOUT_DELTA refused'
    check_policy(base_sha, changed_sha, 2, 'baseline changed')
    check_policy(base_sha, missing_sha, 2, refused)
    check_policy(missing_sha, clean_sha, 2, refused)
    check_policy(base_sha + '^{tree}', 'HEAD', 0, 'introduced=0')
    bpath.write_bytes(original.replace(b'\n', b'\r\n'))
    check_policy(base_sha, clean_sha, 2, 'baseline changed')
    check_policy(base_sha, changed_sha, 2, 'baseline changed')
    bpath.unlink()
    check_policy(base_sha, clean_sha, 2, refused)
    bpath.write_bytes(original)
    check_policy(base_sha, clean_sha, 0, 'full_release_gate_required=1')
print(f'PACKAGE_LAYOUT_DELTA_INTEGRATION checks={checks} PASS')
