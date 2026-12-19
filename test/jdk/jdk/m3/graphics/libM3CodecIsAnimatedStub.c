/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and contributors
 */

#include <jni.h>

/* Stands in for libm3graphics in M3CodecIsAnimated: only the calls that test makes. */
JNIEXPORT void JNICALL Java_jdk_m3_graphics_impl_M3Library__1nAfterLoad
  (JNIEnv* env, jclass library) {
}

JNIEXPORT jlong JNICALL Java_jdk_m3_graphics_M3Codec__1nGetFinalizer
  (JNIEnv* env, jclass codec) {
    return 1;
}

/* The test makes codecs at address 100 + n, n being an SkCodec::IsAnimated value. */
JNIEXPORT jint JNICALL Java_jdk_m3_graphics_M3Codec__1nIsAnimated
  (JNIEnv* env, jclass codec, jlong ptr) {
    return (jint) (ptr - 100);
}

/* Closing a stub codec frees nothing. */
JNIEXPORT void JNICALL Java_jdk_m3_graphics_impl_M3Managed__1nInvokeFinalizer
  (JNIEnv* env, jclass managed, jlong finalizer, jlong ptr) {
}
