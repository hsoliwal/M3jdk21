/*
 * @test
 * @summary A grouped M3Grid header holds its accessible child count at Integer.MAX_VALUE
 *          when the column model reports nearly Integer.MAX_VALUE columns
 * @modules java.desktop/jdk.m3.swing.widgets
 * @run main/othervm -Djava.awt.headless=true GroupedHeaderChildCountTest
 */
/* SPDX-License-Identifier: Apache-2.0 */
import javax.accessibility.AccessibleContext;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableColumnModel;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableColumn;
import jdk.m3.swing.widgets.M3Grid;

public final class GroupedHeaderChildCountTest {
    private static int checks;
    private static int failures;

    /** Two real columns; reports {@code reported} columns once it is not negative. */
    private static final class WideColumnModel extends DefaultTableColumnModel {
        private static final long serialVersionUID = 1L;
        private int reported = -1;

        @Override public int getColumnCount() {
            return reported < 0 ? super.getColumnCount() : reported;
        }
    }

    private static void check(boolean result, String label) {
        checks++;
        if (!result) {
            failures++;
            System.out.println("failed: " + label);
        }
    }

    private static void exercise() {
        WideColumnModel columns = new WideColumnModel();
        columns.addColumn(new TableColumn(0));
        columns.addColumn(new TableColumn(1));
        M3Grid grid = new M3Grid(new DefaultTableModel(1, 2));
        grid.setAutoCreateColumnsFromModel(false);
        grid.setColumnModel(columns);
        AccessibleContext plain = grid.getTableHeader().getAccessibleContext();
        check(plain.getAccessibleChildrenCount() == 2, "ungrouped header: two leaves");
        grid.setColumnGroup(0, 2, "Both");
        JTableHeader header = grid.getTableHeader();
        AccessibleContext root = header.getAccessibleContext();
        check(root.getAccessibleChildrenCount() == 3, "two leaves and one group band");
        AccessibleContext stock = new JTableHeader(columns).getAccessibleContext();
        int[] reports = {Integer.MAX_VALUE - 2, Integer.MAX_VALUE - 1, Integer.MAX_VALUE};
        int[] expected = {Integer.MAX_VALUE - 1, Integer.MAX_VALUE, Integer.MAX_VALUE};
        for (int i = 0; i < reports.length; i++) {
            columns.reported = reports[i];
            check(stock.getAccessibleChildrenCount() == reports[i],
                    "stock header reports " + reports[i] + " leaves");
            int count = root.getAccessibleChildrenCount();
            check(count == expected[i], reports[i] + " leaves and one band: expected "
                    + expected[i] + ", got " + count);
            check(root.getAccessibleChild(0) != null, reports[i] + " leaves: first leaf");
            if (reports[i] < Integer.MAX_VALUE) {
                var band = root.getAccessibleChild(reports[i]);
                check(band != null
                        && "Both".equals(band.getAccessibleContext().getAccessibleName()),
                        reports[i] + " leaves: the band follows the leaves");
            }
        }
        columns.reported = -1;
        check(root.getAccessibleChildrenCount() == 3, "two leaves and one band again");
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(GroupedHeaderChildCountTest::exercise);
        if (failures != 0) {
            throw new AssertionError(failures + " of " + checks + " checks failed");
        }
        System.out.println("PASS checks=" + checks);
    }
}
