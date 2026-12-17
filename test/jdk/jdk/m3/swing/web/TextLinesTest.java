/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A web widget draws a line through a text in the struck style, above the line under a
 *          text in the underlined style, across the whole text
 * @modules java.desktop/jdk.m3.swing.web
 *          java.desktop/jdk.m3.swing.web.model
 * @run main/othervm -Djava.awt.headless=true TextLinesTest
 */

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Objects;
import javax.swing.SwingUtilities;
import jdk.m3.swing.web.M3WebComponent;
import jdk.m3.swing.web.model.M3WebModel;
import jdk.m3.swing.web.model.M3WebPaint;

public class TextLinesTest {
    private static final int COLUMNS = 300;
    private static final int LINES = 60;

    /** One text of spaces, so that only its lines leave a mark. */
    private static final class Spaces extends M3WebModel {
        private final int style;

        Spaces(int style) {
            super("spaces", 0, 0, 0, 0);
            this.style = style;
        }

        @Override
        public void load(String sample) {
            // nothing to load: the text is fixed
        }

        @Override
        public int aspects() {
            return 0;
        }

        @Override
        protected void doLayout() {
            // no items
        }

        @Override
        protected void emit(M3WebPaint p) {
            p.text(0, 0, width, height, 0, 32 | style, " ".repeat(16));
        }
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            same(-1, line(0), "row of a mark of a plain text");
            int under = line(M3WebPaint.UNDERLINE);
            int struck = line(M3WebPaint.STRIKE);
            same(true, under > 0, "row of the line under the text");
            same(true, struck > 0 && struck < under, "row of the line through the text, above "
                    + under);
            same(struck, line(M3WebPaint.STRIKE | M3WebPaint.CENTER), "row of a centred text");
        });
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    /** The one row with dark pixels, which must run without a gap, or -1 if there is none. */
    private static int line(int style) {
        M3WebComponent<Spaces> component = new M3WebComponent<>(new Spaces(style));
        component.setSize(COLUMNS, LINES);
        BufferedImage image = new BufferedImage(COLUMNS, LINES, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        component.paint(g);
        g.dispose();
        String what = "style " + Integer.toHexString(style);
        int row = -1;
        for (int y = 0; y < LINES; y++) {
            int first = -1, last = -1, dark = 0;
            for (int x = 0; x < COLUMNS; x++) {
                if ((image.getRGB(x, y) & 0xff) < 128) {
                    first = first < 0 ? x : first;
                    last = x;
                    dark++;
                }
            }
            if (dark > 0) {
                same(-1, row, "rows with a mark, " + what);
                same(last - first + 1, dark, "gaps in the line, " + what);
                same(true, dark > COLUMNS / 4, "length of the line, " + what);
                row = y;
            }
        }
        return row;
    }
}
