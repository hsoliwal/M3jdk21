// Modified 2026 by Hitesh Soliwal and Synexia contributors: native calls keep their objects
// reachable until they return (reachabilityFence).
package jdk.m3.graphics;

import jdk.m3.graphics.impl.*;
import jdk.m3.graphics.*;

public class M3ShadowUtils {
    static { M3Library.staticLoad(); }
    /**
     * Draw an offset spot shadow and outlining ambient shadow for the given path using a disc
     * light. The shadow may be cached, depending on the path type and canvas matrix. If the
     * matrix is perspective or the path is volatile, it will not be cached.
     *
     * @param canvas               The canvas on which to draw the shadows.
     * @param path                 The occluder used to generate the shadows.
     * @param zPlaneParams         Values for the plane function which returns the Z offset of the
     *                             occluder from the canvas based on local x and y values (the current matrix is not applied).
     * @param lightPos             The 3D position of the light relative to the canvas plane. This is
     *                             independent of the canvas's current matrix.
     * @param lightRadius          The radius of the disc light.
     * @param ambientColor         The color of the ambient shadow.
     * @param spotColor            The color of the spot shadow.
     * @param flags                See {@link M3ShadowUtilsFlag}
     */
    public static void drawShadow(M3Canvas canvas,
                                  M3Path path,
                                  M3Point3 zPlaneParams,
                                  M3Point3 lightPos,
                                  float lightRadius,
                                  int ambientColor,
                                  int spotColor,
                                  M3ShadowUtilsFlag... flags)
    {
        M3Stats.onNativeCall();
        _nDrawShadow(M3Native.getPtr(canvas), M3Native.getPtr(path), zPlaneParams._x, zPlaneParams._y, zPlaneParams._z, lightPos._x, lightPos._y, lightPos._z, lightRadius, ambientColor, spotColor, M3ShadowUtilsFlag._collect(flags));
        M3ReferenceUtil.reachabilityFence(canvas);
        M3ReferenceUtil.reachabilityFence(path);
    }

    /**
     * Helper routine to compute ambient color value for one-pass tonal alpha.
     *
     * @param ambientColor   Original ambient color
     * @param spotColor      Original spot color
     * @return               Modified ambient color
     */
    public static int computeTonalAmbientColor(int ambientColor, int spotColor) {
        return computeTonalColor(ambientColor, spotColor)[0];
    }

    /**
     * Helper routine to compute spot color value for one-pass tonal alpha.
     *
     * @param ambientColor   Original ambient color
     * @param spotColor      Original spot color
     * @return               Modified spot color
     */
    public static int computeTonalSpotColor(int ambientColor, int spotColor) {
        return computeTonalColor(ambientColor, spotColor)[1];
    }

    public static int[] computeTonalColor(int ambientColor, int spotColor) {
        return _nComputeTonalColor(ambientColor, spotColor);
    }

    public static native void _nDrawShadow(long canvasPtr, long pathPtr, float zPlaneX, float zPlaneY, float zPlaneZ,
        float lightPosX, float lightPosY, float lightPosZ, float lightRadius, int ambientColor, int spotColor, int flags);
    public static native int[] _nComputeTonalColor(int ambientColor, int spotColor);
}
