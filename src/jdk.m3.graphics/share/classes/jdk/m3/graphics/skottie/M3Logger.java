// Modified 2026 by Hitesh Soliwal and Synexia contributors: the constructor, not the class
// initializer, loads the native library; native calls keep their objects reachable.
package jdk.m3.graphics.skottie;

import jdk.m3.graphics.*;
import jdk.m3.graphics.impl.*;

/**
 * <p>A Logger subclass can be used to receive
 * {@link jdk.m3.graphics.skottie.M3AnimationBuilder} parsing errors and warnings.</p>
 */
public abstract class M3Logger extends M3RefCnt {

    public M3Logger() {
        super(make());
        M3Stats.onNativeCall();
        M3Stats.onNativeCall();
        _nInit(_ptr);
        M3ReferenceUtil.reachabilityFence(this);
    }

    private static long make() {
        M3Library.staticLoad();
        return _nMake();
    }

    public abstract void log(M3LogLevel level, String message, String json);

    public static native long _nMake();
    public        native void _nInit(long ptr);
}