<!-- SPDX-License-Identifier: Apache-2.0 -->
# M3 OS pressure -> optional viewport and background budgets

Additive Java21 owners, no new JNI bindings or global scheduling service:

- `jdk.m3.io/jdk.m3.os.OSOptionalWorkBudget` consumes the previously merged
  `OSMemoryPressure.Snapshot` at an **explicit caller checkpoint**. PSI
  pressure above 2% scales optional work toward zero at 20% (Synexia's
  existing swap-control thresholds). A measured finite cgroup usage ratio
  above 70% scales to zero near 96%. The more restrictive evidence wins.
- `m3/viewport-core/jdk.m3.viewport.M3ViewportSnapshot.compactOverscan`
  reduces only *extra resident rows*. It retains every visible row, original
  logical identities, model revision, absolute pixel coordinates and masks.
  Existing arrays are copied at most once into four smaller primitive arrays.
  No SWT widget, Swing delegate, UI thread, native handle, or pinned child is
  modified. The old snapshot may still be retained by an existing caller.

The consumer passes `Plan.extraRows()` into
`M3ViewportSnapshot.compactOverscan(...)`. Optional `Plan.optionalWorkers()`
and `Plan.optionalScratchBytes()` are advisory upper bounds for new
*discretionary* work only: NEVER skip mandatory operations or release
correctness-owned data when the budget is zero.

**Unavailable telemetry is not healthy telemetry.** The plan preserves input
budgets when a source is UNAVAILABLE and exposes `measured=false`. HOST PSI
remains HOST-scoped. Windows/Android/macOS/BSD native pressure providers are
not invented by this bridge. Hard Java-Xmx accounting and existing JVM GC
remain the allocators' authority. This code does not create background threads,
files, native probes, event listeners, or cache eviction mechanisms.

## Qualification and provenance

- Existing `M3ViewportSnapshot.java` original Git blob
  `21dac3ae9eff3a4cdde42e5130ac1a0081b493f7` and SHA-256
  `a213d6f04f73e5288e06dd43cc9b7e92b6ba4994df8fc7177319c251f3292dbc`.
- The two refined Java source files and tests are SHA-256 pinned in
  `test/jdk/jdk/m3/os/SOURCE_OS_VIEWPORT_BUDGET_SHA256.txt`.
- Strict Java21 source and `jdk.m3.io` module compile; focused budget and
  viewport proof JIT and `-Xint` outputs identical. Current results:
  505,292 budget checks and 3,002,207 viewport checks per JVM mode.
- Old viewport public signatures preserved; one new method added.
- Repro: `bash test/jdk/jdk/m3/os/validate-os-viewport-budget-java21.sh`.

**HOLD:** full M3JDK21 image, full viewport Maven/JUnit, SWT/Nebula native
adapters, Windows/Android/iOS/BSD pressure-provider tests and controlled
CPU/RSS/overscan benchmark. A measured pressure budget is not permission to
reclaim anything other than explicitly optional, reconstructible rows.
