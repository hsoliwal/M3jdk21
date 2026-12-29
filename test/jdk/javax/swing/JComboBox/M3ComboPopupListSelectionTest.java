/*
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others
 */

/*
 * @test
 * @summary With -Dm3.swing.viewport=true a selection change of a JComboBox
 *          does not make its popup list measure every cell again; the list
 *          keeps the same cell bounds (every-widget D). The list is painted
 *          again, and measured again when the renderer gives the selected item
 *          another size. Without the switch the list measures every cell
 *          again, as in JDK 21, also an item that was changed in place.
 * @run main/othervm -Djava.awt.headless=true M3ComboPopupListSelectionTest
 * @run main/othervm -Djava.awt.headless=true -Dm3.swing.viewport=true
 *      M3ComboPopupListSelectionTest
 */

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Rectangle;

import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.ComboPopup;

public class M3ComboPopupListSelectionTest {

    static final int ITEMS = 20_000;

    static final boolean VIEWPORT = Boolean.getBoolean("m3.swing.viewport");

    /* counts the renderer calls of the popup list (cell indexes; the combo's display size asks with -1) */
    static final class Counting extends DefaultListCellRenderer {
        int calls;

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected,
                boolean focus) {
            if (index >= 0) {
                calls++;
            }
            return super.getListCellRendererComponent(list, value, index, selected, focus);
        }
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String[] items = new String[ITEMS];
            for (int i = 0; i < ITEMS; i++) {
                items[i] = "item " + i;
            }
            JComboBox<String> combo = new JComboBox<>(items);
            Counting renderer = new Counting();
            combo.setRenderer(renderer);
            JList<?> list = ((ComboPopup) combo.getAccessibleContext().getAccessibleChild(0)).getList();
            combo.setSelectedIndex(3);
            Rectangle before = list.getCellBounds(17, 17);

            renderer.calls = 0;
            combo.setSelectedIndex(17);
            Rectangle after = list.getCellBounds(17, 17);
            System.out.println("popup list renderer calls for a selection change: " + renderer.calls);
            check(list.getSelectedIndex() == 17, "the popup list follows the selection");
            check(before.equals(after), "the cell bounds are unchanged: " + before + " / " + after);
            if (VIEWPORT) {
                check(renderer.calls < 100,
                        "a selection change measures no list cell again, got " + renderer.calls);
            } else {
                check(renderer.calls >= ITEMS,
                        "a selection change measures every cell again, got " + renderer.calls);
                checkChangedInPlace();
            }

            // a real content change still measures again
            renderer.calls = 0;
            combo.insertItemAt("a new first item that is much wider than the others", 0);
            list.getCellBounds(0, 0);
            check(renderer.calls >= ITEMS, "an inserted item still measures the list, got " + renderer.calls);
            checkSelectedItemRenderer();
            checkShortSelectedItem();
        });
        System.out.println("PASSED");
    }

    /* as in JDK 21, an item changed in place is measured again at the next selection change */
    static void checkChangedInPlace() {
        StringBuilder[] items = {new StringBuilder("a"), new StringBuilder("b"),
                new StringBuilder("c")};
        DefaultComboBoxModel<StringBuilder> model = new DefaultComboBoxModel<>(items);
        JList<StringBuilder> list = new JList<>(model);
        int width = list.getPreferredSize().width;
        items[2].append(" is now much wider than the others");
        model.setSelectedItem(items[1]);
        int after = list.getPreferredSize().width;
        check(after > width, "an item changed in place is measured again: " + after);
    }

    /* shows the selected item of the model larger than the others */
    static final class Marking extends DefaultListCellRenderer {
        final DefaultComboBoxModel<String> model;

        Marking(DefaultComboBoxModel<String> model) {
            this.model = model;
        }

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value,
                int index, boolean selected, boolean focus) {
            super.getListCellRendererComponent(list, value, index, selected, focus);
            boolean marked = value.equals(model.getSelectedItem());
            setPreferredSize(marked ? new Dimension(200, 40) : new Dimension(50, 20));
            return this;
        }
    }

    static void checkSelectedItemRenderer() {
        DefaultComboBoxModel<String> model =
                new DefaultComboBoxModel<>(new String[] {"a", "b", "c", "d"});
        int[] repaints = new int[1];
        JList<String> list = new JList<>(model) {
            @Override
            public void repaint() {
                repaints[0]++;
                super.repaint();
            }
        };
        list.setCellRenderer(new Marking(model));
        for (String item : new String[] {"b", "d", null, "c", "x", "a"}) {
            list.setSize(list.getPreferredSize());
            repaints[0] = 0;
            model.setSelectedItem(item);
            check(repaints[0] > 0, "the list is painted again for " + item);
            JList<String> fresh = new JList<>(model);
            fresh.setCellRenderer(new Marking(model));
            check(list.getPreferredSize().equals(fresh.getPreferredSize()), "size for " + item);
            for (int i = 0; i < model.getSize(); i++) {
                Rectangle expected = fresh.getCellBounds(i, i);
                Rectangle actual = list.getCellBounds(i, i);
                check(expected.height == actual.height && expected.y == actual.y,
                        "cell " + i + " for " + item + ": " + actual + ", expected " + expected);
            }
        }
    }

    /* the widest item is shown short while it is selected; the others stay as they are. One item
     * is shown higher: that changes all rows of a list with several columns. */
    static void checkShortSelectedItem() {
        DefaultComboBoxModel<String> model =
                new DefaultComboBoxModel<>(new String[] {"a", "long", "b", "medium"});
        DefaultListCellRenderer renderer = new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                boolean isMarked = value.equals(model.getSelectedItem());
                boolean isLong = value.equals("long") && !isMarked;
                setPreferredSize(new Dimension(
                        isLong ? 200 : value.equals("medium") ? 100 : 50,
                        value.equals("b") && isMarked ? 60 : 20));
                return this;
            }
        };
        JList<String> list = new JList<>(model);
        list.setCellRenderer(renderer);
        for (String item : new String[] {"a", "long", "b", "medium", "long", "medium"}) {
            model.setSelectedItem(item);
            int width = list.getPreferredSize().width;
            check(width == (item.equals("long") ? 100 : 200), "width for " + item + ": " + width);
        }
        list.setLayoutOrientation(JList.HORIZONTAL_WRAP);
        for (String item : new String[] {"a", "b", "medium", "b"}) {
            model.setSelectedItem(item);
            int height = list.getCellBounds(0, 0).height;
            check(height == (item.equals("b") ? 60 : 20), "height for " + item + ": " + height);
        }
    }

    static void check(boolean condition, String message) {
        if (!condition) {
            throw new RuntimeException(message);
        }
    }
}
