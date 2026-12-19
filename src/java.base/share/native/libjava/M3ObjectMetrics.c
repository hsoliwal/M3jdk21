/*
 * Copyright (c) 2026.
 * SPDX-License-Identifier: GPL-2.0-only WITH Classpath-exception-2.0
 *
 * Experimental M3JDK 21 object sizing: direct JVMTI, no graph traversal.
 */
#include <jni.h>
#include <jvmti.h>
#ifdef _MSC_VER
#include <windows.h>
#else
#include <stdatomic.h>
#endif

/* Copyright (c) 2026, Hitesh Soliwal and contributors.
 * JVMTI GetEnv creates an environment, unlike the thread-local JNI lookup.
 * libjava and this private, cross-thread JVMTI connection have VM lifetime.
 * Only the published environment is retained; cold-race losers are disposed.
 * No capabilities, events, tags, monitors or object references are installed.
 */
#ifdef _MSC_VER
/* Visual Studio has C11 atomics only since 2022 17.5; older ones are supported too. */
static void *volatile object_metrics_jvmti = NULL;
#else
static _Atomic(jvmtiEnv *) object_metrics_jvmti = NULL;
#endif

static jvmtiEnv *published_environment(void) {
#ifdef _MSC_VER
    return (jvmtiEnv *) ReadPointerAcquire(&object_metrics_jvmti);
#else
    return atomic_load_explicit(&object_metrics_jvmti, memory_order_acquire);
#endif
}

/* Returns NULL when created is now the published environment, else the one already there. */
static jvmtiEnv *publish_environment(jvmtiEnv *created) {
#ifdef _MSC_VER
    return (jvmtiEnv *) InterlockedCompareExchangePointer(&object_metrics_jvmti, created, NULL);
#else
    jvmtiEnv *winner = NULL;
    atomic_compare_exchange_strong_explicit(&object_metrics_jvmti,
            &winner, created, memory_order_acq_rel, memory_order_acquire);
    return winner;
#endif
}

static void throw_illegal_state(JNIEnv *env, const char *message) {
    jclass type = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (type != NULL) {
        (*env)->ThrowNew(env, type, message);
    }
}

JNIEXPORT jlong JNICALL Java_jdk_internal_m3_ObjectMetrics_shallowSize0(
        JNIEnv *env, jclass type, jobject object) {
    jlong bytes = 0;
    jvmtiEnv *jvmti = NULL;
    JavaVM *vm = NULL;
    jvmtiError result;
    (void) type;

    if (object == NULL) {
        jclass npe = (*env)->FindClass(env, "java/lang/NullPointerException");
        if (npe != NULL) {
            (*env)->ThrowNew(env, npe, "object");
        }
        return 0;
    }
    if ((*env)->GetJavaVM(env, &vm) != JNI_OK || vm == NULL) {
        throw_illegal_state(env, "JVMTI GetEnv is unavailable for M3 object size");
        return 0;
    }
    jvmti = published_environment();
    if (jvmti == NULL) {
        jvmtiEnv *created = NULL;
        jvmtiEnv *winner;
        if ((*vm)->GetEnv(vm, (void **) &created, JVMTI_VERSION_1_2) != JNI_OK) {
            throw_illegal_state(env, "JVMTI GetEnv is unavailable for M3 object size");
            return 0;
        }
        if (created == NULL) {
            throw_illegal_state(env, "JVMTI is unavailable for M3 object size");
            return 0;
        }
        winner = publish_environment(created);
        if (winner == NULL) {
            jvmti = created;
        } else {
            result = (*created)->DisposeEnvironment(created);
            if (result != JVMTI_ERROR_NONE) {
                throw_illegal_state(env, "JVMTI DisposeEnvironment failed for M3 object size");
                return 0;
            }
            jvmti = winner;
        }
    }
    result = (*jvmti)->GetObjectSize(jvmti, object, &bytes);
    if (result != JVMTI_ERROR_NONE) {
        throw_illegal_state(env, "JVMTI GetObjectSize failed");
        return 0;
    }
    return bytes;
}
