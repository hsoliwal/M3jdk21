#include "jdk_m3_graphics_M3Drawable.h"
#include <iostream>
#include <jni.h>
#include "SkDrawable.h"
#include "SkPicture.h"
#include "interop.hh"

class SkijaDrawableImpl: public SkDrawable {
public:
    SkijaDrawableImpl() {
    }

    ~SkijaDrawableImpl() {
        JNIScope scope;
        if (scope.env) scope.env->DeleteWeakGlobalRef(fObject);
    }

    void init(JNIEnv* e, jobject o) {
        fObject = e->NewWeakGlobalRef(o);
    }

protected:
    void onDraw(SkCanvas* canvas) override {
        JNIScope scope;
        JNIEnv* env = scope.env;
        if (!env) return;
        env->CallVoidMethod(fObject, skija::Drawable::onDraw, reinterpret_cast<jlong>(canvas));
        java::lang::Throwable::exceptionThrown(env);
    }

    SkRect onGetBounds() override {
        JNIScope scope;
        JNIEnv* env = scope.env;
        if (!env) return SkRect::MakeEmpty();
        skija::AutoLocal<jobject> rect(
            env, env->CallObjectMethod(fObject, skija::Drawable::onGetBounds));
        java::lang::Throwable::exceptionThrown(env);
        std::unique_ptr<SkRect> bounds = types::Rect::toSkRect(env, rect.get());
        return bounds ? *bounds : SkRect::MakeEmpty();
    }

private:
    jobject fObject;
};

extern "C" JNIEXPORT jlong JNICALL Java_jdk_m3_graphics_M3Drawable__1nMake
  (JNIEnv* env, jclass jclass) {
    SkijaDrawableImpl* instance = new SkijaDrawableImpl();
    return reinterpret_cast<jlong>(instance);
}

extern "C" JNIEXPORT void JNICALL Java_jdk_m3_graphics_M3Drawable__1nInit
  (JNIEnv* env, jobject jthis, jlong ptr) {
    SkijaDrawableImpl* instance = reinterpret_cast<SkijaDrawableImpl*>(static_cast<uintptr_t>(ptr));
    instance->init(env, jthis);
}

extern "C" JNIEXPORT void JNICALL Java_jdk_m3_graphics_M3Drawable__1nDraw
  (JNIEnv* env, jclass jclass, jlong ptr, jlong canvasPtr, jfloatArray matrixArr) {
    SkijaDrawableImpl* instance = reinterpret_cast<SkijaDrawableImpl*>(static_cast<uintptr_t>(ptr));
    SkCanvas* canvas = reinterpret_cast<SkCanvas*>(static_cast<uintptr_t>(canvasPtr));
    std::unique_ptr<SkMatrix> matrix = skMatrix(env, matrixArr);
    instance->draw(canvas, matrix.get());
}

extern "C" JNIEXPORT jlong JNICALL Java_jdk_m3_graphics_M3Drawable__1nMakePictureSnapshot
  (JNIEnv* env, jclass jclass, jlong ptr) {
    SkijaDrawableImpl* instance = reinterpret_cast<SkijaDrawableImpl*>(static_cast<uintptr_t>(ptr));
    sk_sp<SkPicture> pic = instance->makePictureSnapshot();
    return reinterpret_cast<jlong>(pic.release());
}

extern "C" JNIEXPORT jint JNICALL Java_jdk_m3_graphics_M3Drawable__1nGetGenerationId
  (JNIEnv* env, jclass jclass, jlong ptr) {
    SkijaDrawableImpl* instance = reinterpret_cast<SkijaDrawableImpl*>(static_cast<uintptr_t>(ptr));
    return instance->getGenerationID();
}

extern "C" JNIEXPORT void JNICALL Java_jdk_m3_graphics_M3Drawable__1nNotifyDrawingChanged
  (JNIEnv* env, jclass jclass, jlong ptr) {
    SkijaDrawableImpl* instance = reinterpret_cast<SkijaDrawableImpl*>(static_cast<uintptr_t>(ptr));
    return instance->notifyDrawingChanged();
}
