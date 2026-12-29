/* Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
#include "jdk_m3_os_NativeProbe.h"
#include <windows.h>
#include <limits.h>

JNIEXPORT jint JNICALL Java_jdk_m3_os_NativeProbe_abiVersion0(JNIEnv *env, jclass type) {
    (void)env; (void)type;
    return 0x0201;
}

JNIEXPORT jint JNICALL Java_jdk_m3_os_NativeProbe_pageSize0(JNIEnv *env, jclass type) {
    SYSTEM_INFO info;
    (void)env; (void)type;
    GetSystemInfo(&info);
    return info.dwPageSize <= INT_MAX ? (jint)info.dwPageSize : 0;
}

JNIEXPORT jint JNICALL Java_jdk_m3_os_NativeProbe_windowsAllocationGranularity0(JNIEnv *env, jclass type) {
    SYSTEM_INFO info;
    (void)env; (void)type;
    GetSystemInfo(&info);
    return info.dwAllocationGranularity <= INT_MAX ? (jint)info.dwAllocationGranularity : 0;
}

/* Windows DLL exports every entry declared by this JNI header.
 * Linux feature IDs have no Windows implementation. */
JNIEXPORT jint JNICALL Java_jdk_m3_os_NativeProbe_probe0(JNIEnv *env, jclass type, jint feature) {
    (void)env; (void)type; (void)feature;
    return -1;
}
