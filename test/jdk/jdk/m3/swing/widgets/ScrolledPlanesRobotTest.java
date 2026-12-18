/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @key headful
 * @summary After a scroll the screen shows what a full paint shows, for frozen columns, pinned
 *          rows, row group titles and a virtual table; the arrow of a selector closes its popup,
 *          Escape belongs to the window while no popup is shown, and the text of a table selector
 *          follows its table
 * @modules java.desktop/jdk.m3.swing.viewport
 *          java.desktop/jdk.m3.swing.widgets
 * @run main/othervm -Dsun.java2d.uiScale=1 ScrolledPlanesRobotTest
 */

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableModel;
import javax.swing.table.TableRowSorter;
import jdk.m3.swing.viewport.M3PackedTable;
import jdk.m3.swing.viewport.M3ViewportBinding;
import jdk.m3.swing.viewport.M3VirtualTableModel;
import jdk.m3.swing.widgets.M3Grid;
import jdk.m3.swing.widgets.M3TableCombo;

public class ScrolledPlanesRobotTest {
    private static Robot robot;
    private static JFrame frame;

    public static void main(String[] args) throws Exception {
        robot = new Robot();
        robot.setAutoDelay(20);
        try {
            gridPlanes();
            virtualTable();
            selectorPopup();
            selectorText();
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (frame != null) {
                    frame.dispose();
                }
            });
        }
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static <T> T edt(Callable<T> task) throws Exception {
        FutureTask<T> future = new FutureTask<>(task);
        SwingUtilities.invokeAndWait(future);
        return future.get();
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 4; i++) {
            robot.waitForIdle();
            SwingUtilities.invokeAndWait(() -> { });
        }
        Toolkit.getDefaultToolkit().sync();
        robot.delay(200);
    }

    private static void show(JComponent content) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            if (frame != null) {
                frame.dispose();
            }
            frame = new JFrame();
            frame.setUndecorated(true);
            frame.add(content);
            frame.setBounds(50, 50, 400, 300);
            frame.setVisible(true);
        });
        settle();
    }

    private static void run(Runnable change) throws Exception {
        SwingUtilities.invokeAndWait(change);
        settle();
    }

    private static void scroll(JScrollPane pane, int x, int y) throws Exception {
        run(() -> pane.getViewport().setViewPosition(new Point(x, y)));
    }

    /** Compares the screen with a paint of the whole component. */
    private static void screenIsCurrent(JComponent component, String what) throws Exception {
        Rectangle area = edt(() -> new Rectangle(component.getLocationOnScreen(),
                component.getSize()));
        BufferedImage screen = robot.createScreenCapture(area);
        BufferedImage full = edt(() -> {
            BufferedImage image = new BufferedImage(
                    area.width, area.height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            component.paint(g);
            g.dispose();
            return image;
        });
        int wrong = 0;
        for (int y = 0; y < area.height; y++) {
            for (int x = 0; x < area.width; x++) {
                if (screen.getRGB(x, y) << 8 != full.getRGB(x, y) << 8) {
                    wrong++;
                }
            }
        }
        same(0, wrong, "old pixels, " + what);
    }

    private static void gridPlanes() throws Exception {
        M3Grid grid = edt(() -> {
            DefaultTableModel model = new DefaultTableModel(200, 12);
            for (int row = 0; row < 200; row++) {
                for (int column = 0; column < 12; column++) {
                    model.setValueAt(row + ":" + column, row, column);
                }
            }
            M3Grid table = new M3Grid(model);
            table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            return table;
        });
        JScrollPane pane = edt(() -> new JScrollPane(grid));
        show(pane);
        screenIsCurrent(pane, "first paint"); // the desktop must show plain colours at all
        scroll(pane, 60, 33);
        screenIsCurrent(pane, "plain grid");
        run(() -> grid.setFrozenColumnCount(2));
        scroll(pane, 100, 33);
        screenIsCurrent(pane, "frozen columns, scrolled right");
        scroll(pane, 100, 80);
        screenIsCurrent(pane, "frozen columns, scrolled down");
        run(() -> {
            grid.setFrozenColumnCount(0);
            grid.setPinnedRowCounts(2, 1);
        });
        scroll(pane, 130, 400);
        screenIsCurrent(pane, "pinned rows");
        run(() -> {
            grid.setPinnedRowCounts(0, 0);
            grid.addRowGroup(3, 9, "Group");
        });
        scroll(pane, 0, 0);
        scroll(pane, 40, 0);
        screenIsCurrent(pane, "row group title");
    }

    private static void virtualTable() throws Exception {
        M3VirtualTableModel model = edt(() -> new M3VirtualTableModel(
                new String[] {"c"}, 100_000, (row, column) -> "row " + row));
        JTable table = edt(() -> new M3PackedTable(model));
        JScrollPane pane = edt(() -> new JScrollPane(table));
        show(pane);
        run(() -> {
            M3ViewportBinding.install(table, 4, model::setViewport);
            table.repaint();
        });
        screenIsCurrent(pane, "virtual table");
        scroll(pane, 0, table.getRowHeight() * 10);
        screenIsCurrent(pane, "virtual table, ten rows on");
        scroll(pane, 0, table.getRowHeight() * 60_000);
        screenIsCurrent(pane, "virtual table, far on");
        same("row 60001", edt(() -> table.getValueAt(60_001, 0)).toString(), "value far on");
    }

    private static void selectorPopup() throws Exception {
        AtomicInteger escapes = new AtomicInteger();
        M3TableCombo combo = edt(() -> new M3TableCombo(
                new DefaultTableModel(new Object[][] {{"a"}, {"b"}}, new Object[] {"n"})));
        JPanel panel = edt(() -> new JPanel(new BorderLayout()));
        run(() -> {
            panel.add(combo, BorderLayout.NORTH);
            panel.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                    .put(KeyStroke.getKeyStroke("ESCAPE"), "window");
            panel.getActionMap().put("window", new AbstractAction() {
                private static final long serialVersionUID = 1L;

                @Override
                public void actionPerformed(ActionEvent e) {
                    escapes.incrementAndGet();
                }
            });
        });
        show(panel);
        Component arrow = combo.getComponent(1);
        Point at = edt(arrow::getLocationOnScreen);
        robot.mouseMove(at.x + 5, at.y + 5);
        for (int click = 1; click <= 4; click++) {
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
            settle();
            same(click % 2 == 1, edt(combo::isPopupVisible), "popup after click " + click);
        }
        run(() -> combo.getTextField().requestFocusInWindow());
        same(true, edt(() -> combo.getTextField().isFocusOwner()), "focus in the text field");
        escape();
        same(1, escapes.get(), "Escape without a popup reaches the window");
        run(() -> combo.setPopupVisible(true));
        escape();
        same(false, edt(combo::isPopupVisible), "popup after Escape");
        same(1, escapes.get(), "Escape that closed the popup");
    }

    private static void escape() throws Exception {
        robot.keyPress(KeyEvent.VK_ESCAPE);
        robot.keyRelease(KeyEvent.VK_ESCAPE);
        settle();
    }

    private static void selectorText() throws Exception {
        DefaultTableModel model = new DefaultTableModel(
                new Object[][] {{"a"}, {"b"}, {"c"}}, new Object[] {"n"});
        M3TableCombo combo = edt(() -> {
            JTable table = new JTable(model);
            TableRowSorter<TableModel> sorter = new TableRowSorter<>(model);
            table.setRowSorter(sorter);
            sorter.setSortKeys(List.of(new RowSorter.SortKey(0, SortOrder.DESCENDING)));
            M3TableCombo selector = new M3TableCombo(table);
            selector.selectModelRow(1);
            return selector;
        });
        same("b", edt(combo::getText), "text of the selected row");
        run(() -> model.removeRow(0));
        same("b", edt(combo::getText), "text after another row was removed");
        run(() -> model.setValueAt("bb", 0, 0));
        same("bb", edt(combo::getText), "text after the value changed");
    }
}
