/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @summary An indeterminate JProgressBar that renders the cells of a table and says that it is
 *          displayable shows another frame of its animation when the table paints it again
 * @run main/othervm -Djava.awt.headless=true IndeterminateRendererTest
 */

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import javax.swing.JComponent;
import javax.swing.JProgressBar;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicProgressBarUI;

public class IndeterminateRendererTest {
    private static final class Animated extends BasicProgressBarUI {
        private int painted;

        JProgressBar bar() {
            return progressBar;
        }

        @Override
        protected void paintIndeterminate(Graphics g, JComponent c) {
            painted = getAnimationIndex();
            super.paintIndeterminate(g, c);
        }
    }

    private static final BufferedImage IMAGE =
            new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);

    public static void main(String[] args) throws Exception {
        Animated ui = new Animated();
        JTable[] table = new JTable[1];
        SwingUtilities.invokeAndWait(() -> table[0] = table(ui));
        int first = paint(table[0], ui);
        int frame = first;
        for (int i = 0; i < 500 && frame == first; i++) {
            Thread.sleep(20);
            frame = paint(table[0], ui);
        }
        SwingUtilities.invokeAndWait(() -> ui.bar().setIndeterminate(false));
        if (frame == first) {
            throw new RuntimeException("the table always paints frame " + first);
        }
    }

    private static JTable table(Animated ui) {
        JProgressBar bar = new JProgressBar() {
            @Override
            public boolean isDisplayable() {
                return true;
            }
        };
        bar.setUI(ui);
        bar.setIndeterminate(true);
        JTable table = new JTable(2, 1);
        table.setDefaultRenderer(Object.class, (t, value, selected, focus, row, column) -> bar);
        table.setSize(200, 100);
        table.doLayout();
        return table;
    }

    private static int paint(JTable table, Animated ui) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = IMAGE.createGraphics();
            table.paint(g);
            g.dispose();
        });
        return ui.painted;
    }
}
