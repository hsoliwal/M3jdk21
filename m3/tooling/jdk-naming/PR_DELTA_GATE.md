# Package layout: strict release gate and incremental PR gate

The existing pinned `PACKAGE_BASELINE.tsv` continues to define the complete package, module root, split package and M3 type-prefix policy.

**PR admission** compares the synthetic merge result with its base first parent, running the unmodified `package_gate.check()` against the same frozen baseline for both. It fails on every introduced violation, even when the candidate fixes more historic violations than it introduces. It prints all existing and resolved violations instead of hiding them.

**Release / manual admission** still executes `package_gate.py check --tree HEAD` and fails on every remaining historic violation. Passing incremental admission is not the same as making an Apache-only JDK releasable.

**Frozen baseline.** The checker resolves each selected revision to a Git tree once. It reads the package policy blob and the path inventory from that tree. The committed base policy, the committed candidate policy and the local baseline must match byte for byte, including line endings. Restoring a local copy cannot substitute for a missing or changed commit. Supply an exact local copy when the checkout normalizes line endings. A policy mismatch or unavailable input returns exit code 2 and requires investigation before proceeding. Policy changes need separate review. The workflow selects the synthetic merge and its first parent.

Run `python3 -I m3/tooling/jdk-naming/test_package_gate_delta.py` and `python3 -I m3/tooling/jdk-naming/package_gate_delta.py --base-tree HEAD^1 --head-tree HEAD` from a GitHub pull-request merge checkout.

The existing full-tree diagnostic continues to enumerate all debt for remediation and source provenance; the new PR path permits no newly created package, root, unapproved split or M3-prefixed type.
