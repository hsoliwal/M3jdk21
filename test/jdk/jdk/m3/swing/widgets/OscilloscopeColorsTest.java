/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary An oscilloscope without colours of its own paints without a parent, and its grid
 *          follows the colours of the parent when they change
 * @modules java.desktop/jdk.m3.swing.widgets
 * @run main/othervm -Djava.awt.headless=true OscilloscopeColorsTest
 */

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Objects;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import jdk.m3.swing.widgets.M3Oscilloscope;

public class OscilloscopeColorsTest {
    private static final int WIDTH = 100;
    private static final int HEIGHT = 40;

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            withoutParent();
            inheritedColours();
        });
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static BufferedImage paint(M3Oscilloscope scope) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        scope.paint(g);
        g.dispose();
        return image;
    }

    /** A line of the grid, a quarter of the width from the left, between its rows. */
    private static String grid(M3Oscilloscope scope) {
        return Integer.toHexString(paint(scope).getRGB(WIDTH / 4, HEIGHT / 8) & 0xffffff);
    }

    private static String blend(Color base, Color ink) {
        return Integer.toHexString(new Color((base.getRed() * 3 + ink.getRed()) / 4,
                (base.getGreen() * 3 + ink.getGreen()) / 4,
                (base.getBlue() * 3 + ink.getBlue()) / 4).getRGB() & 0xffffff);
    }

    private static void withoutParent() {
        M3Oscilloscope scope = new M3Oscilloscope(2, 16);
        scope.setSize(WIDTH, HEIGHT);
        scope.setForeground(null);
        same(null, scope.getForeground(), "foreground without a parent");
        paint(scope);
        scope.setForeground(Color.BLACK);
        scope.setBackground(null);
        paint(scope);
        scope.setBackground(Color.WHITE);
        same(blend(Color.WHITE, Color.BLACK), grid(scope), "grid of its own colours");
    }

    private static void inheritedColours() {
        JPanel parent = new JPanel(null);
        parent.setBackground(Color.WHITE);
        parent.setForeground(Color.RED);
        M3Oscilloscope scope = new M3Oscilloscope(1, 16);
        scope.setBounds(0, 0, WIDTH, HEIGHT);
        scope.setForeground(null);
        scope.setBackground(null);
        parent.add(scope);
        same(blend(Color.WHITE, Color.RED), grid(scope), "grid in the colours of the parent");
        parent.setForeground(Color.BLUE);
        same(blend(Color.WHITE, Color.BLUE), grid(scope), "grid after the parent changed");
        parent.setBackground(Color.BLACK);
        same(blend(Color.BLACK, Color.BLUE), grid(scope), "grid on another background");
    }
}
