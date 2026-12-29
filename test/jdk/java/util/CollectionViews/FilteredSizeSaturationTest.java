// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Filtered size saturates and still traverses all selected occurrences
 * @run main/othervm/timeout=300 -Xmixed FilteredSizeSaturationTest
 */

import java.util.AbstractCollection;
import java.util.CollectionViews;
import java.util.Iterator;
import java.util.NoSuchElementException;

public class FilteredSizeSaturationTest {
    public static void main(String[] args) {
        long length = (long) Integer.MAX_VALUE + 2;
        var owner = new AbstractCollection<Object>() {
            @Override
            public int size() {
                return Integer.MAX_VALUE;
            }

            @Override
            public Iterator<Object> iterator() {
                return new Iterator<>() {
                    private long remaining = length;

                    @Override
                    public boolean hasNext() {
                        return remaining > 0;
                    }

                    @Override
                    public Object next() {
                        if (!hasNext()) throw new NoSuchElementException();
                        remaining--;
                        return Boolean.TRUE;
                    }
                };
            }
        };
        long[] visits = {0};
        int size = CollectionViews.filtered(owner, value -> {
            visits[0]++;
            return true;
        }).size();
        if (size != Integer.MAX_VALUE || visits[0] != length) {
            throw new AssertionError("size=" + size + ", visits=" + visits[0]);
        }
    }
}
