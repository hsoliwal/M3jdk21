// Modified 2026 by Hitesh Soliwal and Synexia contributors: native calls keep their objects
// reachable until they return (reachabilityFence).
package jdk.m3.graphics;

import jdk.m3.graphics.impl.*;

public class M3DirectContext extends M3RefCnt {
    static { M3Library.staticLoad(); }

    public static M3DirectContext makeGL() {
        M3Stats.onNativeCall();
        return new M3DirectContext(_nMakeGL());
    }

    public static M3DirectContext makeMetal(long devicePtr, long queuePtr) {
        M3Stats.onNativeCall();
        return new M3DirectContext(_nMakeMetal(devicePtr, queuePtr));
    }

    /**
     * <p>Creates Direct3D direct rendering context from D3D12 native objects.</p>
     * <p>For more information refer to skia GrDirectContext class.</p>
     *
     * @param adapterPtr    pointer to IDXGIAdapter1 object; must be not zero
     * @param devicePtr     pointer to ID3D12Device objetc, which is created with
     *                      provided adapter in adapterPtr; must be not zero
     * @param queuePtr      Pointer to ID3D12CommandQueue object, which
     *                      is created with provided device in devicePtr with
     *                      type D3D12_COMMAND_LIST_TYPE_DIRECT; must be not zero
     */
    public static M3DirectContext makeDirect3D(long adapterPtr, long devicePtr, long queuePtr) {
        M3Stats.onNativeCall();
        return new M3DirectContext(_nMakeDirect3D(adapterPtr, devicePtr, queuePtr));
    }

    /**
     * <p>Creates Vulkan direct rendering context from Vulkan native objects.</p>
     * <p>For more information refer to skia GrDirectContext class.</p>
     *
     * @param instancePtr       pointer to VkInstance; must be not zero
     * @param physicalDevicePtr pointer to VkPhysicalDevice; must be not zero
     * @param devicePtr         pointer to VkDevice; must be not zero
     * @param queuePtr          pointer to VkQueue; must be not zero
     * @param graphicsQueueIndex index of the graphics queue
     * @param instanceProcAddr  pointer to vkGetInstanceProcAddr function
     * @param getProcAddr       pointer to vkGetDeviceProcAddr function
     * @param apiVersion        Vulkan API version
     */
    public static M3DirectContext makeVulkan(long instancePtr, long physicalDevicePtr, long devicePtr, long queuePtr, int graphicsQueueIndex, long instanceProcAddr, long getProcAddr, int apiVersion) {
        M3Stats.onNativeCall();
        return new M3DirectContext(_nMakeVulkan(instancePtr, physicalDevicePtr, devicePtr, queuePtr, graphicsQueueIndex, instanceProcAddr, getProcAddr, apiVersion));
    }

    public M3DirectContext flush() {
        M3Stats.onNativeCall();
        _nFlush(_ptr);
        M3ReferenceUtil.reachabilityFence(this);
        return this;
    }

    /**
     * <p>Submit outstanding work to the gpu from all previously un-submitted flushes. The return
     * value of the submit will indicate whether or not the submission to the GPU was successful.</p>
     *
     * <p>If the call returns true, all previously passed in semaphores in flush calls will have been
     * submitted to the GPU and they can safely be waited on. The caller should wait on those
     * semaphores or perform some other global synchronization before deleting the semaphores.</p>
     *
     * <p>If it returns false, then those same semaphores will not have been submitted and we will not
     * try to submit them again. The caller is free to delete the semaphores at any time.</p>
     */
    public boolean submit() {
        try {
            M3Stats.onNativeCall();
            return _nSubmit(_ptr, false);
        } finally {
            M3ReferenceUtil.reachabilityFence(this);
        }
    }

    /**
     * <p>Submit outstanding work to the gpu from all previously un-submitted flushes. The return
     * value of the submit will indicate whether or not the submission to the GPU was successful.</p>
     *
     * <p>If the call returns true, all previously passed in semaphores in flush calls will have been
     * submitted to the GPU and they can safely be waited on. The caller should wait on those
     * semaphores or perform some other global synchronization before deleting the semaphores.</p>
     *
     * <p>If it returns false, then those same semaphores will not have been submitted and we will not
     * try to submit them again. The caller is free to delete the semaphores at any time.</p>
     *
     * @param syncCpu  If true, return once the gpu has finished with all submitted work.
     */
    public boolean submit(boolean syncCpu) {
        try {
            M3Stats.onNativeCall();
            return _nSubmit(_ptr, syncCpu);
        } finally {
            M3ReferenceUtil.reachabilityFence(this);
        }
    }

