/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Virtual models keep only the rows near the viewport, ask a source that failed again, and
 *          the binding paints rows that were filled after the viewport had moved; a shorter list
 *          costs work for the rows it held, not for its length; closing one of them leaves the
 *          memory thresholds of the others and of the application
 * @modules java.desktop/jdk.m3.swing.viewport
 *          java.desktop/jdk.m3.swing.viewport.engine.residency
 * @run main/othervm -Djava.awt.headless=true VirtualRowsTest
 * @run main/othervm -Djava.awt.headless=true -Dm3.swing.viewport=true VirtualRowsTest
 */

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import jdk.m3.swing.viewport.M3PackedTable;
import jdk.m3.swing.viewport.M3TextSource;
import jdk.m3.swing.viewport.M3ViewportBinding;
import jdk.m3.swing.viewport.M3VirtualListModel;
import jdk.m3.swing.viewport.M3VirtualTableModel;
import jdk.m3.swing.viewport.M3VirtualTreeModel;
import jdk.m3.swing.viewport.engine.residency.ItemResidency;
import jdk.m3.swing.viewport.engine.residency.ItemSwapPressure;

public class VirtualRowsTest {
    private static int checks;

    private static void same(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    /** Fails while {@code broken} is the row asked for. */
    private static final class Source implements M3TextSource {
        private int broken = -1;

        @Override
        public String text(int row, int column) {
            if (row == broken) {
                throw new IllegalStateException("row " + row);
            }
            return "r" + row + "c" + column;
        }
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            failedReadIsRepeated();
            failedViewportIsRepeated();
            lastRowsOfHugeModels();
            hugeListShrinks();
            treeTakesWholeRange();
            bindingPaintsFilledRows();
            paintTouchesVisibleRows();
        });
        thresholdsOfOthersStay();
        System.out.println("checks " + checks);
    }

    private static void failing(Runnable task) {
        try {
            task.run();
        } catch (IllegalStateException expected) {
            return;
        }
        throw new AssertionError("the failure of the source was lost");
    }

    private static void failedReadIsRepeated() {
        Source source = new Source();
        M3VirtualListModel model = new M3VirtualListModel(10, source);
        source.broken = 3;
        failing(() -> model.getElementAt(3));
        source.broken = -1;
        same("r3c0", model.getElementAt(3), "row whose first read failed");
        model.close();
    }

    private static void failedViewportIsRepeated() {
        Source source = new Source();
        M3VirtualTableModel model = new M3VirtualTableModel(new String[] {"a", "b"}, 100, source);
        source.broken = 3;
        failing(() -> model.setViewport(0, 8, 0));
        source.broken = -1;
        for (int row = 0; row < 8; row++) {
            same("r" + row + "c1", model.getValueAt(row, 1), "read after a failed viewport");
        }
        model.invalidateRows(0, 8);
        source.broken = 3;
        failing(() -> model.setViewport(0, 8, 0));
        source.broken = -1;
        model.setViewport(0, 8, 0);
        char[] text = new char[16];
        for (int row = 0; row < 8; row++) {
            same(4, model.cellChars(row, 1, text), "row " + row + " filled by the next viewport");
        }
        model.close();
    }

    private static void lastRowsOfHugeModels() {
        int rows = Integer.MAX_VALUE - 1;
        M3VirtualTableModel model = new M3VirtualTableModel(new String[] {"a"}, rows, new Source());
        model.setViewport(rows - 5, 20, 1000);
        same("r" + (rows - 1) + "c0", model.getValueAt(rows - 1, 0), "last row");
        same(1005L, model.fills(), "rows filled at the end of a huge model");
        model.close();
    }

    private static void hugeListShrinks() {
        M3VirtualListModel model = new M3VirtualListModel(Integer.MAX_VALUE - 1, new Source());
        model.setViewport(50, 10, 0);
        model.setViewport(1_000_000_000, 10, 0);
        same(20L, model.fills(), "rows filled");
        long cpu = ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();
        model.setSize(55);
        cpu = ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime() - cpu;
        same(true, cpu < 500_000_000, "a shorter list took " + cpu + " ns of processor time");
        same("r54c0", model.getElementAt(54), "last row of the shorter list");
        same(20L, model.fills(), "rows that stay are not filled again");
        model.setSize(60);
        same("r57c0", model.getElementAt(57), "row of the longer list");
        same(21L, model.fills(), "a removed row is filled again");
        model.close();
    }

    private static void treeTakesWholeRange() {
        M3VirtualTreeModel model = new M3VirtualTreeModel(new int[] {40}, "root", new Source());
        model.setViewportRows(0, Integer.MAX_VALUE, 5);
        same(40L, model.fills(), "every row of a small tree");
        model.setViewportRows(30, 5, Integer.MAX_VALUE);
        same("r39c0", model.getChild(model.getRoot(), 39).toString(), "last tree row");
        model.close();
    }

    /** A table that counts as showing and remembers which rows it was asked to paint again. */
    private static final class Shown extends JTable {
        private static final long serialVersionUID = 1L;
        private final transient List<Rectangle> repaints = new ArrayList<>();

        Shown(M3VirtualTableModel model) {
            super(model);
        }

        @Override
        public boolean isShowing() {
            return true;
        }

        @Override
        public void repaint(long tm, int x, int y, int width, int height) {
            if (repaints != null) {
                repaints.add(new Rectangle(x, y, width, height));
            }
        }
    }

    /**
     * A viewport that copies pixels paints the uncovered rows before its listeners run. Rows that
     * the model receives only then have to be painted once more.
     */
    private static void bindingPaintsFilledRows() {
        M3VirtualTableModel model =
                new M3VirtualTableModel(new String[] {"a"}, 100_000, new Source());
        Shown table = new Shown(model);
        table.setSize(table.getPreferredSize());
        JViewport viewport = new JViewport();
        viewport.setView(table);
        viewport.setSize(200, 160);
        viewport.doLayout();
        M3ViewportBinding binding = M3ViewportBinding.install(table, 4, model::setViewport);
        table.repaints.clear();
        viewport.setViewPosition(new Point(0, 16 * 2));
        same(false, covers(table, 11), "rows of the margin were already there");
        viewport.setViewPosition(new Point(0, 16 * 5000));
        same(true, covers(table, 5000), "first row after a jump is painted again");
        same(true, covers(table, 5009), "last row after a jump is painted again");
        table.repaints.clear();
        model.invalidateRows(5000, 5002);
        table.repaints.clear();
        binding.sync();
        same(true, covers(table, 5001), "rows filled again are painted again");
        binding.close();
        model.close();
    }

    private static boolean covers(JTable table, int row) {
        Rectangle cell = table.getCellRect(row, 0, true);
        for (Rectangle r : ((Shown) table).repaints) {
            if (r.intersects(0, cell.y, 1, cell.height)) {
                return true;
            }
        }
        return false;
    }

    private static void paintTouchesVisibleRows() {
        M3VirtualTableModel model =
                new M3VirtualTableModel(new String[] {"a", "b"}, 1_000_000, new Source());
        M3PackedTable table = new M3PackedTable(model);
        table.setSize(table.getPreferredSize());
        JViewport viewport = new JViewport();
        viewport.setView(table);
        viewport.setSize(new Dimension(200, 160));
        viewport.doLayout();
        viewport.setViewPosition(new Point(0, table.getRowHeight() * 900_000));
        model.setViewport(900_000, 11, 4);
        paint(viewport);
        same(19L, model.fills(), "rows filled for one viewport");
        same(0L, model.materializedDuringPaint(), "rows filled by paint");
        same(19, model.stat(ItemResidency.STAT_MATERIALIZED), "rows held");
        model.close();
    }

    private static void paint(JComponent c) {
        BufferedImage image =
                new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        c.paint(g);
        g.dispose();
    }

    private static List<Long> thresholds() {
        List<Long> all = new ArrayList<>();
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            all.add(pool.isCollectionUsageThresholdSupported()
                    ? pool.getCollectionUsageThreshold() : -1L);
        }
        return all;
    }

    private static void thresholdsOfOthersStay() {
        List<Long> before = thresholds();
        ItemSwapPressure first = ItemSwapPressure.system(null);
        List<Long> armed = thresholds();
        same(false, before.equals(armed), "no thresholds set");
        ItemSwapPressure second = ItemSwapPressure.system(null);
        first.close();
        first.close();
        same(armed, thresholds(), "thresholds while a second source is open");
        ItemSwapPressure third = ItemSwapPressure.system(null);
        second.close();
        same(armed, thresholds(), "thresholds while a third source is open");
        third.close();
        same(before, thresholds(), "thresholds after the last source");

        ItemSwapPressure early = ItemSwapPressure.system(null);
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.isCollectionUsageThresholdSupported()) {
                pool.setCollectionUsageThreshold(0); // by the application
            }
        }
        ItemSwapPressure late = ItemSwapPressure.system(null);
        early.close();
        same(armed, thresholds(), "thresholds that were set again");
        late.close();
        same(before, thresholds(), "thresholds after the late source");

        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() == MemoryType.HEAP && pool.isCollectionUsageThresholdSupported()) {
                ItemSwapPressure source = ItemSwapPressure.system(null);
                pool.setCollectionUsageThreshold(12345);
                source.close();
                same(12345L, pool.getCollectionUsageThreshold(), "threshold of the application");
                ItemSwapPressure.system(null).close();
                same(12345L, pool.getCollectionUsageThreshold(), "threshold set before");
                pool.setCollectionUsageThreshold(0);
            }
        }
        same(before, thresholds(), "thresholds at the end");
    }
}
