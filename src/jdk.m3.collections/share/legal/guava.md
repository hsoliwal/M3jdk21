## Guava 33.4.8

### Origin

The Java sources under `providers/classes/jdk/m3/collections/guava` of the module `jdk.m3.collections` are derived
from Guava (https://github.com/google/guava), release 33.4.8, as carried and changed in the fork
https://github.com/hsoliwal/guava at commit `a26ada9e9503a5fdf1eff4d95c641fba68ce6560`: all main sources of the
`guava` artifact (JRE flavour) and of `failureaccess`. Guava is licensed under the Apache License, Version 2.0.
Copyright (C) The Guava Authors.

### Changes made by Synexia (2026-11-16)

The changes were mechanical. The tool that made them, its parameters and its proof are in the com.synexia recipe crate
`inverse-package-relocation-20261116` (`inline_provider.py`, `INLINE_GUAVA.md`):

- the packages `com.google.common` and `com.google.thirdparty` are named `jdk.m3.collections.guava` and
  `jdk.m3.collections.guava.thirdparty`;
- 2026-12-18: the system property `guava.concurrent.generate_cancellation_cause` relocated as well,
  to `jdk.m3.collections.guava.concurrent.generate_cancellation_cause`: the original name turns on
  the cancellation causes of an application's own Guava;
- the annotations of JSpecify (4,483 uses, 451 imports), of Error Prone and of J2ObjC (1,493 uses, 470 imports) were
  removed. They are nullness declarations and hints for tools; no instruction depends on them. A program that reads
  them by reflection finds none;
- `@SuppressWarnings` was added to 119 top-level types and extended on one for the lint categories the JDK build
  reports as errors, and 13 documentation comments were corrected for doclint (10 links to types outside the module
  became code text, 3 heading levels).

Compiled before and after these changes, every one of the 1,921 classes has the same members and the same
instructions (the 2026-12-18 property name apart, which changes one string constant). The 15 `package-info`
classes of the original are not generated any more: they existed only to carry a nullness annotation.

### Later changes made by Synexia (2026-11-17)

The module shares one equality strategy among its collection providers, Eclipse Collections'
`HashingStrategy` (owner's decision, 2026-11-17). Added by hand, and marked in the file by a line
"Modified 2026 by Synexia contributors":

- `base.Equivalence`: the public methods `asHashingStrategy()` (this equivalence as a
  `HashingStrategy`) and `static fromHashingStrategy(HashingStrategy)` (a strategy as an
  equivalence); converting twice gives back the original object;
- `base.EquivalenceStrategies`: a new package-private class holding the two adapters (Apache
  License, Version 2.0, Synexia).

In this adapter change, nothing else in `Equivalence` changed; the classes of the provider were
otherwise as compiled from the library, apart from the changes in the sections below. The following
separate addition extends that baseline.

### Paired Java callbacks added by Synexia (2026-11-17)

`base.Equivalence` additionally exposes `static fromFunctions(BiPredicate, ToIntFunction)`.
It creates a fresh equivalence backed by the supplied equality and hash callbacks. The private
`CallbackEquivalence` adapter retains the existing reference and null rules and does not
implement `Serializable`. Existing members, including the two conversions above, are unchanged.
The source retains its original copyright and license and records this additional modification.

### LinkedHashMultimap on two arrays by Synexia (2026-11-17)

`collect.LinkedHashMultimap` stores its values in arrays shared by the multimap, one slot per value and one array
per field (key, value, hash, bucket link, four order links and a stamp), instead of one `ValueEntry` object each. Its
public and package-private members, its iteration orders and its serialized form are unchanged. The arrays grow
by two slots or a quarter (`create(Multimap)` reserves the copied size at once), keep their capacity until the
multimap empties, and hold at most 2,147,483,639 values (`put` then throws `IllegalStateException`). While an iteration of `entries()`, `values()` or `keys()` (also through their
spliterators and streams) is suspended, or while a `forEach` callback runs, changes made other than through it are
seen this way: the entry it returns next is returned even if it was removed meanwhile (as before); if that entry
was removed, the entries removed after it are skipped (upstream returned them); emptying the multimap, even
briefly, ends the iteration; and if the entry it would return next was removed and its slot taken by a new entry,
it throws `ConcurrentModificationException` instead of returning it. `entries()` returns
`AbstractMap.SimpleImmutableEntry` objects instead of the class's former `ValueEntry` objects. The source retains
its original copyright and license and records this modification.

### Later changes recorded on 2026-12-19

These changes came in later commits and were not recorded here at the time. Each changed file carries a
line "Modified 2026 by Synexia contributors" that says what changed.

- `fdacf83245c` (2026-11-17), `collect.ImmutableRangeSet`: `asSet().indexOf` finds the range by a
  binary search over prefix offsets.
- `25835a9ed18` (2026-11-17), `graph.DirectedGraphConnections`: the connections of a stable-order
  graph sit in a slot lane with `EMPTY` tombstones instead of an `ArrayList`.
- `cdfbc8df021` (2026-11-17), `escape.CharEscaper`, `escape.UnicodeEscaper` and `escape.Platform`:
  the destination buffer grows geometrically, through new helpers in `Platform`.
- `eab283d20db` (2026-11-18), `util.concurrent.CollectionFuture`: the collected values sit in an
  `Object[]` with `EMPTY` slots instead of a list of `Present` wrappers.
- The files of `b76bf743c56` (`base.Equivalence`, section "Paired Java callbacks") and of
  `7c98b948b7e` (`util.concurrent.AbstractFutureState`, the 2026-12-18 property) now carry such a
  line as well.

### License

```
                                 Apache License
                           Version 2.0, January 2004
                        http://www.apache.org/licenses/

   TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

   1. Definitions.

      "License" shall mean the terms and conditions for use, reproduction,
      and distribution as defined by Sections 1 through 9 of this document.

      "Licensor" shall mean the copyright owner or entity authorized by
      the copyright owner that is granting the License.

      "Legal Entity" shall mean the union of the acting entity and all
      other entities that control, are controlled by, or are under common
      control with that entity. For the purposes of this definition,
      "control" means (i) the power, direct or indirect, to cause the
      direction or management of such entity, whether by contract or
      otherwise, or (ii) ownership of fifty percent (50%) or more of the
      outstanding shares, or (iii) beneficial ownership of such entity.

      "You" (or "Your") shall mean an individual or Legal Entity
      exercising permissions granted by this License.

      "Source" form shall mean the preferred form for making modifications,
      including but not limited to software source code, documentation
      source, and configuration files.

      "Object" form shall mean any form resulting from mechanical
      transformation or translation of a Source form, including but
      not limited to compiled object code, generated documentation,
      and conversions to other media types.

      "Work" shall mean the work of authorship, whether in Source or
      Object form, made available under the License, as indicated by a
      copyright notice that is included in or attached to the work
      (an example is provided in the Appendix below).

      "Derivative Works" shall mean any work, whether in Source or Object
      form, that is based on (or derived from) the Work and for which the
      editorial revisions, annotations, elaborations, or other modifications
      represent, as a whole, an original work of authorship. For the purposes
      of this License, Derivative Works shall not include works that remain
      separable from, or merely link (or bind by name) to the interfaces of,
      the Work and Derivative Works thereof.

      "Contribution" shall mean any work of authorship, including
      the original version of the Work and any modifications or additions
      to that Work or Derivative Works thereof, that is intentionally
      submitted to Licensor for inclusion in the Work by the copyright owner
      or by an individual or Legal Entity authorized to submit on behalf of
      the copyright owner. For the purposes of this definition, "submitted"
      means any form of electronic, verbal, or written communication sent
      to the Licensor or its representatives, including but not limited to
      communication on electronic mailing lists, source code control systems,
      and issue tracking systems that are managed by, or on behalf of, the
      Licensor for the purpose of discussing and improving the Work, but
      excluding communication that is conspicuously marked or otherwise
      designated in writing by the copyright owner as "Not a Contribution."

      "Contributor" shall mean Licensor and any individual or Legal Entity
      on behalf of whom a Contribution has been received by Licensor and
      subsequently incorporated within the Work.

   2. Grant of Copyright License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      copyright license to reproduce, prepare Derivative Works of,
      publicly display, publicly perform, sublicense, and distribute the
      Work and such Derivative Works in Source or Object form.

   3. Grant of Patent License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      (except as stated in this section) patent license to make, have made,
      use, offer to sell, sell, import, and otherwise transfer the Work,
      where such license applies only to those patent claims licensable
      by such Contributor that are necessarily infringed by their
      Contribution(s) alone or by combination of their Contribution(s)
      with the Work to which such Contribution(s) was submitted. If You
      institute patent litigation against any entity (including a
      cross-claim or counterclaim in a lawsuit) alleging that the Work
      or a Contribution incorporated within the Work constitutes direct
      or contributory patent infringement, then any patent licenses
      granted to You under this License for that Work shall terminate
      as of the date such litigation is filed.

   4. Redistribution. You may reproduce and distribute copies of the
      Work or Derivative Works thereof in any medium, with or without
      modifications, and in Source or Object form, provided that You
      meet the following conditions:

      (a) You must give any other recipients of the Work or
          Derivative Works a copy of this License; and

      (b) You must cause any modified files to carry prominent notices
          stating that You changed the files; and

      (c) You must retain, in the Source form of any Derivative Works
          that You distribute, all copyright, patent, trademark, and
          attribution notices from the Source form of the Work,
          excluding those notices that do not pertain to any part of
          the Derivative Works; and

      (d) If the Work includes a "NOTICE" text file as part of its
          distribution, then any Derivative Works that You distribute must
          include a readable copy of the attribution notices contained
          within such NOTICE file, excluding those notices that do not
          pertain to any part of the Derivative Works, in at least one
          of the following places: within a NOTICE text file distributed
          as part of the Derivative Works; within the Source form or
          documentation, if provided along with the Derivative Works; or,
          within a display generated by the Derivative Works, if and
          wherever such third-party notices normally appear. The contents
          of the NOTICE file are for informational purposes only and
          do not modify the License. You may add Your own attribution
          notices within Derivative Works that You distribute, alongside
          or as an addendum to the NOTICE text from the Work, provided
          that such additional attribution notices cannot be construed
          as modifying the License.

      You may add Your own copyright statement to Your modifications and
      may provide additional or different license terms and conditions
      for use, reproduction, or distribution of Your modifications, or
      for any such Derivative Works as a whole, provided Your use,
      reproduction, and distribution of the Work otherwise complies with
      the conditions stated in this License.

   5. Submission of Contributions. Unless You explicitly state otherwise,
      any Contribution intentionally submitted for inclusion in the Work
      by You to the Licensor shall be under the terms and conditions of
      this License, without any additional terms or conditions.
      Notwithstanding the above, nothing herein shall supersede or modify
      the terms of any separate license agreement you may have executed
      with Licensor regarding such Contributions.

   6. Trademarks. This License does not grant permission to use the trade
      names, trademarks, service marks, or product names of the Licensor,
      except as required for reasonable and customary use in describing the
      origin of the Work and reproducing the content of the NOTICE file.

   7. Disclaimer of Warranty. Unless required by applicable law or
      agreed to in writing, Licensor provides the Work (and each
      Contributor provides its Contributions) on an "AS IS" BASIS,
      WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or
      implied, including, without limitation, any warranties or conditions
      of TITLE, NON-INFRINGEMENT, MERCHANTABILITY, or FITNESS FOR A
      PARTICULAR PURPOSE. You are solely responsible for determining the
      appropriateness of using or redistributing the Work and assume any
      risks associated with Your exercise of permissions under this License.

   8. Limitation of Liability. In no event and under no legal theory,
      whether in tort (including negligence), contract, or otherwise,
      unless required by applicable law (such as deliberate and grossly
      negligent acts) or agreed to in writing, shall any Contributor be
      liable to You for damages, including any direct, indirect, special,
      incidental, or consequential damages of any character arising as a
      result of this License or out of the use or inability to use the
      Work (including but not limited to damages for loss of goodwill,
      work stoppage, computer failure or malfunction, or any and all
      other commercial damages or losses), even if such Contributor
      has been advised of the possibility of such damages.

   9. Accepting Warranty or Additional Liability. While redistributing
      the Work or Derivative Works thereof, You may choose to offer,
      and charge a fee for, acceptance of support, warranty, indemnity,
      or other liability obligations and/or rights consistent with this
      License. However, in accepting such obligations, You may act only
      on Your own behalf and on Your sole responsibility, not on behalf
      of any other Contributor, and only if You agree to indemnify,
      defend, and hold each Contributor harmless for any liability
      incurred by, or claims asserted against, such Contributor by reason
      of your accepting any such warranty or additional liability.

   END OF TERMS AND CONDITIONS

   APPENDIX: How to apply the Apache License to your work.

      To apply the Apache License to your work, attach the following
      boilerplate notice, with the fields enclosed by brackets "[]"
      replaced with your own identifying information. (Don't include
      the brackets!) The text should be enclosed in the appropriate
      comment syntax for the file format. We also recommend that a
      file or class name and description of purpose be included on the
      same "printed page" as the copyright notice for easier
      identification within third-party archives.

   Copyright [yyyy] [name of copyright owner]

   Licensed under the Apache License, Version 2.0 (the "License");
   you may not use this file except in compliance with the License.
   You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

   Unless required by applicable law or agreed to in writing, software
   distributed under the License is distributed on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
   See the License for the specific language governing permissions and
   limitations under the License.
```
