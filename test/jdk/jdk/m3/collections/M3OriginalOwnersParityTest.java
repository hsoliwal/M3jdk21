/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections;

import org.junit.jupiter.api.Test;

/** Runs the source-owner parity oracle as an ordinary positive-discovery JUnit test. */
final class M3OriginalOwnersParityTest {
    @Test void sourceBoundJavaBackendAndRefusal() {
        M3OriginalOwnersParity.main(new String[0]);
    }
}
