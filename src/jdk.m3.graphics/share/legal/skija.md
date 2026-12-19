## HumbleUI Skija 0.143.18 and HumbleUI Types 0.2.0

### Origin

The Java and native binding sources of the module `jdk.m3.graphics` are derived from:

- HumbleUI Skija 0.143.18 (https://github.com/HumbleUI/Skija), `shared/java`: 217 types. Three of them,
  `impl.Cleanable`, `impl.ReferenceUtil` and `impl.ResourceFinder`, come from `shared/java9`: they are the
  `META-INF/versions/9` classes of the Multi-Release `skija-shared` jar, the ones a Java 9 or later runtime loads.
- HumbleUI Types 0.2.0 (https://github.com/HumbleUI/Types), sources of `io.github.humbleui:types:0.2.0`: 7 types.

The native bindings come from `platform/cc` in HumbleUI Skija commit
`44c99d7a92fe68a29b3233f8ca55b0d29d8f6f68`, the same 0.143.18 revision as the Java sources.
They are compiled into this module's `m3graphics` native library. The module does not require a Skija JVM library.

Both are licensed under the Apache License, Version 2.0.

### Changes made by Synexia (2026-10-31)

The Java sources were transformed as follows:

- Lombok annotations were expanded with `lombok.jar delombok` 1.18.48, then the generated markers were removed. One helper
  class was added, `jdk.m3.graphics.impl.M3SneakyThrow`.
- The JetBrains documentation annotations were removed: `@ApiStatus`, `@NotNull`, `@Nullable` and `@Contract`.
- Packages were renamed: `io.github.humbleui.skija[.x]` and `io.github.humbleui.types` became `jdk.m3.graphics[.x]`, and
  `io.github.humbleui.skija.impl` became `jdk.m3.graphics.impl`.
- Every type `T` was renamed `M3T`. The one string literal that names a class file, `"Library.class"` in
  `M3Library`, became `"M3Library.class"`. The references of the Javadoc tags (`{@link}`, `{@linkplain}`,
  `{@value}`, `@see`, `@throws`) follow the same rename (2026-11-01); their labels and the prose are the donor's.
- Line ends became LF, and trailing blanks were removed.

The public API is otherwise the donor's, member for member: the javap surface is equal after the rename.

### Native integration changes (2026-11-15)

- JNI exports and native class and method descriptors use the existing `jdk.m3.graphics` names.
- Native declarations follow the unchanged Java signatures emitted by `javac -h`.
- The retained typeface factories use the platform font manager. The retained bitmap volatility hint is
  maintained as per-bitmap advisory state, including copy, subset, swap, reset and destruction behavior.
- The legacy four default typefaces retain their identities and normal-width selection. Paragraph line
  limits retain the full Java `long` result and the unlimited sentinel instead of an intermediate `int` cast.
- Unsupported platform backends report `UnsupportedOperationException`; their supported-platform
  implementations retain the original Skia guards.
- Native loading uses the module's installed library, retains the legacy loader properties and explicit
  legacy filename support, and resets loader state if initialization fails. Since `d42563c00a6`
  (2026-12-18) a missing installed library is an `UnsatisfiedLinkError`: the loader no longer falls back
  to `System.loadLibrary`, it searches the library path only with `loadFromLibraryPath=true`, and
  `loadFromLibraryPath=false` has no effect any more.
- The two-argument text-blob intercept method delegates to the paint-optional overload.

### Temporary file of an extraction by Synexia (2026-12-19)

`impl.M3Library._extract` copies a resource that is not a file into a temporary file in the given
directory and then moves it to its name there. When the copy or the move fails, the temporary file
is now deleted and the same exception is thrown as before, with a failure of that delete added as
suppressed; before, the temporary file stayed in the directory. A successful extraction and the
reuse of a file extracted before are unchanged. The source records this modification above its
package line. The test is test/jdk/jdk/m3/graphics/ExtractFailureLeavesNoTemporaryFile.java.

### Later changes recorded on 2026-12-19

These changes came in later commits and were not recorded here at the time. Each changed Java file
now carries a line "Modified 2026 by Hitesh Soliwal and Synexia contributors" above its package line
that says what changed.

- `ac69bf678cf` (2026-11-15): the changes to `M3TextBlob` and `impl.M3Library` of "Native integration
  changes" above; the two files now carry such a line as well.
- `d7feecfa2eb` (2026-12-17): `M3Bitmap.getPixelRefOrigin` reads x from the high and y from the low
  half of the native result; `M3Data.getBytes(long, long)` checks the range against the size and
  passes the length as an `int`; `M3StreamAsset.read` and `peek` check the size against the length
  of the buffer. The commit also changed 35 native binding sources under `share/native/libm3graphics`
  (array, string and callback faults); they are not listed here one by one.
- `69d4a96656c` (2026-12-17): `impl.M3Library` marks the library loaded only after `_nAfterLoad`. The
  static initializers of `M3Canvas`, `M3Drawable`, `M3FontMgr`, `M3Image`, `M3PaintFilterCanvas`,
  `M3Path`, `skottie.M3Logger` and of six classes of `shaper` (`M3FontMgrRunIterator`,
  `M3HbIcuScriptRunIterator`, `M3IcuBidiRunIterator`, `M3ManagedRunIterator`,
  `M3TextBlobBuilderRunHandler`, `M3TextLineRunHandler`) no longer load the native library; the
  constructors and factories of `M3Drawable`, `M3Image`, `M3Path` and `skottie.M3Logger`,
  `M3FontMgr.useSystemRenderingParams` and the holder of the default font manager load it before
  their native call.
- `175569fc221` (2026-12-17): native calls keep their Java objects reachable until they return
  (`reachabilityFence`), in `M3Bitmap`, `M3Blender`, `M3BreakIterator`, `M3Canvas`, `M3Codec`,
  `M3DirectContext`, `M3Document`, `M3Drawable`, `M3Font`, `M3ManagedString`, `M3Paint`,
  `M3PaintFilterCanvas`, `M3Path`, `M3PathBuilder`, `M3PathMeasure`, `M3Picture`, `M3PixelRef`,
  `M3RuntimeEffect`, `M3RuntimeEffectBuilder`, `M3ShadowUtils`, `M3Surface`, `M3TextBlobBuilder`,
  the seven classes of `paragraph` (`M3FontCollection`, `M3Paragraph`, `M3ParagraphBuilder`,
  `M3ParagraphStyle`, `M3StrutStyle`, `M3TextStyle`, `M3TypefaceFontProvider`),
  `resources.M3CachingResourceProvider`, `resources.M3DataURIResourceProviderProxy`,
  `shaper.M3Shaper`, `skottie.M3Animation`, `skottie.M3AnimationBuilder`, `skottie.M3Logger`,
  `sksg.M3InvalidationController`, `svg.M3SVGCanvas` and `svg.M3SVGDOM`.
- `d42563c00a6` (2026-12-18): `impl.M3Library.load` no longer falls back to `System.loadLibrary` (see
  "Native integration changes" above).
- `156188aeb21` (2026-12-18): `M3Codec.isAnimated` returns `null` for an unknown answer instead of
  throwing.

### Skia legacy compatibility attribution

The retained bitmap hint semantics follow Skia `chrome/m75`, `src/core/SkBitmap.cpp`
(Git blob `33fe19dc5f127c1c8e5753684075cace5f0e1ca7`). The retained default-typeface selection
and lifetime behavior derive from Skia `chrome/m93`, `src/core/SkTypeface.cpp`
(Git blob `4df93d9f2fe560a0074dfae9554fa7e1eb8692cb`). These portions retain Skia's BSD license:

```
Copyright 2008, 2011 The Android Open Source Project
Copyright (c) 2011 Google Inc. All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are
met:

  * Redistributions of source code must retain the above copyright
    notice, this list of conditions and the following disclaimer.

  * Redistributions in binary form must reproduce the above copyright
    notice, this list of conditions and the following disclaimer in
    the documentation and/or other materials provided with the
    distribution.

  * Neither the name of the copyright holder nor the names of its
    contributors may be used to endorse or promote products derived
    from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
"AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

### Skija NOTICE file

```
Skija: Java bindings for Skia

Copyright 2020-2021 JetBrains s.r.o., 2021 Nikita Prokopov and contributors
This product includes software developed at JetBrains (http://www.jetbrains.com).
```

### Apache License 2.0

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
      the brackets!)  The text should be enclosed in the appropriate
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
