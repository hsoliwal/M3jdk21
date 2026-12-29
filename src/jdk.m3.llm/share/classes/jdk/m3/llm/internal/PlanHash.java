// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// Modified for M3JDK: attributed package relocation and product module integration.
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.llm.internal;

/** Canonical length-prefixed hashing for DictLang plan identities. */
public final class PlanHash {
    private PlanHash() {}

    public static String sha256(String value) {
        return Sha256.digest(Sha256.textBytes(value));
    }

    public static void append(StringBuilder target, String value) {
        String safe = value == null ? "" : value;
        target.append(safe.length()).append(':').append(safe).append(';');
    }
}
