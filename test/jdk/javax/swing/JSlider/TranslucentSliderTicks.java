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
 * @summary Ticks of a translucent color, of another composite or with antialiasing add up where
 *          several fall on one pixel
 * @run main/othervm -Djava.awt.headless=true TranslucentSliderTicks
 */

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.JSlider;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.basic.BasicSliderUI;

public class TranslucentSliderTicks {
    private static final int LONG_SIDE = 220;
    private static final int SHORT_SIDE = 60;
    private static final Color TICK = new Color(0, 0, 0, 40);

    /** Paints every tick on its own, as the loops of paintTicks describe it. */
    private static final class EveryTick extends BasicSliderUI {
        EveryTick(JSlider slider) {
            super(slider);
        }

        @Override
        public void paintTicks(java.awt.Graphics g) {
            g.setColor(UIManager.getColor("Slider.tickColor"));
            boolean horizontal = slider.getOrientation() == JSlider.HORIZONTAL;
            g.translate(horizontal ? 0 : tickRect.x, horizontal ? tickRect.y : 0);
            for (int v = slider.getMinimum(); v <= slider.getMaximum();
                    v += slider.getMinorTickSpacing()) {
                if (horizontal) {
                    paintMinorTickForHorizSlider(g, tickRect, xPositionForValue(v));
                } else {
                    paintMinorTickForVertSlider(g, tickRect, yPositionForValue(v));
                }
            }
            for (int v = slider.getMinimum(); v <= slider.getMaximum();
                    v += slider.getMajorTickSpacing()) {
                if (horizontal) {
                    paintMajorTickForHorizSlider(g, tickRect, xPositionForValue(v));
                } else {
                    paintMajorTickForVertSlider(g, tickRect, yPositionForValue(v));
                }
            }
            g.translate(horizontal ? 0 : -tickRect.x, horizontal ? -tickRect.y : 0);
        }
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            check("translucent color", TICK, g -> { });
            check("translucent composite", Color.BLACK, g -> g.setComposite(
                    AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.3f)));
            check("XOR", Color.BLACK, g -> g.setXORMode(Color.RED));
            check("antialiasing", Color.BLACK, g -> {
                g.setRenderingHints(Map.of(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON));
                g.scale(1.25, 1.25);
            });
        });
        System.out.println("passed");
    }

    private static void check(String name, Color color, Consumer<Graphics2D> setup) {
        UIManager.put("Slider.tickColor", color);
        for (int orientation : new int[] {JSlider.HORIZONTAL, JSlider.VERTICAL}) {
            int[] expected = paint(orientation, true, setup);
            int[] actual = paint(orientation, false, setup);
            int different = 0;
            for (int i = 0; i < expected.length; i++) {
                different += expected[i] == actual[i] ? 0 : 1;
            }
            if (different > 0) {
                throw new RuntimeException(name + ", orientation " + orientation + ": "
                        + different + " pixels are not those of every single tick");
            }
            if (Arrays.stream(actual).distinct().count() < 3) {
                throw new RuntimeException(name + ": no ticks");
            }
        }
    }

    private static int[] paint(int orientation, boolean everyTick, Consumer<Graphics2D> setup) {
        JSlider slider = new JSlider(orientation, 0, 700, 0);
        slider.setMinorTickSpacing(1);
        slider.setMajorTickSpacing(3);
        slider.setPaintTicks(true);
        slider.setUI(everyTick ? new EveryTick(slider) : new BasicSliderUI(slider));
        if (orientation == JSlider.HORIZONTAL) {
            slider.setSize(LONG_SIDE, SHORT_SIDE);
        } else {
            slider.setSize(SHORT_SIDE, LONG_SIDE);
        }
        int w = slider.getWidth();
        int h = slider.getHeight();
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        setup.accept(g);
        slider.paint(g);
        g.dispose();
        return image.getRGB(0, 0, w, h, null, 0, w);
    }
}
