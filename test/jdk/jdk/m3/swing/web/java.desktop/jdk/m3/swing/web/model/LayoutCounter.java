/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

package jdk.m3.swing.web.model;

/** Lists of the module's own package that count their layouts and computed lengths. */
public final class LayoutCounter {
    private int layouts;
    private int lengths;

    /** A list, by its mode in {@link M3CollectionModel}. */
    public M3WebModel list(int mode) {
        return new M3CollectionModel("counted", 0, mode, M3WebStates.RECT, 0) {
            @Override
            protected void doLayout() {
                layouts++;
                super.doLayout();
            }

            @Override
            public long logicalExtent() {
                lengths++;
                return super.logicalExtent();
            }
        };
    }

    /** Layouts since the last call. */
    public int take() {
        int n = layouts;
        layouts = 0;
        return n;
    }

    /** Computed lengths since the last call; for uneven tiles each one places every tile. */
    public int takeLengths() {
        int n = lengths;
        lengths = 0;
        return n;
    }
}
