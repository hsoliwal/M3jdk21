<!-- SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

# CollectionViews randomized test: exact source receiver (HOLD)

Only one original JDK test and the existing M3 module qualification workflow
change. No runtime API, original JDK method, JNI owner or behavior is changed.

Canonical source-first recipe: https://github.com/hsoliwal/com.synexia/pull/19559
ABSENT preimage; original M3HashPinnedJavaSnapshotRecipe sole mutator.
Exact Java source SHA-256:
c48d8fd706ab5ec152d6e0c99e7c163a934f4cf21f460e9d43c2143264ca3ffe
Git blob: 901783a2e532e7454548a34ec4b233af50918c56

This candidate compiles the source-sealed JDK randomized test against the
already built real jdk.m3.collections module, including the actual
DefaultProgressMonitor. It requires 129,024 assertions in each of default,
interpreted and tier-1 modes, without changing the existing 46-check main.

Local strict Java21 method-body model: PASS, 387,072 assertions.
Actual OpenRewrite SDK source replay: NOT_RUN.
Actual product real-module test: NOT_RUN at authoring.
Installed JDK jtreg for randomized test: NOT_RUN.
General release provenance, JCK, platform and source compatibility: HOLD.

Do not merge the product test before the source-first recipe and fixed-point
SDK receipt are qualified and independently reviewed.
