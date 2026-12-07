# String layout invariant

Owner decision 47 (2026-11-17), an invariant of the entire JDK:

```java
private final byte[] value;   // Java 21 compatibility is the interned bytes
private final char[] chValue; // Java 21 compatibility is the interned chars: JNI array, protected internally
```

Every `java.lang.String` holds its text twice in Java 21 form, and fills both arrays when it is made:

- `value` holds the bytes exactly as Java 21 lays them out: Latin-1 or UTF-16 by `coder`.
- `chValue` holds the UTF-16 units.

Neither array is ever written again. `chValue` never leaves `String`: a caller only ever receives a copy.

An M3-backed String keeps its canonical owner and coordinate in `m3` as well. Its `value` is then the byte shadow of that text, filled in Java (decision 50). The zero-length layout sentinel of the earlier M3 design is retired.

> **Amendment, 2026-12-05.** Decision 51 below made `chValue` lazily filled, and the merged stage I/J code (#3293) goes further than "neither array is ever written again" and "`chValue` never leaves `String`": string deduplication may swap a String's `chValue` for an equal array, and JNI `GetStringCritical` normally hands native code a pinned pointer to it. The section "Decisions 50/51 as delivered by stage I/J (#3293)" at the end of this document records what the merged code does. Where it differs from this section, that record governs.


## Decision 51: chValue is lazily filled and const (supersedes the eager fill below)

The owner refined the invariant on 2026-11-17 ("or use const", "lazily filled"):

- `value` is unchanged. It is final, holds the real bytes, and is filled at construction.
- `chValue` is a const array:
  - It is `@Stable` and not final.
  - It is `null` until the first whole-string char demand.
  - On that demand, `String.constChars()` fills it once from the chars of `value` and publishes it by one compare-and-set from `null`: of racing first callers exactly one installs its array and the others return it. The store-store fence and plain store this replaced let two first callers each install an equal array (VM-lane finding F3). Gate: `StringConstCharsOnceTest`.
  - It is never written again and never handed to a caller.
- The demands that fill `chValue`:
  - `toCharArray()`, which returns a clone of it;
  - `getChars(0, length(), ...)`.
- A partial `getChars` copies from `chValue` when it is present. Otherwise it takes the previous paths, so a small range of a large string never allocates the whole `char[]`.
- No constructor and no VM creation path fills `chValue` any more.
  - `java_lang_String::fill_char_value` and the offset stay for the JNI string accessors (stage J).
  - C2 `OptimizeStringConcat` is back to its stock default and stock man page text, because a String without `chValue` is a valid state.

Proof: `record/layout-invariant/LAZY_PROOF.txt`, run on master `9ed7c43441fa`.

- The javac closure exits 0.
- `StringLayoutInvariantTest` passes 40,040 Strings in all four configurations:
  - default;
  - `-XX:-CompactStrings`;
  - `-Xcomp`;
  - `-Xcomp -XX:+OptimizeStringConcat`.
- Every site passes, including the VM-made literals, because the lazy fill runs in Java.
- Discriminator: the same test fails on the eager master.

> **Amendment, 2026-12-05.** The merged stage I/J code (#3293) goes beyond "never written again and never handed to a caller". String deduplication may replace a filled `chValue` with an equal array, or seed a null one. JNI `GetStringCritical` fills a null `chValue` and hands native code a pinned pointer to it, except in the copy cases listed at the end of this document. Both are the delivered and reviewed behaviour of decision 51, not violations of it; do not "repair" them. The section "Decisions 50/51 as delivered by stage I/J (#3293)" at the end of this document records what the merged code does. Where it differs from this section, that record governs.

## Decision 50: the M3 shadows are Java; value and coder agree

The owner's decision 50 (2026-11-17) keeps M3-backed Strings on the layout of every other String. Its parts, in landing order:

- **Java shadows.** `M3String.materialize()` and `M3String.charShadow()` fill fresh arrays in Java from the owners' bulk reads, the same `getBytes` and `getChars` the JNI called back. The natives `nativeByteShadow` and `nativeCharShadow` are gone from `M3String.java`, and `String.c` is the upstream jdk21u file again. Gate: `M3StringJavaShadowTest`.
- **Canonical coder.** `value` is laid out in the canonical coder of the text: Latin-1 exactly when Compact Strings are on and every unit fits, else UTF-16. `coder()` of every String reports the coder of its `value`, never the owner coder: a tuple ORs its children's coders, so a UTF-16 owner can hold an all-Latin-1 range, and `materialize()` lays such a range out in Latin-1. Admitted UTF-16 caller bytes that the pool found all Latin-1 are laid out again in Latin-1. Gates: `StringLayoutInvariantTest` (value and `coder()` agree, the coder is canonical) and `M3StringJavaShadowTest`.
- **Unit reads read value.** `charAt`, `codePointAt` and `codePointBefore` of an M3-backed String take the stock paths; an out-of-range `charAt` throws the stock `StringIndexOutOfBoundsException`. `codePointCount` keeps its O(1) prepared-facts gate and the code point geometry, and otherwise counts over `value`. `hashCode` keeps the O(1) whole-owner or prepared hash and otherwise hashes `value` with the vectorized intrinsic. The const char fill and a partial `getChars` inflate `value` instead of walking the owners. Gate: `M3StringValueReadsTest`.
- **Compare methods read value.** `equals`, `compareTo`, both `regionMatches`, both `contentEquals` and `CASE_INSENSITIVE_ORDER` compare the values through the stock `StringLatin1` and `StringUTF16` paths, behind their O(1) gates: `M3String.equalityGate` for `equals` (same coordinate, same immediate text, lengths, whole-owner and prepared range Java hashes, a cached flat hash), the same-coordinate gate of `compareTo`, and the prepared-facts gates of both `regionMatches`, now only for a positive length. Gate: `M3StringValueCompareTest`.

> **Amendment, 2026-12-05.** "The const char fill and a partial `getChars` inflate `value` instead of walking the owners" holds for the Java paths: `String.constChars()` and a partial `String.getChars`. The VM fill in JNI `GetStringCritical` walks the M3 owners of an M3-backed String. So do the VM copies when `chValue` is absent: JNI `GetStringChars` and `GetStringRegion` copy out of `chValue` when it is present, and otherwise through `java_lang_String::copy_chars`, which the `GetStringCritical` copy path always uses; for an M3-backed String `copy_chars` walks the owners. The JNI UTF functions never read `chValue`, and they convert an M3-backed String from its owners as well. See "Decisions 50/51 as delivered by stage I/J (#3293)" at the end of this document.

The sections below describe the eager stage 1 (#3258) as it landed. They hold for `value`; for `chValue`, read "filled once on demand" wherever they say "filled at construction".

## Sites that make a String

| Site | Owner | Fill |
|---|---|---|
| 17 constructor paths that assign `m3` | `String.java` | `layoutChars(value, coder, m3)`: the JNI char shadow when M3-backed, else `StringLatin1.toChars` or `StringUTF16.toChars` |
| `String(String)` | `String.java` | shares the original's `chValue`, as it shares `value` |
| `create_from_unicode`, `create_from_str`, `create_from_symbol` | `javaClasses.cpp` | `fill_char_value` once the bytes are final |
| C2 `PhaseStringOpts` | `c2_globals.hpp` | `OptimizeStringConcat` defaults to false |

**VM creation paths.** The three `create_from_*` functions are the only callers of `basic_create`, and `basic_create` is the VM's only String allocator; a code search of the jdk21u sources confirms it. Every VM-made String comes through one of them:

- JNI `NewString` and `NewStringUTF`;
- StringTable literals;
- symbols, class names and platform strings;
- CDS dump-time strings.

**C2 string concatenation.** `PhaseStringOpts` allocates a String and stores only `value` and `coder`, so its Strings would lack `chValue`. The gate test catches this: under `-Xcomp` on a VM that still optimizes, `StringBuilder.toString` fails.

The other concatenation paths need no special handling because they build through String constructors:

- javac's `invokedynamic` concatenation goes through `StringConcatHelper` to `new String(byte[], byte)`;
- `StringBuilder.toString` goes through `new String(byte[], byte)`.

**What proves every path is covered.** `chValue` is `final`, so javac's definite-assignment rule proves that no constructor path skips it.

## Proof (this PR)

**Compile.** `compile_closure.sh` compiles master's `String.java` with its 45-file M3 closure against the stock JDK 21 `java.base`. It runs `javac -Xlint:all,-this-escape -Werror` and gets exit 0 both before and after the recipe.

**Run.** `StringLayoutInvariantTest` checked 40,039 Strings on the stock VM with the edited `java.base` and `-Dlayout.vmSites=false`. It covers:

- 31 Java construction sites;
- 20,000 C1/C2-compiled builder chains;
- 20,000 compiled concatenations.

| Run | Result |
|---|---|
| default | PASS |
| `-XX:-CompactStrings` | PASS |
| `-Xcomp -XX:-TieredCompilation` (stock C2 optimizes) | FAIL: `StringBuilder.toString` has a null `chValue` |
| `-Xcomp -XX:-TieredCompilation -XX:-OptimizeStringConcat` | PASS |
| default, VM sites included (stock VM) | 8 VM sites null, as expected without the VM part: literal, empty literal, `Class.getName`, system property, `Thread.getName`, `StackTraceElement`, `intern`, `new String(literal)` |

The JDK build of this PR fills those 8 sites. CI runs the test with all four `@run` lines and the VM sites strict.

## Cost

Every String carries its chars. That is 2 bytes per char per distinct text, plus a 16-byte array header. With compressed oops, `chValue` takes the alignment gap left by the `m3` field, so a String object keeps its 32 bytes. VM-made Strings fill the array with one extra allocation.

## Next stages

1. **Readers.** Done for Java (recipe `record/layout-invariant/string_readers_chvalue.py`, proof `READERS_PROOF.txt`): `getChars` is one `System.arraycopy` from `chValue` after its unchanged bounds checks, and `toCharArray` returns `chValue.clone()`. M3-backed Strings no longer walk their owners per call, and the families' bulk windows inherit this, since they read through `getChars`. A String made outside the invariant keeps the previous paths. Still owed: `JNI GetStringChars`/`GetStringCritical` read `chValue` without inflating; the critical path pins it.
2. **Interning.** Equal texts share one interned `value` and one `chValue`. This goes through the M3 pool for M3-backed Strings and through string deduplication for flat ones. Today, sharing happens only through `String(String)` and `intern()` identity.
3. **Gate.** A naming and census gate rejects a new `String` allocation site that does not fill `chValue`.

## Decisions 50/51 as delivered by stage I/J (#3293)

Amendment, 2026-12-05. Nothing above is withdrawn or reworded. This section records what the merged code does with `chValue`. Stages J, J0 and I landed in #3293, stacked on #3292 (string-facts S1 to S6). Both merged on 2026-11-17, and #3293 reached master with #3292's merge commit `20c4e80df506`. Where the delivered behaviour goes beyond the original wording of decision 51, or of decision 50's fill clause, the delivered behaviour, as reviewed in #3293, governs. Owner directive hsoliwal/com.synexia#18237 and its conditions remain binding as refined by decisions 47, 50 and 51 and by this record.

Citations are file:line at master `85766bb9ec3d` (2026-12-05), the base of this amendment; every cited file is byte-identical there to master `9c1bf1da14de`, where it was read. `String.java` is `src/java.base/share/classes/java/lang/String.java`. The HotSpot files are under `src/hotspot/share/`: `classfile/javaClasses.cpp`, `classfile/javaClasses.inline.hpp`, `prims/jni.cpp`, `gc/shared/stringdedup/stringDedupTable.cpp`, `cds/archiveHeapWriter.cpp`, `runtime/globals.hpp` and `runtime/javaThread.hpp`. Each of these HotSpot files is byte-identical at that commit to its version in the #3292 merge.

### What `chValue` is

- `byte[] value` stays the String's payload. It holds the real bytes and is filled at construction (`String.java:148-163`). It is `final` for Java code. As in stock JDK 21, string deduplication may still replace the `value` reference with an equal array (`stringDedupTable.cpp:619-629`).
- `chValue` is a `@Stable`, non-final `char[]` holding the String's UTF-16 units (`String.java:165-176`). It is `null` until one of these happens:
  - a fill path below fills it;
  - `String(String)` copies the original's reference, which may itself be `null` (`String.java:298`);
  - string deduplication seeds it with an equal, already filled array (UTF-16 Strings only, see below);
  - for a String loaded from the CDS archive, it arrives as filled at dump time (see CDS below).
- No constructor and no VM creation path fills it.
- `chValue` is never a second spelling store. It is a derived copy of the text, made from `value` or from the M3 owners. The canonical text stays `value`, together with the M3 owner and coordinate for an M3-backed String.

### The two fill paths

1. **Java: `String.constChars()`** (`String.java:14406-14423`).
   - Its callers are `toCharArray()` (`String.java:13819-13821`) and a whole-string `getChars(0, length(), ...)` (`String.java:1832`).
   - It inflates `value` with `layoutChars` (`String.java:14438-14447`), which calls `StringLatin1.toChars` or `StringUTF16.toChars`.
   - It never walks the M3 owners, also for an M3-backed String, because `value` and `coder` agree (decision 50).
2. **VM: JNI `GetStringCritical`** (`jni.cpp:2858-2873`).
   - When `chValue` is absent and the thread does not hold the GC locker (see the copy cases below), it calls `java_lang_String::fill_char_value` (`javaClasses.cpp:314-334`).
   - That function allocates a `char[]` and fills it with `java_lang_String::copy_chars` (`javaClasses.cpp:539-568`).
   - For an M3-backed String, `copy_chars` hands the copy to `java_lang_M3String::copy_chars` (`javaClasses.cpp:550-553`, `:1110-1116`), which walks the atom, immediate and tuple owners (`copy_owner_chars`, `javaClasses.cpp:1043-1108`). Otherwise it reads the flat `value`, inflating Latin-1 bytes.
   - `fill_char_value` fills nothing for a String whose `value` is null, that is, one allocated but never constructed (`javaClasses.cpp:322-325`).

No other code allocates and fills a `chValue` array; string deduplication can only install an equal array that is already filled (see below). At this commit, under `src/`, only `String.java` names the field outside HotSpot. In HotSpot, `fill_char_value` has the one caller above, and `cmpxchg_char_value` is called only by `fill_char_value` and by string deduplication.

### Publication, and contents that never change

- Both fill paths fill the array completely before they publish it, and both publish it with one compare-and-set from `null`:
  - Java: `Unsafe.compareAndSetReference` (`String.java:14418-14420`);
  - VM: `cmpxchg_char_value` (`javaClasses.cpp:332`, `javaClasses.inline.hpp:82-90`).
- Of racing first fills, Java or VM, exactly one array is installed, and every loser returns the installed array.
- The VM reads `chValue` with an acquire load (`javaClasses.inline.hpp:74-80`).
- `chValue` is never written back to `null`. Every writer after construction installs a non-null array: `constChars()` the array it just made, `fill_char_value` an array allocated with `CHECK_NULL` (`javaClasses.cpp:327`), and deduplication only an array it found (`stringDedupTable.cpp:670-671`). `cmpxchg_char_value` also asserts it (`javaClasses.inline.hpp:87`). The only other write is `String(String)` copying the original's reference, possibly `null`, at construction (`String.java:298`).
- Once an array is filled, its contents never change. No Java or VM code writes into it after it is published.

### String deduplication swaps in an equal array (stage I)

The reference in `chValue` is not write-once. String deduplication may replace it with a different array holding the same chars (`stringDedupTable.cpp:643-673`):

- The table holds weak references to `char[]` const chars beside the `byte[]` values. Entries are hashed over their raw bytes and match only with an equal hash, the wanted klass and identical raw bytes (`stringDedupTable.cpp:167-200`, `:482-488`).
- `deduplicate()` runs `deduplicate_chars()` first (`stringDedupTable.cpp:683`):
  - a filled `chValue` is replaced by the table's equal `char[]`, or added to the table when no equal one is there;
  - a null `chValue` is seeded with the table's equal `char[]`, when there is one, only for a UTF-16 coder, whose `value` bytes are its chars. A Latin-1 String with a null `chValue` is never seeded.
- The exchange runs under `StringDedupIntern_lock` behind the deduplication-forbidden check (`stringDedupTable.cpp:631-641`). It replaces only the array that was compared, or `null`, never writes `null` and allocates no Java array.
- Some Strings keep their `chValue` as it is:
  - a deduplication-forbidden String (`stringDedupTable.cpp:637-638`);
  - a text of more than `max_jint` raw bytes is skipped (`stringDedupTable.cpp:658-660`);
  - an M3-backed String is not deduplicated at all (`stringDedupTable.cpp:677-681`).
- Deduplication runs only when it is enabled; `UseStringDeduplication` defaults to false (`globals.hpp:1897`).

So the chars a String's `chValue` holds never change, but the identity of the array may: an equal, shared array can be swapped in whenever deduplication processes the String.

### JNI: the pinned critical pointer and its copy cases (stage J)

- `GetStringCritical` normally hands native code a pointer into `chValue` itself. When `chValue` is present, or was just filled, it pins the array and returns its base with `*isCopy = JNI_FALSE` (`jni.cpp:2874-2883`), for every coder and for M3 storage alike.
- Otherwise it returns a C-heap copy with `*isCopy = JNI_TRUE`, made by `copy_chars`, which inflates Latin-1 bytes or walks the M3 owners of M3 storage and never reads `chValue` (`jni.cpp:2884-2894`, `javaClasses.cpp:539-568`). That happens when `chValue` is still absent after the fill attempt:
  - when the thread already holds the GC locker (`thread->in_critical()`, `jni.cpp:2868`; `javaThread.hpp:838`), because an allocation there could wait for a GC that this thread blocks. Serial, Parallel, G1 and non-generational ZGC pin through the GC locker. Shenandoah and generational ZGC pin without it, so under them a nested call fills and pins as well;
  - when the fill returns with an exception pending, which in practice means that the allocation of the array failed; any pending exception is cleared (`jni.cpp:2870-2872`), because JDK 21 never throws here;
  - for a String allocated but never constructed (`javaClasses.cpp:322-325`).

  It also copies when a present `chValue` does not hold the String's length (`m3_const_chars`, `jni.cpp:2181-2186`). If the C heap is exhausted, the copy path returns null (`jni.cpp:2886-2888`).
- `ReleaseStringCritical` computes the pinned array from the address it handed out and never re-reads `chValue`, because deduplication may have swapped it in the meantime. It unpins a heap address or frees a native copy (`jni.cpp:2900-2915`).
- `GetStringChars` and `GetStringRegion` always copy, and never fill `chValue` (`jni.cpp:2188-2198`, `:2210-2233`, `:2794-2804`):
  - when `chValue` is present, they copy out of it without inflating;
  - when it is absent, they copy through `copy_chars`, which inflates Latin-1 bytes or walks the M3 owners of M3 storage.

  For a String allocated but never constructed, `GetStringChars` returns null, as in JDK 21 (`jni.cpp:2215-2216`).
- The UTF functions `GetStringUTFLength`, `GetStringUTFChars` and `GetStringUTFRegion` never read `chValue` (`jni.cpp:2265-2292`, `:2809-2830`). For a flat String they read `value`. For an M3-backed String they convert by walking the owners through `copy_chars` (`javaClasses.cpp:578-602`, `:826-830`, `:871-875`); its UTF-8 length comes from a precomputed value when one exists, and otherwise from the same walk (`javaClasses.cpp:732-751`).
- Native code must treat the critical pointer as `const jchar*` and must not write through it, because the array may be shared with other Strings.

### Java callers receive only copies

`chValue` is private to `String`. Only the private `constChars()` returns it (`String.java:14413-14423`), and only to `toCharArray()` and `getChars`, which hand out copies:

- `toCharArray()` returns `constChars().clone()` (`String.java:13820`).
- `getChars` copies out of `chValue` with `System.arraycopy` (`String.java:1832-1835`).
- A partial `getChars` copies from `chValue` when it is present. Otherwise it inflates `value` directly and does not fill `chValue` (`String.java:1837-1841`).

No public or package-private `String` method returns the array. As for any private field, deep reflection with `--add-opens java.base/java.lang` or `Unsafe` can bypass this; such access is outside the String contract.

### CDS (stage J0)

A `chValue` filled at dump time is archived with its String, so `ArchiveHeapWriter::is_string_too_large_to_archive` checks its size as well (`archiveHeapWriter.cpp:101-116`). The same check refuses every M3-backed String (`archiveHeapWriter.cpp:102-106`).

### Statements above that this record refines

- Decision 47: "Neither array is ever written again. `chValue` never leaves `String`." The contents of both arrays never change, but deduplication may swap either reference for an equal array (for `value` this is stock JDK 21 behaviour), and `GetStringCritical` normally hands native code a pinned pointer to `chValue`.
- Decision 51: "It is never written again and never handed to a caller." The same refinement applies.
- Decision 51: "`java_lang_String::fill_char_value` and the offset stay for the JNI string accessors (stage J)." This is delivered: `GetStringCritical` is the only caller of `fill_char_value`.
- Decision 50: "The const char fill and a partial `getChars` inflate `value` instead of walking the owners." This holds for Java. The VM fill walks the M3 owners of an M3-backed String. So do `GetStringChars` and `GetStringRegion` whenever `chValue` is absent, the `GetStringCritical` copy path, and the JNI UTF functions, which never read `chValue`.
- Next stages, item 1: "Still owed: `JNI GetStringChars`/`GetStringCritical` read `chValue` without inflating; the critical path pins it." Stage J delivers this for a String whose `chValue` is present. `GetStringCritical` first fills an absent `chValue`, outside the copy cases. `GetStringChars` and `GetStringRegion` never fill it; without it they still inflate `value` or walk the owners.
- Next stages, item 2: the string-deduplication half, sharing `chValue` between equal flat Strings, is delivered by stage I for the Strings that deduplication processes, within the limits listed above. This record makes no claim about the M3-pool half.

### Open

- The Javadoc of `String.value` (`String.java:148-157`) still describes the eager fill of decision 47: "Both arrays are filled when the String is made ... and neither is ever written again." The Javadoc of `String.chValue` (`String.java:165-174`) still says it is "written once ... and never again" and "never handed to a caller", without the deduplication swap or the JNI critical pointer. Both are to be corrected in a separate change to `String.java`, after open #3564 and the pending reseal of `String.java`. This amendment changes no code.
- Two HotSpot comments still call the `value` of an M3-backed String an empty sentinel (`stringDedupTable.cpp:678-679`, `archiveHeapWriter.cpp:103-104`). The design retired that sentinel; see decision 47 and #3258. Their code is unaffected.
- As #3293 states, only CI on an M3JDK build proves the stage J and I behaviour at runtime.
