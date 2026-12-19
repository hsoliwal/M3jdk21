/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The visible count of a viewport kind and the text width of a web model are right
 *          for sizes whose sums pass Integer.MAX_VALUE, and unchanged for small sizes
 * @modules java.desktop/jdk.m3.swing.web.adapter
 *          java.desktop/jdk.m3.swing.web.model
 * @run main/othervm -Djava.awt.headless=true -Xmx512m MeasureOverflowTest
 */

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import jdk.m3.swing.web.adapter.M3ViewportKind;
import jdk.m3.swing.web.model.M3WebModel;
import jdk.m3.swing.web.model.M3WebPaint;

/** Every check runs; the failures are reported together at the end. */
public class MeasureOverflowTest {
    private static final int MAX = Integer.MAX_VALUE;
    private static final List<String> FAILURES = new ArrayList<>();
    private static int checks;

    /** A model without items that lends its protected text width to the test. */
    private static final class Widths extends M3WebModel {
        Widths() {
            super("widths", 0, 0, 0, 0);
        }

        int of(String s, int px) {
            return textWidth(s, px);
        }

        @Override
        public void load(String sample) {
            // nothing to load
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
            // nothing to paint
        }
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            textLines();
            oneItemKinds();
            comboRows();
        });
        textWidths();
        System.out.println(checks + " checks, " + FAILURES.size() + " failed");
        if (!FAILURES.isEmpty()) {
            throw new AssertionError(FAILURES.size() + " of " + checks + " checks failed:\n"
                    + String.join("\n", FAILURES));
        }
    }

    /** (viewport + e - 1) / e wrapped for a text area of height Integer.MAX_VALUE. */
    private static void textLines() {
        JTextArea area = new JTextArea("a\nb");
        int e = M3ViewportKind.TEXT.extent(area, area);
        visible(M3ViewportKind.TEXT, area, 100, 0, 0);
        visible(M3ViewportKind.TEXT, area, 100, 1, 1);
        visible(M3ViewportKind.TEXT, area, 100, e, 1);
        visible(M3ViewportKind.TEXT, area, 100, e + 1, 2);
        visible(M3ViewportKind.TEXT, area, 100, MAX, 2); // was 0
        visible(M3ViewportKind.TEXT, area, 100, MAX - e + 2, 2); // was 0
        JTextArea many = new JTextArea("x\n".repeat(999));
        visible(M3ViewportKind.TEXT, many, 100, 5 * e, 5);
        visible(M3ViewportKind.TEXT, many, 100, 5 * e + 1, 6);
        visible(M3ViewportKind.TEXT, many, 100, MAX, 1000); // was 0
    }

    /** SURFACE and PLANE: the extent is the viewport itself, so any height past 2^30 wrapped. */
    private static void oneItemKinds() {
        for (M3ViewportKind kind : new M3ViewportKind[] {M3ViewportKind.SURFACE,
                M3ViewportKind.PLANE}) {
            JPanel panel = new JPanel();
            visible(kind, panel, 10, 0, 0);
            visible(kind, panel, 10, 1, 1);
            visible(kind, panel, 10, 100, 1);
            visible(kind, panel, 10, 1 << 30, 1);
            visible(kind, panel, 10, (1 << 30) + 1, 1); // was 0
            visible(kind, panel, 10, MAX, 1); // was 0
        }
    }

    /** The viewport of a combo box is its row count times the row extent, which wrapped too. */
    private static void comboRows() {
        JComboBox<String> combo = new JComboBox<>(new String[] {"a", "b", "c"});
        combo.setSize(80, 20);
        int e = M3ViewportKind.COMBO.extent(combo, combo);
        rows(combo, 8, 8 * e, 3);
        rows(combo, 2, 2 * e, 2);
        rows(combo, 0, 0, 0);
        rows(combo, MAX / e, MAX / e * e, 3); // the sum wrapped where MAX % e < e - 1
        rows(combo, MAX, MAX, 3); // the product wrapped: viewport below zero, visible 0
        rows(combo, (1 << 30) + 1, MAX, 3);
    }

    private static void rows(JComboBox<String> combo, int maximum, int viewport, int expected) {
        combo.setMaximumRowCount(maximum);
        String what = "COMBO, maximum row count " + maximum;
        same(viewport, M3ViewportKind.COMBO.viewport(combo, combo), what + ": viewport");
        same(expected, M3ViewportKind.COMBO.visible(combo, combo), what + ": visible");
    }

    private static void visible(M3ViewportKind kind, JComponent host, int width, int height,
            int expected) {
        host.setSize(width, height);
        same(expected, kind.visible(host, host), kind + " of height " + height + ": visible");
    }

    /** s.length() * px * 55 + 99 wrapped for long texts: the width came out negative. */
    private static void textWidths() {
        Widths model = new Widths();
        same(0, model.of(null, 13), "width of null");
        same(0, model.of("", 13), "width of an empty text");
        same(22, model.of("abc", 13), "width of 3 characters at 13 px");
        same(-1, model.of("abcd", -1), "width of 4 characters at -1 px");
        same(1_100_000, model.of("x".repeat(1_000_000), 2), "width of 10^6 characters at 2 px");
        String wide = "x".repeat(39_045_157);
        same(21_474_837, model.of(wide, 1), "width of 39,045,157 characters at 1 px"); // was <0
        same(1_181_102, model.of(wide.substring(0, 2_147_458), 1), "width of a prefix at 1 px");
        String tall = wide.substring(0, 3_003_475);
        same(21_474_847, model.of(tall, 13), "width of 3,003,475 characters at 13 px"); // was <0
        same(MAX, model.of(tall, MAX), "width of 3,003,475 characters at MAX px");
        same(Integer.MIN_VALUE, model.of(tall, Integer.MIN_VALUE),
                "width of 3,003,475 characters at MIN px");
    }

    private static void same(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            FAILURES.add(what + ": expected " + expected + " but was " + actual);
        }
    }
}
