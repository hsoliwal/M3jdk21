#include "jdk_m3_graphics_M3OutputWStream.h"
#include <iostream>
#include <jni.h>
#include "interop.hh"
#include "SkStream.h"

class OutputWStream: public SkWStream {
public:
    OutputWStream(JNIEnv* env, jobject out) {
        fOut = env->NewGlobalRef(out);
    }

    ~OutputWStream() override {
        JNIScope scope;
        if (scope.env) scope.env->DeleteGlobalRef(fOut);
    }

    size_t bytesWritten() const override {
        return fBytesWritten;
    }

    bool write(const void* buffer, size_t size) override  {
        JNIScope scope;
        JNIEnv* env = scope.env;
        if (!env) return false;
        jbyteArray arr = env->NewByteArray((jsize) size);
        if (arr != nullptr) {
            env->SetByteArrayRegion(arr, 0, (jsize) size, static_cast<const jbyte *>(buffer));
            env->CallVoidMethod(fOut, java::io::OutputStream::write, arr, 0, (jint) size);
            env->DeleteLocalRef(arr);
        }
        if (java::lang::Throwable::exceptionThrown(env)) {
            return false;
        } else {
            fBytesWritten += size;
            return true;
        }
    }

    void flush() override  {
        JNIScope scope;
        if (scope.env) scope.env->CallVoidMethod(fOut, java::io::OutputStream::flush);
    }

private:
    jobject fOut;
    size_t fBytesWritten = 0;
};

static void deleteOutputWStream(OutputWStream* out) {
    delete out;
}

extern "C" JNIEXPORT jlong JNICALL Java_jdk_m3_graphics_M3OutputWStream__1nGetFinalizer
  (JNIEnv* env, jclass jclass) {
    return static_cast<jlong>(reinterpret_cast<uintptr_t>(&deleteOutputWStream));
}

extern "C" JNIEXPORT jlong JNICALL Java_jdk_m3_graphics_M3OutputWStream__1nMake
  (JNIEnv* env, jclass jclass, jobject outputStream) {
    OutputWStream* instance = new OutputWStream(env, outputStream);
    return reinterpret_cast<jlong>(instance);
}