    /**
     * Call to ensure all drawing to the context has been flushed and submitted to the underlying 3D
     * API. This is equivalent to calling {@link #flush} followed by {@link #submit(boolean)}.
     */
    public M3DirectContext flushAndSubmit(boolean syncCpu) {
        M3Stats.onNativeCall();
        _nFlushAndSubmit(_ptr, syncCpu);
        M3ReferenceUtil.reachabilityFence(this);
        return this;
    }

    public M3DirectContext flush(M3Surface surface) {
        try {
            M3Stats.onNativeCall();
            _nFlushSurface(_ptr, M3Native.getPtr(surface));
            return this;
        } finally {
            M3ReferenceUtil.reachabilityFence(this);
            M3ReferenceUtil.reachabilityFence(surface);
        }
    }

    public M3DirectContext flushAndSubmit(M3Surface surface) {
        try {
            M3Stats.onNativeCall();
            _nFlushAndSubmitSurface(_ptr, M3Native.getPtr(surface), false);
            return this;
        } finally {
            M3ReferenceUtil.reachabilityFence(this);
            M3ReferenceUtil.reachabilityFence(surface);
        }
    }

    public M3DirectContext flushAndSubmit(M3Surface surface, boolean syncCpu) {
        try {
            M3Stats.onNativeCall();
            _nFlushAndSubmitSurface(_ptr, M3Native.getPtr(surface), syncCpu);
            return this;
        } finally {
            M3ReferenceUtil.reachabilityFence(this);
            M3ReferenceUtil.reachabilityFence(surface);
        }
    }

    public M3DirectContext resetAll() {
        return reset(M3BackendState.ALL);
    }

    public M3DirectContext resetGLAll() {
        return reset(M3BackendState.GL_ALL);
    }

    public M3DirectContext reset(M3BackendState... states) {
        M3Stats.onNativeCall();
        int flags = 0;
        for (M3BackendState state: states)
            flags |= state._value;
        _nReset(_ptr, flags);
        M3ReferenceUtil.reachabilityFence(this);
        return this;
    }

    /**
     * <p>Abandons all GPU resources and assumes the underlying backend 3D API context is no longer
     * usable. Call this if you have lost the associated GPU context, and thus internal texture,
     * buffer, etc. references/IDs are now invalid. Calling this ensures that the destructors of the
     * context and any of its created resource objects will not make backend 3D API calls. Content
     * rendered but not previously flushed may be lost. After this function is called all subsequent
     * calls on the context will fail or be no-ops.</p>
     *
     * <p>The typical use case for this function is that the underlying 3D context was lost and further
     * API calls may crash.</p>
     *
     * <p>For Vulkan, even if the device becomes lost, the VkQueue, VkDevice, or VkInstance used to
     * create the context must be kept alive even after abandoning the context. Those objects must
     * live for the lifetime of the context object itself. The reason for this is so that
     * we can continue to delete any outstanding GrBackendTextures/RenderTargets which must be
     * cleaned up even in a device lost state.</p>
     */
    public void abandon() {
        try {
            M3Stats.onNativeCall();
            _nAbandon(_ptr);
        } finally {
            M3ReferenceUtil.reachabilityFence(this);
        }
   }

    public M3DirectContext(long ptr) {
        super(ptr);
    }

    public static native long    _nMakeGL();
    public static native long    _nMakeMetal(long devicePtr, long queuePtr);
    public static native long    _nMakeDirect3D(long adapterPtr, long devicePtr, long queuePtr);
    public static native long    _nMakeVulkan(long instancePtr, long physicalDevicePtr, long devicePtr, long queuePtr, int graphicsQueueIndex, long instanceProcAddr, long getProcAddr, int apiVersion);
    public static native void    _nFlush(long ptr);
    public static native boolean _nSubmit(long ptr, boolean syncCpu);
    public static native void    _nFlushAndSubmit(long ptr, boolean syncCpu);
    public static native void    _nFlushSurface(long ptr, long surfacePtr);
    public static native void    _nFlushAndSubmitSurface(long ptr, long surfacePtr, boolean syncCpu);
    public static native void    _nReset(long ptr, int flags);
    public static native void    _nAbandon(long ptr);
}