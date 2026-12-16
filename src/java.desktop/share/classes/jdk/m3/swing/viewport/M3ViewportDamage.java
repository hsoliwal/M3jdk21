/*******************************************************************************
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Apache License, Version 2.0, or (at your option) the Eclipse
 * Public License 2.0, which are available at
 * https://www.apache.org/licenses/LICENSE-2.0 and
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 *
 * Contributors:
 *     Hitesh Soliwal (Synexia) - initial API and implementation
 *******************************************************************************/
package jdk.m3.swing.viewport;

/**
 * Damage of a Swing viewport (M3-DAMAGE): rectangles are added, the bounding box is taken and cleared.
 * Empty rectangles are ignored. Primitive lanes only (DOOP); the bounds are {@code long}, so an
 * edge or a union beyond the int range is kept exactly. Same answers as the bounding box of the SWT
 * fork's {@code ViewportDamageRegion} behind {@code org.eclipse.swt.widgets.M3DamageTracker}.
 */
public final class M3ViewportDamage {
    /** Creates an empty damage accumulator. */
    public M3ViewportDamage() { }

    private long x0 = Long.MAX_VALUE, y0 = Long.MAX_VALUE;
    private long x1 = Long.MIN_VALUE, y1 = Long.MIN_VALUE;
    private long area;

    /** Adds a damaged rectangle; {@code width <= 0 || height <= 0} is ignored. */
    public void add(int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) return;
        x0 = Math.min(x0, x);
        y0 = Math.min(y0, y);
        x1 = Math.max(x1, (long) x + width);
        y1 = Math.max(y1, (long) y + height);
        area += (long) width * height;
    }

    public boolean isEmpty() {
        return x0 > x1;
    }

    /** Sum of the added rectangles' areas since the last take (overlaps counted twice). */
    public long addedArea() {
        return area;
    }

    /**
     * Writes {@code x, y, width, height} of the bounding box and clears; false (out untouched) when
     * empty.
     *
     * @throws ArithmeticException when the box is wider or higher than an int can say; the output
     *         is untouched and the damage is kept, so {@link #takeWide} can still return it
     */
    public boolean take(int[] out) {
        if (isEmpty()) return false;
        int width = Math.toIntExact(x1 - x0), height = Math.toIntExact(y1 - y0);
        out[0] = (int) x0;
        out[1] = (int) y0;
        out[2] = width;
        out[3] = height;
        clear();
        return true;
    }

    /** The same as {@link #take}, for a bounding box of any size. */
    public boolean takeWide(long[] out) {
        if (isEmpty()) return false;
        out[0] = x0;
        out[1] = y0;
        out[2] = x1 - x0;
        out[3] = y1 - y0;
        clear();
        return true;
    }

    private void clear() {
        x0 = y0 = Long.MAX_VALUE;
        x1 = y1 = Long.MIN_VALUE;
        area = 0;
    }
}
