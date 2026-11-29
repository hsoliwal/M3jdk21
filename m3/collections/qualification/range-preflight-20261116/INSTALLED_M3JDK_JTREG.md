<!-- SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

# Actual installed M3JDK21 CollectionViews range jtreg gate

**DRAFT / NOT_EXECUTED at authoring.** The merged static
`jdk.m3.collections.CollectionViews` API has already passed the full
Java21 module and real `DefaultProgressMonitor` main contract,
46 checks in each of three JVM modes:
https://github.com/hsoliwal/M3jdk21/actions/runs/43869199053

This additional gate reuses the repository's existing original Linux
`build-linux.yml` native debug JDK and test bundles, the original
BootJDK/jtreg actions and `make test-prebuilt`. It does not build a
shadow implementation, patch a host JDK or change production sources.

All four original product-source identities are read-only Git-blob pinned:
`CollectionViews.java` `f51f4e8f1f020b37fc75533eca4be1788f43111e`;
`CollectionViewsRangeCompatibilityTest.java`
`91ec27cbbdd8386f53f7c4596c3771cf45be710b`;
JDK `List.java` `095823d6067cf45de03fd68911f46f0ad6624461`;
and `AbstractList.java` `64dd471076610aa68df70be3545ba8ab626208d3`.
The jtreg test uses existing `@modules jdk.m3.collections` and
`@run main/othervm CollectionViewsRangeCompatibilityTest`.

The workflow runs the real test in normal and `-Xint` installed JDK
modes. Only actual individual `.jtr` files with the 46-check output
and a Passing jtreg result count toward the 92-assertion receipt.
Every `.jtr` is SHA-256 recorded; build logs, JTRs and the proof JSON
are uploaded even on failure, with a bounded 14-day retention.

It must not claim a source-built image or jtreg PASS before the native
workflow actually completes. Passing this focused test does not qualify
cross-platform JCK/TCK, HotSpot/JNI, historical recipe custody, general
release admission, canonical Synexia OpenRewrite execution, or
universal source compatibility.
