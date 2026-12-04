# M3JDK21 Swing JNI receiver — exact preimage admission (2026-12-01)

**Status: read-only admission candidate. No generated product source has been copied, built, merged or promoted by this change.**

The existing canonical Maven/OpenRewrite transformation is owned by private Synexia:
`com.synexia.m3jdk.AstBuildReverse20261017`, dataset
`swing-image-layers-jni-20261118`, originally pinned to
`hsoliwal/M3jdk21@d4b5fc03cce020ecc9695dbaeeb9a08145eec29f`.
Its seven destination preimages consist of one existing native-build owner
and six currently absent Java, native-C and regression files. This PR adds a
**source-only verifier** to M3JDK21; it does **not** perform the transformation.

## Actual GitHub inspection

At `hsoliwal/M3jdk21/master@ba639bf560aeed2096bad28146d86bbcd2f2ee57`,
`make/modules/java.desktop/Lib.gmk` Git blob was
`be1ac3f1fb8a203a8134531ba9539d2060b58d9f` and its full-file SHA-256 was
`d1239537885456905ce53f1f00213831d716914deaf3929ea88d9d572a6f88ec`.
That **matches the canonical Synexia preimage**: the old pinned reference
`d4b5fc03...` resolves to the *same* exact Git blob and SHA-256. There is no
build-owner drift at this receiving head.

The following six exact receiver paths were absent when checked through the
GitHub connector:

- `src/java.desktop/share/classes/javax/swing/JImageLayers.java`
- `src/java.desktop/share/classes/sun/swing/M3ImageComposite.java`
- `src/java.desktop/share/native/libm3widget/M3ImageComposite.c`
- `test/jdk/javax/swing/JImageLayers/ImageLayersHeadfulTest.java`
- `test/jdk/javax/swing/JImageLayers/ImageLayersTest.java`
- `test/jdk/javax/swing/JImageLayers/LayerDamageTest.java`

**Result:** all seven *source preimages* admit the existing source-sealed
recipe at the inspected master commit. This says nothing about generated
postimages, semantics, JNI availability or installed-image correctness.

## Executed local verifier tests

`python3 -m unittest discover -s .github/scripts -p 'test_m3_swing_jni_receiver_preflight.py' -v`

**Eight tests passed** in an isolated temporary directory: seven exact valid
preimages, changed build-owner refusal, occupied Java owner refusal, occupied
C17 owner refusal, three occupied test targets refusal, dangling target
symlink refusal, build-owner symlink refusal and missing build-owner refusal.
The verifier never reads a donor implementation or writes a product file.
The expected SHA cannot be overridden through its CLI; the fixture-only
helper accepts a test digest to exercise negative cases without shipping a
second transformation framework.

CI workflow `.github/workflows/m3-swing-jni-receiver-preimage-20261201.yml`
reruns the eight tests against a real M3JDK21 checkout and archives a JSON
receipt outside the source tree. The receipt explicitly records:
`canonical_maven_openrewrite=NOT_RUN`, `source_built_java_desktop=NOT_RUN`,
`jni_jtreg=NOT_RUN`. CI PASS means only exact preimage admission.

## Additional gates required for receiver promotion

1. Run the **original** Synexia Maven/OpenRewrite recipe and inspect actual
   `Recipe.run` / `Result.getAfter`, exact seven postimages, a second-pass fixed
   point and preimage-drift refusal; never manually patch receiving outputs.
2. Build a complete M3JDK21 `java.desktop` image using the generated native
   `libm3widget` build hook and run Java 21 / C17 JNI with `-Xcheck:jni`.
3. Run the actual installed JDK's jtreg (including AWT Robot), differential
   Java versus C17 pixel cases, old serialized wire and API contracts, and
   memory-pressure/overscan tests under SerialGC, G1GC and ZGC.
4. Qualify Windows and macOS peers, HiDPI, accessibility, render-thread/EDT
   safety, and release-level paint/heap/energy benchmarks before product merge.

SWT/Nebula donor functionality remains behavioral inspiration only; this
validation adds no EPL text, JNI library or mandatory native runtime to
M3JDK21. Preserve append-only `develop` on Synexia and attribution/licensing.
