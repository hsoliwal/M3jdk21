/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @key headful
 * @summary A component whose window is hidden after it asked for a repaint is still asked
 *          to paintImmediately, as in JDK 21; only with -Dm3.swing.viewport=true is it
 *          skipped
 * @run main/othervm HiddenRootPaintImmediately
 * @run main/othervm -Dm3.swing.viewport=true HiddenRootPaintImmediately
 */

import java.awt.Dimension;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

public class HiddenRootPaintImmediately {
    private static final boolean VIEWPORT = Boolean.getBoolean("m3.swing.viewport");

    private static JFrame frame;
    private static JPanel panel;
    private static int calls;

    public static void main(String[] args) throws Exception {
        try {
            SwingUtilities.invokeAndWait(() -> {
                frame = new JFrame("HiddenRootPaintImmediately");
                panel = new JPanel() {
                    @Override
                    public void paintImmediately(int x, int y, int w, int h) {
                        calls++;
                        super.paintImmediately(x, y, w, h);
                    }
                };
                panel.setPreferredSize(new Dimension(120, 60));
                frame.add(panel);
                frame.pack();
                frame.setVisible(true);
            });
            Thread.sleep(500);
            if (repaintThen(false) == 0) {
                throw new RuntimeException("a showing panel is not asked to paint");
            }
            int hidden = repaintThen(true);
            if (VIEWPORT ? hidden != 0 : hidden == 0) {
                throw new RuntimeException("a panel whose window was hidden is asked to paint "
                        + hidden + " times");
            }
            System.out.println("passed, paintImmediately calls while hidden: " + hidden);
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (frame != null) {
                    frame.dispose();
                }
            });
        }
    }

    /* asks the panel for a repaint, hides the window if asked to, and counts the paint calls */
    private static int repaintThen(boolean hide) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            calls = 0;
            panel.repaint();
            if (hide) {
                frame.setVisible(false);
            }
        });
        for (int i = 0; i < 3; i++) {
            SwingUtilities.invokeAndWait(() -> { });
        }
        int[] result = new int[1];
        SwingUtilities.invokeAndWait(() -> result[0] = calls);
        return result[0];
    }
}
