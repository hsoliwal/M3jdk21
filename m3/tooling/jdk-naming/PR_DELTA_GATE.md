# Package layout: strict release gate and incremental PR gate

The existing pinned `PACKAGE_BASELINE.tsv` continues to define the complete package, module root, split package and M3 type-prefix policy.

**PR admission** compares the synthetic merge result with its base first parent, running the unmodified `package_gate.check()` against the same frozen baseline for both. It fails on every introduced violation, even when the candidate fixes more historic violations than it introduces. It prints all existing and resolved violations instead of hiding them.

**Release / manual admission** still executes `package_gate.py check --tree HEAD` and fails on every remaining historic violation. Passing incremental admission is not the same as making an Apache-only JDK releasable.

**Frozen baseline** changes are refused in the PR lane without separate review: the checker compares the base commit's baseline blob with the candidate's. It rejects an unexpected checkout ref and requests both parents of the synthetic merge, without rebasing or rewriting master.

Run `python3 -I m3/tooling/jdk-naming/test_package_gate_delta.py` and `python3 -I m3/tooling/jdk-naming/package_gate_delta.py --base-tree HEAD^1 --head-tree HEAD` from a GitHub pull-request merge checkout.

The existing full-tree diagnostic continues to enumerate all debt for remediation and source provenance; the new PR path permits no newly created package, root, unapproved split or M3-prefixed type.
