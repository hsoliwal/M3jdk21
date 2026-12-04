/* Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
#include "jdk_m3_os_NativeProbe.h"
#include <unistd.h>
#include <limits.h>

JNIEXPORT jint JNICALL Java_jdk_m3_os_NativeProbe_abiVersion0(JNIEnv *env, jclass type) {
    (void)env; (void)type;
    return 0x0301;
}

JNIEXPORT jint JNICALL Java_jdk_m3_os_NativeProbe_pageSize0(JNIEnv *env, jclass type) {
    long page = sysconf(_SC_PAGESIZE);
    (void)env; (void)type;
    return page > 0 && page <= INT_MAX ? (jint)page : 0;
}
