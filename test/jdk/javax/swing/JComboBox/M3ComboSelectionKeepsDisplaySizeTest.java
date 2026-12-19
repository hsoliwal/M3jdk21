/*
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others
 */

/*
 * @test
 * @summary With -Dm3.swing.viewport=true a selection change of a non-editable
 *          JComboBox keeps the cached display size: the next baseline query
 *          measures no item, and the size equals a fresh measurement
 *          (every-widget D). A renderer that shows the selected item in another
 *          way gets its baseline measured again. Without the switch every item
 *          is measured again, as in JDK 21, also an item changed in place.
 * @run main/othervm -Djava.awt.headless=true M3ComboSelectionKeepsDisplaySizeTest
 * @run main/othervm -Djava.awt.headless=true -Dm3.swing.viewport=true
 *      M3ComboSelectionKeepsDisplaySizeTest
 */

import java.awt.Component;
import java.awt.Dimension;

import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicComboBoxUI;

public class M3ComboSelectionKeepsDisplaySizeTest {

    static final int ITEMS = 20_000;

    static final boolean VIEWPORT = Boolean.getBoolean("m3.swing.viewport");

    /* counts the renderer calls of the display size (index -1; the popup list asks with real indexes) */
    static final class Counting extends DefaultListCellRenderer {
        int calls;

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected,
                boolean focus) {
            if (index == -1) {
                calls++;
            }
            return super.getListCellRendererComponent(list, value, index, selected, focus);
        }
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String[] items = new String[ITEMS];
            for (int i = 0; i < ITEMS; i++) {
                items[i] = "item " + i + (i == 4321 ? " is the widest of them all" : "");
            }
            JComboBox<String> combo = new JComboBox<>(items);
            Counting renderer = new Counting();
            combo.setRenderer(renderer);
            combo.setSize(combo.getPreferredSize());
            int baseline = combo.getBaseline(combo.getWidth(), combo.getHeight());
            Dimension before = combo.getPreferredSize();

            renderer.calls = 0;
            combo.setSelectedIndex(17);
            int after = combo.getBaseline(combo.getWidth(), combo.getHeight());
            System.out.println("renderer calls for the baseline after a selection change: " + renderer.calls);
            check(after == baseline, "the baseline is unchanged");
            if (VIEWPORT) {
                check(renderer.calls < 10,
                        "a selection change measures no item again, got " + renderer.calls);
            } else {
                check(renderer.calls >= ITEMS,
                        "a selection change measures every item again, got " + renderer.calls);
                checkChangedInPlace();
            }

            // the kept size equals a fresh measurement of the same items
            JComboBox<String> fresh = new JComboBox<>(items);
            fresh.setRenderer(new Counting());
            check(fresh.getPreferredSize().equals(combo.getPreferredSize()), "the kept size equals a fresh measurement");
            check(before.equals(combo.getPreferredSize()), "the preferred size is unchanged");

            // an editable combo still measures again (its editor shows the selection)
            combo.setEditable(true);
            combo.getBaseline(combo.getWidth(), combo.getHeight());
            renderer.calls = 0;
            combo.setSelectedIndex(18);
            combo.getBaseline(combo.getWidth(), combo.getHeight());
            check(renderer.calls >= ITEMS, "an editable combo measures its items again, got " + renderer.calls);
            checkSelectedItemRenderer();
            checkShortSelectedItem();
            checkRemovedEditor();
        });
        System.out.println("PASSED");
    }

    /* as in JDK 21, an item changed in place is measured again after a selection change */
    static void checkChangedInPlace() {
        StringBuilder[] items = {new StringBuilder("a"), new StringBuilder("b"),
                new StringBuilder("c")};
        JComboBox<StringBuilder> combo = new JComboBox<>(new DefaultComboBoxModel<>(items));
        DisplaySize ui = new DisplaySize();
        combo.setUI(ui);
        int width = ui.getDisplaySize().width;
        items[2].append(" is now much wider than the others");
        combo.setSelectedIndex(1);
        int after = ui.getDisplaySize().width;
        check(after > width, "an item changed in place is measured again: " + after);
    }

    /* gives the selected item of the model more space above its text than the others */
    static final class Marking extends DefaultListCellRenderer {
        final DefaultComboBoxModel<String> model;

        Marking(DefaultComboBoxModel<String> model) {
            this.model = model;
        }

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                boolean selected, boolean focus) {
            super.getListCellRendererComponent(list, value, index, selected, focus);
            boolean marked = "b".equals(value) && "b".equals(model.getSelectedItem());
            setBorder(new EmptyBorder(marked ? 12 : 1, 1, 1, 1));
            return this;
        }
    }

    static void checkSelectedItemRenderer() {
        DefaultComboBoxModel<String> model =
                new DefaultComboBoxModel<>(new String[] {"a", "b", "", "c"});
        JComboBox<String> combo = new JComboBox<>(model);
        combo.setRenderer(new Marking(model));
        for (String item : new String[] {"c", "b", "a", "", null, "b", "c"}) {
            model.setSelectedItem(item);
            JComboBox<String> fresh = new JComboBox<>(model);
            fresh.setRenderer(new Marking(model));
            int baseline = combo.getBaseline(100, 50);
            int expected = fresh.getBaseline(100, 50);
            check(baseline == expected,
                    "baseline for " + item + ": " + baseline + ", expected " + expected);
            check(combo.getBaselineResizeBehavior() == fresh.getBaselineResizeBehavior(),
                    "baseline resize behavior for " + item);
        }
    }

    /* the largest item is shown small while it is selected; the others stay as they are */
    static void checkShortSelectedItem() {
        DefaultComboBoxModel<String> model =
                new DefaultComboBoxModel<>(new String[] {"a", "wide", "b", "high"});
        JComboBox<String> combo = new JComboBox<>(model);
        combo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                boolean marked = value.equals(model.getSelectedItem());
                setVerticalAlignment(TOP); // one baseline for all
                setPreferredSize(new Dimension(value.equals("wide") && !marked ? 200 : 50,
                        value.equals("high") && !marked ? 60 : 20));
                return this;
            }
        });
        DisplaySize ui = new DisplaySize();
        combo.setUI(ui);
        for (String item : new String[] {"a", "wide", "b", "high", "a", "high", "wide"}) {
            model.setSelectedItem(item);
            Dimension size = ui.getDisplaySize();
            check(size.width == (item.equals("wide") ? 50 : 200)
                    && size.height == (item.equals("high") ? 20 : 60),
                    "size for " + item + ": " + size);
        }
    }

    /* the size that was measured with an editor does not outlive the next selection */
    static void checkRemovedEditor() {
        String[] items = {"high", "wide item", "c", "d"};
        JComboBox<String> combo = new JComboBox<>(items);
        combo.setEditable(true);
        combo.getBaseline(100, 50);
        combo.setEditable(false);
        combo.setSelectedIndex(2);
        JComboBox<String> fresh = new JComboBox<>(items);
        fresh.setSelectedIndex(2);
        Dimension size = combo.getPreferredSize();
        check(size.equals(fresh.getPreferredSize()),
                "size without editor: " + size + ", expected " + fresh.getPreferredSize());
    }

    static final class DisplaySize extends BasicComboBoxUI {
        @Override
        protected Dimension getDisplaySize() {
            return super.getDisplaySize();
        }
    }

    static void check(boolean condition, String message) {
        if (!condition) {
            throw new RuntimeException(message);
        }
    }
}
