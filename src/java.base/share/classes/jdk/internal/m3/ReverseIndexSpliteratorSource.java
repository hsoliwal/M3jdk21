/*
 * Copyright (c) 2026 Hitesh Soliwal and contributors.
 * SPDX-License-Identifier: GPL-2.0-only WITH Classpath-exception-2.0
 */
package jdk.internal.m3;

import java.util.List;
import java.util.Spliterator;

/** Owner-bound reverse traversal for the existing java.util reverse list view. */
public interface ReverseIndexSpliteratorSource<E> extends List<E> {
    /**
     * Returns a reverse cursor that splits the owner's index window, rather
     * than copying elements. The cursor retains the reverse list's ordering
     * and size characteristics and the owner's interference checks.
     */
    Spliterator<E> reverseIndexSpliterator();
}
