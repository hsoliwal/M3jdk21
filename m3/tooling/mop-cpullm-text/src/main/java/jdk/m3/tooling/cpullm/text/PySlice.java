// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import java.util.List;

/** CPython sequence slicing for the bounds the ports use. */
final class PySlice {
    private PySlice() { }

    /**
     * {@code items[:k]}: a negative {@code k} counts from the end, as in Python.
     *
     * @param <T> element type
     * @param items list
     * @param k slice bound
     * @return a view of the slice
     */
    static <T> List<T> head(List<T> items, int k) {
        int n = items.size();
        int end = k < 0 ? Math.max(0, n + k) : Math.min(n, k);
        return items.subList(0, end);
    }

    /**
     * {@code items[-k:]} for {@code k >= 0} ({@code items[-0:]} is the whole list, as in Python).
     *
     * @param <T> element type
     * @param items list
     * @param k count from the end
     * @return a view of the slice
     */
    static <T> List<T> tailFromNegative(List<T> items, int k) {
        int n = items.size();
        int start = k == 0 ? 0 : Math.max(0, n - k);
        return items.subList(start, n);
    }
}
