/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

package jdk.m3.swing.web.model;

/** Lists of the module's own package that count their layouts. */
public final class LayoutCounter {
    private int layouts;

    /** A list, by its mode in {@link M3CollectionModel}. */
    public M3WebModel list(int mode) {
        return new M3CollectionModel("counted", 0, mode, M3WebStates.RECT, 0) {
            @Override
            protected void doLayout() {
                layouts++;
                super.doLayout();
            }
        };
    }

    /** Layouts since the last call. */
    public int take() {
        int n = layouts;
        layouts = 0;
        return n;
    }
}
