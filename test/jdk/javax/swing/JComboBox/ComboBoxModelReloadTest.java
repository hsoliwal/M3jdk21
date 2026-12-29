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
 */

/*
 * @test
 * @summary A combo box model that replaces its items and reports -1..-1 gets
 *          its popup list measured again
 * @run main/othervm -Djava.awt.headless=true ComboBoxModelReloadTest
 */

import java.awt.Dimension;
import java.util.List;
import javax.swing.AbstractListModel;
import javax.swing.ComboBoxModel;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.ComboPopup;

public class ComboBoxModelReloadTest {
    private static final class Reloading extends AbstractListModel<String>
            implements ComboBoxModel<String> {
        private List<String> items = List.of("a", "b");
        private Object selected;

        @Override
        public int getSize() {
            return items.size();
        }

        @Override
        public String getElementAt(int index) {
            return items.get(index);
        }

        @Override
        public Object getSelectedItem() {
            return selected;
        }

        @Override
        public void setSelectedItem(Object item) {
            selected = item;
            fireContentsChanged(this, -1, -1);
        }

        void reload(List<String> next) {
            items = next;
            fireContentsChanged(this, -1, -1);
        }
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Reloading model = new Reloading();
            JComboBox<String> combo = new JComboBox<>(model);
            combo.setRenderer((list, value, index, isSelected, hasFocus) -> {
                JLabel cell = new JLabel();
                cell.setPreferredSize(new Dimension(value == null ? 5 : 10 * value.length(), 7));
                return cell;
            });
            JList<?> list = ((ComboPopup) combo.getAccessibleContext()
                    .getAccessibleChild(0)).getList();
            check(list, 10, 2);
            model.reload(List.of("aaaa", "bb", "c", "d", "e"));
            check(list, 40, 5);
            model.reload(List.of("aaaaaa", "bb", "c", "d", "e"));
            check(list, 60, 5);
            model.reload(List.of("a"));
            check(list, 10, 1);
        });
    }

    private static void check(JList<?> list, int width, int rows) {
        Dimension size = list.getPreferredSize();
        if (!size.equals(new Dimension(width, 7 * rows))) {
            throw new RuntimeException("popup list is " + size + " for " + rows + " rows");
        }
        if (list.getCellBounds(rows - 1, rows - 1).y != 7 * (rows - 1)) {
            throw new RuntimeException("last row is at "
                    + list.getCellBounds(rows - 1, rows - 1));
        }
    }
}
