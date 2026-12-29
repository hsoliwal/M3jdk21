// Modified 2026 by Hitesh Soliwal and Synexia contributors: native calls keep their objects
// reachable until they return (reachabilityFence).
package jdk.m3.graphics.resources;

import jdk.m3.graphics.*;
import jdk.m3.graphics.impl.*;

public class M3DataURIResourceProviderProxy extends M3ResourceProvider {
    static { M3Library.staticLoad(); }

    public M3DataURIResourceProviderProxy(long ptr) {
        super(ptr);
    }

    public static M3DataURIResourceProviderProxy make(M3ResourceProvider resourceProvider) {
        return make(resourceProvider, false);
    }

    public static M3DataURIResourceProviderProxy make(M3ResourceProvider resourceProvider, boolean predecode) {
        assert resourceProvider != null : "Can’t DataURIResourceProviderProxy::make with resourceProvider == null";
        try {
            M3Stats.onNativeCall();
            return new M3DataURIResourceProviderProxy(
                    _nMake(M3Native.getPtr(resourceProvider), predecode));
        } finally {
            M3ReferenceUtil.reachabilityFence(resourceProvider);
        }
    }

    public static native long _nMake(long resourceProviderPtr, boolean predecode);
}