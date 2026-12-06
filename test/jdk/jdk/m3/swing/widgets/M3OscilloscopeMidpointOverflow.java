/*
 * @test
 * @summary M3Oscilloscope.paintComponent joins consecutive columns at (yTop + yBottom) / 2; both are
 *          in [0, height - 1], so for a component taller than 2^30 + 1 pixels the sum overflows and the
 *          joining segment is drawn towards a negative y (upwards) instead of towards the trace below.
 * @modules java.desktop/jdk.m3.swing.widgets
 * @run main/othervm -Djava.awt.headless=true M3OscilloscopeMidpointOverflow
 */
/* SPDX-License-Identifier: Apache-2.0 */
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import javax.swing.RepaintManager;
import javax.swing.SwingUtilities;
import jdk.m3.swing.widgets.M3Oscilloscope;

public class M3OscilloscopeMidpointOverflow {
    public static void main(String[] args) throws Exception {
        int[] painted = new int[1];
        SwingUtilities.invokeAndWait(() -> painted[0] = paintedBelowTop());
        if (painted[0] == 0) {
            throw new AssertionError("joining segment towards the lower trace missing (midpoint overflowed)");
        }
        System.out.println("PASS segment pixels below row 1: " + painted[0]);
    }

    static int paintedBelowTop() {
        M3Oscilloscope scope = new M3Oscilloscope(1, 2);
        scope.setGridVisible(false);
        scope.setBackground(Color.WHITE);
        scope.setChannelColor(0, Color.BLACK);
        scope.setValueRange(-100, 100);
        scope.append(0, 100);   // column 0: top, y = 0
        scope.append(0, -100);  // column 1: bottom, y = height - 1 = Integer.MAX_VALUE - 1
        scope.setSize(2, Integer.MAX_VALUE);
        RepaintManager.currentManager(scope).setDoubleBufferingEnabled(false);
        BufferedImage image = new BufferedImage(2, 64, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            scope.paint(g); // sites M3Oscilloscope.java:247/251
        } finally {
            g.dispose();
        }
        int count = 0;
        for (int y = 2; y < 64; y++) {
            for (int x = 0; x < 2; x++) {
                if ((image.getRGB(x, y) & 0xFFFFFF) != 0xFFFFFF) count++;
            }
        }
        return count;
    }
}
