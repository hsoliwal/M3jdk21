/* SPDX-License-Identifier: Apache-2.0 */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include "include/m3_adaptive_bitpack.h"
#include "m3_jni_core.h"

_Static_assert(sizeof(jint) == sizeof(int32_t), "JNI int must be 32-bit");
_Static_assert(sizeof(jbyte) == sizeof(uint8_t), "JNI byte must be 8-bit");

static int invalid(JNIEnv *env, const char *message) {
    m3_jni_throw_new(env, "java/lang/IllegalArgumentException", message);
    return 0;
}

static int checked_geometry(JNIEnv *env, jint length, jint bits, size_t *bytes) {
    if (length < 0 || length > (jint)M3_ADAPTIVE_MAX || bits < 0 || bits > 32)
        return invalid(env, "native adaptive bitplane length/width");
    *bytes = ((size_t)length * (size_t)bits + 7u) / 8u;
    if (*bytes > M3_ADAPTIVE_MAX)
        return invalid(env, "native adaptive bitplane payload bound");
    return 1;
}

/* Kept out of the stack frame: a native frame larger than the shadow zone of the thread
 * stack (32 KB on Windows x64) ends the VM when the stack is nearly full. */
struct adaptive_scratch {
    jint raw[M3_ADAPTIVE_MAX];
    int32_t values[M3_ADAPTIVE_MAX];
    jbyte bytes[M3_ADAPTIVE_MAX];
    uint8_t packed[M3_ADAPTIVE_MAX];
};

static struct adaptive_scratch *scratch(JNIEnv *env) {
    struct adaptive_scratch *work = malloc(sizeof(*work));
    if (!work) m3_jni_throw_new(env, "java/lang/OutOfMemoryError", "native adaptive scratch");
    return work;
}

static jbyteArray encode_values(JNIEnv *env, jintArray values, jsize length, size_t bytes,
        jint base, jint bits, struct adaptive_scratch *work) {
    jint *raw = work->raw;
    int32_t *input = work->values;
    uint8_t *output = work->packed;
    if (length != 0) (*env)->GetIntArrayRegion(env, values, 0, length, raw);
    if ((*env)->ExceptionCheck(env)) return NULL;
    for (jsize i = 0; i < length; ++i) input[i] = (int32_t)raw[i];
    if (m3_adaptive_encode(input, (size_t)length, (int32_t)base,
                           (unsigned)bits, output, M3_ADAPTIVE_MAX) != 0) {
        invalid(env, "adaptive packed value outside base/width");
        return NULL;
    }
    jbyteArray result = (*env)->NewByteArray(env, (jsize)bytes);
    if (!result) {
        m3_jni_throw_new(env, "java/lang/OutOfMemoryError",
                         "native adaptive result allocation failed");
        return NULL;
    }
    if ((*env)->ExceptionCheck(env)) return NULL;
    if (bytes != 0u) (*env)->SetByteArrayRegion(env, result, 0, (jsize)bytes, (const jbyte *)output);
    return (*env)->ExceptionCheck(env) ? NULL : result;
}

JNIEXPORT jbyteArray JNICALL Java_jdk_m3_arrays_packed_AdaptivePackedIntNative_nativeEncode(
        JNIEnv *env, jclass clazz, jintArray values, jint base, jint bits) {
    (void)clazz;
    if (!values) {
        m3_jni_throw_new(env, "java/lang/NullPointerException", "values");
        return NULL;
    }
    jsize length = (*env)->GetArrayLength(env, values);
    if ((*env)->ExceptionCheck(env)) return NULL;
    size_t bytes;
    if (!checked_geometry(env, length, bits, &bytes)) return NULL;
    struct adaptive_scratch *work = scratch(env);
    if (!work) return NULL;
    jbyteArray result = encode_values(env, values, length, bytes, base, bits, work);
    free(work);
    return result;
}

static jintArray decode_values(JNIEnv *env, jbyteArray bytes, jsize nbytes, jint length,
        jint base, jint bits, struct adaptive_scratch *work) {
    jbyte *raw = work->bytes;
    uint8_t *input = work->packed;
    int32_t *output = work->values;
    jint *resultData = work->raw;
    if (nbytes != 0) (*env)->GetByteArrayRegion(env, bytes, 0, nbytes, raw);
    if ((*env)->ExceptionCheck(env)) return NULL;
    if (nbytes != 0) memcpy(input, raw, (size_t)nbytes);
    if (m3_adaptive_decode(input, (size_t)nbytes, (size_t)length,
                           (int32_t)base, (unsigned)bits, output, M3_ADAPTIVE_MAX) != 0) {
        invalid(env, "adaptive packed padding or signed range");
        return NULL;
    }
    for (jint i = 0; i < length; ++i) resultData[i] = (jint)output[i];
    jintArray result = (*env)->NewIntArray(env, length);
    if (!result) {
        m3_jni_throw_new(env, "java/lang/OutOfMemoryError",
                         "native adaptive result allocation failed");
        return NULL;
    }
    if ((*env)->ExceptionCheck(env)) return NULL;
    if (length != 0) (*env)->SetIntArrayRegion(env, result, 0, length, resultData);
    return (*env)->ExceptionCheck(env) ? NULL : result;
}

JNIEXPORT jintArray JNICALL Java_jdk_m3_arrays_packed_AdaptivePackedIntNative_nativeDecode(
        JNIEnv *env, jclass clazz, jbyteArray bytes, jint length, jint base, jint bits) {
    (void)clazz;
    if (!bytes) {
        m3_jni_throw_new(env, "java/lang/NullPointerException", "bytes");
        return NULL;
    }
    size_t expected;
    if (!checked_geometry(env, length, bits, &expected)) return NULL;
    jsize nbytes = (*env)->GetArrayLength(env, bytes);
    if ((*env)->ExceptionCheck(env)) return NULL;
    if ((size_t)nbytes != expected) {
        invalid(env, "native adaptive packed byte count mismatch");
        return NULL;
    }
    struct adaptive_scratch *work = scratch(env);
    if (!work) return NULL;
    jintArray result = decode_values(env, bytes, nbytes, length, base, bits, work);
    free(work);
    return result;
}
