<!-- SPDX-License-Identifier: Apache-2.0 -->
# M3JDK21 OS PageGeometry — additive mapping planner

**Implementation:** new class
`src/jdk.m3.io/share/classes/jdk/m3/os/PageGeometry.java`, in the
existing exported `jdk.m3.os` package of the integrated `jdk.m3.io`
JDK module. The previously merged
[OS capability probe #3107](https://github.com/hsoliwal/M3jdk21/pull/3107)
and `java.base/java.nio` sources are unchanged.

The purpose is to exploit actual OS page geometry in M3 String mmap
segments, M3FS windows and pooled native/array-backed collections without
breaking Java 21 API, binary compatibility, object ownership, or JNI.

## Two distinct native alignment values

The actual **memory page size** and the **native file-mapping offset
granularity** must not be conflated. For example, Windows documents
`SYSTEM_INFO.dwPageSize` separately from
`SYSTEM_INFO.dwAllocationGranularity`; 4 KiB pages and 64 KiB
allocation granularity are a valid planning scenario. Android systems
can operate with 16 KiB memory pages and additionally require
appropriately aligned ELF shared-library segments and packaging.

`PageGeometry.measured(OSCapabilities.Snapshot)` refuses to guess when
native probing is unavailable, including Android/iOS/Windows/BSD at present.
`forPlanning(int)` accepts an explicitly declared hypothetical page size
**only for computation**, never enabling a backend.

A native owner calls
`planWindow(offset, logicalBytes, nativeMappingOffsetGranularity)`
using an independently qualified granularity. It receives the aligned
file offset, logical view offset, the **exact map length** and the
separately rounded virtual page coverage; it must not extend a file
to the rounded span, nor may it treat page-size measurement as authority
for platform sandbox, mmap lifetimes, or unmapping.

Checked nonnegative long arithmetic rejects overflow or invalid
alignment. No native memory is allocated or mapped by this planner.
All existing NIO and JNI behavior remains unchanged.

## Verification

```sh
bash test/jdk/jdk/m3/os/validate-page-geometry-java21-linux.sh
```

Executed on OpenJDK 21 Linux x86-64, source-sealed:

- New Java class source blob `8a2d8c63bd9abbee9408f0ba0a771230f1662104`,
  SHA-256 `6bbd33622d2fb548f71bd99c2e5f94d73196c97f508938c99dbec3ab22438018`.
- Regression test Git blob `a36f362d096cac7d005f67db92765aac254a13f1`,
  SHA-256 `e8a315138151a5433d7f0b5d4a6cb081886b62def90bab3a8d15a89c0fdc9665`.
- Java 21 strict module compile, real generated JNI header and strict C17
  native library build.
- Native-loaded JIT and interpreter: **1,625,281 page checks each**, plus
  original **902 OS-capability checks** each.
- Native-disabled and absent library: **1,625,135 page checks each**, plus
  original **389 OS-capability checks** each, remaining UNPROBED.
- Covers page sizes 512 B through 1 MiB, 16 KiB Android-style planning,
  4 KiB page/64 KiB mapping-granularity Windows planning,
  long-overflow guards, and real read-only Linux FileChannel mapping.

These checks are repeated deterministic cases, not independent datasets.
Linux hardware execution does not qualify Android/Windows/macOS/iOS/BSD
native backends, device ELF packaging, complete JDK image/jtreg/JCK or
benchmarked latency and memory usage.

## Recipe dependency, HOLD and future OS extensions

Private canonical source-sealed recipe:
[Synexia PR #19561](https://github.com/hsoliwal/com.synexia/pull/19561).
The task uses the existing `M3HashPinnedJavaSnapshotRecipe`
(`ABSENT`→one exact Java21 class); its 3 hosted Maven JUnit tests
were **NOT RUN locally**. This product PR must remain a draft
until the canonical recipe and independent installed JDK tests execute.

Future OS providers must use native feature detection, not OS release
strings: Windows I/O-ring `QueryIoRingCapabilities` plus IOCP fallback,
Apple `kqueue`/dispatch and Metal, Android page-size-aligned native libraries,
BSD `kqueue`/Capsicum, AIX, and other JDK donor families. No untested
platform may be marked AVAILABLE and no JDK NIO backend is switched.

### Primary platform references

- https://developer.android.com/guide/practices/page-sizes
- https://learn.microsoft.com/en-us/windows/desktop/api/sysinfoapi/ns-sysinfoapi-system_info
- https://learn.microsoft.com/en-us/windows/win32/api/memoryapi/nf-memoryapi-mapviewoffile
- https://docs.kernel.org/admin-guide/sysctl/kernel.html
