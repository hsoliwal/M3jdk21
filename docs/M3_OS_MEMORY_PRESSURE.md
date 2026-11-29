<!-- SPDX-License-Identifier: Apache-2.0 -->
# Read-only OS memory-pressure substrate for M3JDK21

This contribution is **not a new JVM, swap engine, eviction policy or timer**.
It extends the existing `jdk.m3.io` module with `jdk.m3.os.OSMemoryPressure`
and preserves all Java 21, JDK NIO, and native ABI contracts.

## Qualified sources and semantics

- **Linux cgroup v2**: membership from `/proc/self/cgroup` (`0::`), PSI
  metrics from that cgroup's `memory.pressure`, and optional finite
  `memory.current` / `memory.max`. The real cgroup directory must remain
  inside the selected canonical cgroup root; traversal and symlink escapes
  are refused. Each input is limited to 4096 UTF-8 bytes and read-only.
- **Linux host fallback**: `/proc/pressure/memory` is clearly labeled
  `HOST`. Host-level pressure does not imply a particular container's
  consumption or permission, and cannot inherit a failed cgroup quota.
- **Unavailable**: if neither source can be trusted/read, report
  `UNAVAILABLE`, not a zero-pressure value or an optimization signal.
- **Unlimited cgroup**: `memory.max=max` is not an addressable byte limit.
  PSI may still be observed; quota fields remain -1. During reclaim,
  `memory.current` may temporarily exceed `memory.max`, so `usageRatio()`
  is deliberately not clipped.
- **Other operating systems**: no Linux PSI is inferred on Android, iOS,
  Windows, macOS, FreeBSD, NetBSD, OpenBSD, AIX or illumos. Native
  implementations require separate ABI/permission/packaging evidence.

## Ownership and performance boundary

Sampling happens **only** when explicitly called. There is no polling
thread, timer, callback, JNI symbol, kernel memory-ring allocation,
filesystem mutation or blocking host-request protocol. The bounded parser
may allocate a small number of objects per snapshot but retains no
per-entry hash graph or persistent resource handles.

The owner-specific memory controllers remain separate:

- M3 collections transient facade/primitive cache owners may consume a
  normalized pressure hint after preserving pinned and correctness-owned
  state; `OSMemoryPressure` itself never evicts a mapping.
- M3 String composite segments and immutable lexicon pages cannot be
  destroyed merely because global host PSI indicates pressure. Caches and
  scratch storage may opt into a bounded policy.
- SWT/Nebula viewport overscan and LRU lifecycle decisions belong to the
  actual widget parent and must preserve UI thread, focus, selection,
  accessibility, and native control ownership.
- M3FS may use cgroup-local PSI to *plan* bounded background work, not
  suppress kernel errors, skip fsync, or infer disk durability.

The first-party donor `hsoliwal/com.synexia` `SwapPressureController`
(Git blob `fd257671a7ca6bae09e30c22bac91e2bdba89c22`, Apache-2.0)
already uses Linux cgroup/PSI signal semantics; this additive JDK owner
reuses only the sampling model, not the donor's higher-level cache policy.

## Other OS features to converge next

| Platform | Relevant native resource telemetry | Mandatory qualifier |
| --- | --- | --- |
| Windows 11 / Server | `CreateMemoryResourceNotification`, `QueryMemoryResourceNotification`, Windows Job Object memory limits | Actual kernel handle, lifetimes, native ABI and sandbox permission |
| macOS / iOS | Dispatch memory-pressure source, platform memory warnings, `os_proc_available_memory` where eligible | Dedicated AppKit/UIKit bridge and platform lifecycle; iOS restrictions |
| Android ARM64 | ART/native memory pressure callbacks, `onTrimMemory`, cgroup pages (4/16 KiB) | 16 KiB JNI/ELF/native memory packaging, independent ART-vs-JVM qualification |
| FreeBSD and other BSDs | Native VM/process resource accounting and kqueue | Native event/VM API and correct process/host accounting |
| Linux | PSI some/full, cgroup v2 memory and resource-availability limits | Current reader is read-only; kernel/cgroup policy and permissions matter |

**Sources:** https://docs.kernel.org/accounting/psi.html ;
https://docs.kernel.org/admin-guide/cgroup-v2.html ;
https://learn.microsoft.com/en-us/windows/win32/api/memoryapi/nf-memoryapi-querymemoryresourcenotification ;
https://developer.apple.com/documentation/dispatch/dispatch_source_type_memorypressure .

## Qualification

Source-pinned Java21 module tests and real read-only host fallback were
executed in JIT and interpreter modes (**100,048 checks each**). Test cases
include nested/escaped cgroups, symlink boundaries, malformed/truncated
PSI, 20,000 deterministic random PSI samples, unlimited quotas and
non-Linux classification. Linux host PSI was **UNAVAILABLE** in the local
sandbox; its absence was not treated as healthy data.

Canonical Maven/OpenRewrite JUnit, the complete installed JDK image,
Windows/Apple/Android/BSD implementations and controlled performance/energy
measurements remain **HOLD** until independently executed. Merging this
additive OS-source packet does not itself validate those backends.
