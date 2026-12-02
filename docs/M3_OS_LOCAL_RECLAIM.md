<!-- SPDX-License-Identifier: Apache-2.0 -->
# Cgroup-v2 memory.high and memory.events.local admission

OSMemoryPressure.sampleLocalReclaim() extends the existing jdk.m3.io OS pressure
owner. It does not introduce a scheduler, polling thread, cache, native module,
JNI symbol, or automatic cache eviction. The previous PSI and inherited hard-limit
APIs remain unchanged.

`memory.high` is the Linux soft throttle/reclaim boundary, not the hard
`memory.max` limit. `memory.events.local` counts only local cgroup events,
while `memory.events` aggregates descendant events; never substitute one for
the other. The returned event counters are cumulative kernel observations,
not instantaneous event rates or durable cgroup identities. If the cgroup
is recreated, do not subtract the two snapshots to estimate a rate.

Unknown or unavailable evidence yields an explicit UNAVAILABLE result, not
fictitious zero throttling. High=-1 means unlimited, while a computed high
headroom of zero is a measured exhausted soft budget. Kernel versions with
no oom_group_kill event return -1 for that counter; future event names are
ignored for forward compatibility. All file reads use existing 4-KiB bounded,
UTF-8, symlink-guarded source owner logic.

The source is built on exact postimage of Synexia/M3JDK21 inherited-cgroup
hierarchy PRs, not independently applicable to the former master file. The
new API is additive; no existing Java 21 public ABI or JNI symbol is removed.

## Qualification

- Local JDK21 JIT and interpreter: focused 4,047 checks each, extended
  4,894-check adversarial proof each, original hierarchy 4,851 each.
- Existing 100,048-check PSI oracle JIT: passed with unchanged semantics.
- Strict Java 21 module compilation and exact source SHA-256 replay: passed.
- Maven/OpenRewrite, complete JDK image, Android/iOS native, non-Linux
  providers and OS memory-efficiency benchmarks: not yet executed.

Kernel semantics: https://docs.kernel.org/admin-guide/cgroup-v2.html
