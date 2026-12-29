/* Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 * Optional native exact-long-key top-K. Java owns direct buffers and their lifetime.
 * JNI boundary is one call, not one call per comparison or marker.
 */
/* Lineage: com.synexia 00bd2142b0ce synexia-primitives/native/m3_marker_topk_jni.c blob d4003b408e3b (com.synexia.primitives.M3MarkerTopKNative -> jdk.internal.m3.collections.sketch.MarkerTopKNative, 1 symbols). JNI names relocated by NATIVE_SYMBOL_RELOCATE v1. */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

static void throw_exception(JNIEnv *env, const char *type, const char *message) {
    jclass exception = (*env)->FindClass(env, type);
    if (exception != NULL) (*env)->ThrowNew(env, exception, message);
}
static int32_t read_id(const unsigned char *ptr, jint slot) {
    int32_t out;
    memcpy(&out, ptr + (size_t)slot * 4u, sizeof out);
    return out;
}
static int64_t read_key(const unsigned char *ptr, int32_t id) {
    int64_t out;
    memcpy(&out, ptr + (size_t)id * 8u, sizeof out);
    return out;
}
static int compare(const unsigned char *keys, int32_t a, int32_t b) {
    int64_t left = read_key(keys, a), right = read_key(keys, b);
    if (left < right) return -1;
    if (left > right) return 1;
    return (a > b) - (a < b);
}
static void sift_max(int32_t *heap, jint start, jint size, const unsigned char *keys) {
    int32_t value = heap[start];
    jint node = start;
    while (node < size / 2) {
        jint child = node * 2 + 1;
        if (child + 1 < size && compare(keys, heap[child], heap[child + 1]) < 0)
            child++;
        if (compare(keys, value, heap[child]) >= 0) break;
        heap[node] = heap[child];
        node = child;
    }
    heap[node] = value;
}
/*
 * The caller may change or free the buffers at any time. Every ID is read exactly once and that
 * copy is checked, so keys are only read inside the key lane. Returns 0 for an ID outside of it.
 */
static int select_smallest(const unsigned char *ids, const unsigned char *keys, jlong key_count,
        int32_t *heap, jint count, jint k) {
    for (jint i = 0; i < k; i++) {
        heap[i] = read_id(ids, i);
        if (heap[i] < 0 || heap[i] >= key_count) return 0;
    }
    for (jint i = k / 2; i > 0;) sift_max(heap, --i, k, keys);
    for (jint i = k; i < count; i++) {
        int32_t candidate = read_id(ids, i);
        if (candidate < 0 || candidate >= key_count) return 0;
        if (compare(keys, candidate, heap[0]) < 0) {
            heap[0] = candidate;
            sift_max(heap, 0, k, keys);
        }
    }
    for (jint end = k - 1; end > 0; end--) {
        int32_t temp = heap[0]; heap[0] = heap[end]; heap[end] = temp;
        sift_max(heap, 0, end, keys);
    }
    return 1;
}

/*
 * Buffers of a java.lang.foreign.Arena are unmapped when the arena is closed, also during a native
 * call, unless their session is held. java.util.zip holds it in Java with this internal interface;
 * jdk.internal.access is not exported to this module, so the same calls are made here.
 */
static jobject nio_access;
static jmethodID acquire_session;
static jmethodID release_session;

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void) reserved;
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **) &env, JNI_VERSION_10) != JNI_OK) return JNI_ERR;
    jclass secrets = (*env)->FindClass(env, "jdk/internal/access/SharedSecrets");
    if (secrets == NULL) return JNI_ERR;
    jmethodID getter = (*env)->GetStaticMethodID(env, secrets, "getJavaNioAccess",
            "()Ljdk/internal/access/JavaNioAccess;");
    if (getter == NULL) return JNI_ERR;
    jobject access = (*env)->CallStaticObjectMethod(env, secrets, getter);
    if ((*env)->ExceptionCheck(env) || access == NULL) return JNI_ERR;
    jclass type = (*env)->FindClass(env, "jdk/internal/access/JavaNioAccess");
    if (type == NULL) return JNI_ERR;
    acquire_session = (*env)->GetMethodID(env, type, "acquireSession", "(Ljava/nio/Buffer;)V");
    if (acquire_session == NULL) return JNI_ERR;
    release_session = (*env)->GetMethodID(env, type, "releaseSession", "(Ljava/nio/Buffer;)V");
    if (release_session == NULL) return JNI_ERR;
    nio_access = (*env)->NewGlobalRef(env, access);
    return nio_access == NULL ? JNI_ERR : JNI_VERSION_10;
}

static int hold(JNIEnv *env, jobject buffer) {
    (*env)->CallVoidMethod(env, nio_access, acquire_session, buffer);
    return !(*env)->ExceptionCheck(env);
}

static void let_go(JNIEnv *env, jobject buffer) {
    jthrowable pending = (*env)->ExceptionOccurred(env);
    if (pending != NULL) (*env)->ExceptionClear(env);
    (*env)->CallVoidMethod(env, nio_access, release_session, buffer);
    if (!(*env)->ExceptionCheck(env) && pending != NULL) (void) (*env)->Throw(env, pending);
}

JNIEXPORT jintArray JNICALL
Java_jdk_internal_m3_collections_sketch_MarkerTopKNative_nativeSmallest(JNIEnv *env, jclass clazz,
        jobject idBuffer, jobject keyBuffer, jint count, jint k) {
    (void) clazz;
    jlong idCapacity = (*env)->GetDirectBufferCapacity(env, idBuffer);
    jlong keyCapacity = (*env)->GetDirectBufferCapacity(env, keyBuffer);
    const unsigned char *ids = (*env)->GetDirectBufferAddress(env, idBuffer);
    const unsigned char *keys = (*env)->GetDirectBufferAddress(env, keyBuffer);
    if (count < 0 || k < 0 || k > count || (jlong)count * 4 > idCapacity
            || ids == NULL || keys == NULL || keyCapacity < 0 || keyCapacity % 8 != 0) {
        throw_exception(env, "java/lang/IllegalArgumentException", "bad native Top-K buffer bounds");
        return NULL;
    }
    jintArray output = (*env)->NewIntArray(env, k);
    if (output == NULL || k == 0) return output;
    int32_t *heap = malloc((size_t) k * sizeof *heap);
    if (heap == NULL) {
        throw_exception(env, "java/lang/OutOfMemoryError", "native Top-K ID heap allocation");
        return NULL;
    }
    if (hold(env, idBuffer)) {
        if (hold(env, keyBuffer)) {
            if (select_smallest(ids, keys, keyCapacity / 8, heap, count, k)) {
                (*env)->SetIntArrayRegion(env, output, 0, k, (jint *) heap);
            } else {
                throw_exception(env, "java/lang/IllegalArgumentException",
                        "native Top-K ID outside key lane");
            }
            let_go(env, keyBuffer);
        }
        let_go(env, idBuffer);
    }
    free(heap);
    return output;
}
