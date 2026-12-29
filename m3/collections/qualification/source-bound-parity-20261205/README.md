# Exact-source M3JDK21 collections JDK21 acceptance — 2026-12-05

No product implementation/API/JNI source is modified. New test-only source in `test/jdk/jdk/m3/collections/` is admitted through canonical `com.synexia.m3.M3OriginalOwnersParity20261205`. This directly compiles five exact existing M3JDK21 Java source blobs, without stand-ins, and runs the 9,636-scenario old deque contract plus 9,600-scenario new selector/page/refusal oracle in JIT and interpreter modes.

Evidence: `M3JDK21_SOURCE_BOUND_QUALIFICATION_20261205.zip`, containing original first-party source SHA IDs, source-bound replay script, contract/oracle tests, executed javac logs and acceptance ledger. Source baseline `M3JDK21/master@6bf94c8f50e17185e01e5709f9739855b8ac78a7`.

PASS is scoped strictly to these five Java sources and Java backend. Native JNI required refuses when native library absent. Maven/OpenRewrite JUnit, source-built JDK/jtreg/JCK, `-Xcheck:jni`, Eclipse Tycho/Equinox/JDT/SWT/p2 and installed-image release qualification remain **PENDING**. No artificial universal speedup or full-Eclipse claim.
