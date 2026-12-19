/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and contributors
 */

/*
 * @test
 * @summary The classes that the native library looks up while it is loaded do not load it from
 *          their static initializer, where another thread could block the loading thread; their
 *          constructors and static methods load it
 * @modules jdk.m3.graphics
 * @run main/othervm -Dm3.graphics.library.path=missing LibraryLoadTriggers
 */

import java.util.concurrent.Callable;

import jdk.m3.graphics.M3Canvas;
import jdk.m3.graphics.M3ColorAlphaType;
import jdk.m3.graphics.M3Drawable;
import jdk.m3.graphics.M3FontMgr;
import jdk.m3.graphics.M3Image;
import jdk.m3.graphics.M3ImageInfo;
import jdk.m3.graphics.M3Path;
import jdk.m3.graphics.M3PathDirection;
import jdk.m3.graphics.M3PathFillMode;
import jdk.m3.graphics.M3PathVerb;
import jdk.m3.graphics.M3Point;
import jdk.m3.graphics.M3RRect;
import jdk.m3.graphics.M3Rect;
import jdk.m3.graphics.impl.M3Library;
import jdk.m3.graphics.skottie.M3LogLevel;
import jdk.m3.graphics.skottie.M3Logger;

public class LibraryLoadTriggers {
    /** The classes named in the native code that M3Library._nAfterLoad runs. */
    private static final String LOOKED_UP = ""
            + "M3AnimationFrameInfo M3Color4f M3Drawable M3FontArguments M3FontFamilyName "
            + "M3FontFeature M3FontMetrics M3FontMgr M3FontPaletteOverride M3FontVariation "
            + "M3FontVariationAxis M3IPoint M3IRect M3Image M3ImageInfo M3ImageWithFilterResult "
            + "M3PaintFilterCanvas M3Path M3PathSegment M3Point M3RRect M3RSXform M3Rect "
            + "M3RuntimeEffectChildInfo M3RuntimeEffectUniformInfo M3SurfaceProps "
            + "M3TransferFunction impl.M3Native paragraph.M3DecorationStyle "
            + "paragraph.M3LineMetrics paragraph.M3Shadow paragraph.M3TextBox shaper.M3BidiRun "
            + "shaper.M3FontMgrRunIterator shaper.M3FontRun shaper.M3HbIcuScriptRunIterator "
            + "shaper.M3IcuBidiRunIterator shaper.M3LanguageRun shaper.M3RunHandler "
            + "shaper.M3RunInfo shaper.M3ScriptRun shaper.M3ShapingOptions "
            + "shaper.M3TextBlobBuilderRunHandler shaper.M3TextLineRunHandler "
            + "skottie.M3LogLevel skottie.M3Logger svg.M3SVGLength svg.M3SVGPreserveAspectRatio";

    private static int failures;

    public static void main(String[] args) {
        for (String name : LOOKED_UP.split(" ")) {
            initialize("jdk.m3.graphics." + name);
        }
        paths();
        images();
        loads("M3FontMgr.getDefault", M3FontMgr::getDefault);
        loads("M3FontMgr.useSystemRenderingParams", () -> {
            M3FontMgr.useSystemRenderingParams(true);
            return null;
        });
        loads("M3Drawable", () -> new M3Drawable() {
            @Override
            public void onDraw(M3Canvas canvas) {
            }

            @Override
            public M3Rect onGetBounds() {
                return null;
            }
        });
        loads("M3Logger", () -> new M3Logger() {
            @Override
            public void log(M3LogLevel level, String message, String json) {
            }
        });
        if (failures > 0) {
            throw new AssertionError(failures + " failures");
        }
    }

    /** The library is missing, so an initializer that loads it fails. */
    private static void initialize(String name) {
        try {
            Class.forName(name);
        } catch (ClassNotFoundException | LinkageError failure) {
            failures++;
            System.out.println("the initialization of " + name + " failed: " + failure);
        }
        if (M3Library._loaded) {
            throw new AssertionError("a library was loaded with " + name);
        }
    }

    private static void paths() {
        M3Point point = new M3Point(1, 2);
        M3Point[] points = {point, point};
        M3PathDirection direction = M3PathDirection.CLOCKWISE;
        M3PathFillMode winding = M3PathFillMode.WINDING;
        M3Rect rect = M3Rect.makeLTRB(0, 0, 1, 1);
        loads("new M3Path()", M3Path::new);
        loads("new M3Path(mode)", () -> new M3Path(winding));
        loads("makeRaw", () -> M3Path.makeRaw(points, new M3PathVerb[0], new float[0], winding));
        loads("makeRect", () -> M3Path.makeRect(rect));
        loads("makeOval", () -> M3Path.makeOval(rect));
        loads("makeCircle", () -> M3Path.makeCircle(0, 0, 1, direction));
        loads("makeRRect", () -> M3Path.makeRRect(M3RRect.makeLTRB(0, 0, 1, 1, 1)));
        loads("makePolygon", () -> M3Path.makePolygon(points, true));
        loads("makeLine", () -> M3Path.makeLine(point, point));
        loads("makeFromSVGString", () -> M3Path.makeFromSVGString("M0 0"));
        loads("makeFromBytes", () -> M3Path.makeFromBytes(new byte[4]));
        loads("isLineDegenerate", () -> M3Path.isLineDegenerate(point, point, true));
        loads("isQuadDegenerate", () -> M3Path.isQuadDegenerate(point, point, point, true));
        loads("isCubicDegenerate",
                () -> M3Path.isCubicDegenerate(point, point, point, point, true));
        loads("convertConicToQuads",
                () -> M3Path.convertConicToQuads(point, point, point, 1, 1));
    }

    private static void images() {
        M3ImageInfo info = M3ImageInfo.makeN32(1, 1, M3ColorAlphaType.OPAQUE);
        loads("makeRasterFromBytes", () -> M3Image.makeRasterFromBytes(info, new byte[4], 4));
        loads("makeDeferredFromEncodedBytes",
                () -> M3Image.makeDeferredFromEncodedBytes(new byte[4]));
    }

    /** Expects the failure of the load, not that of a native method without its library. */
    private static void loads(String what, Callable<?> call) {
        String outcome;
        try {
            outcome = "returned " + call.call();
        } catch (UnsatisfiedLinkError expected) {
            if (expected.getMessage().startsWith("Can't load library")) {
                return;
            }
            outcome = expected.toString();
        } catch (Exception | LinkageError unexpected) {
            outcome = unexpected.toString();
        }
        failures++;
        System.out.println(what + " did not load the library: " + outcome);
    }
}
