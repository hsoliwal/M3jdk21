/*
 * @test
 * @summary M3Grid.readObject accepts any non-null lane array when the matching count is 0, including an
 *          empty one; the next add then "grows" it with length * 2 == 0 and stores out of bounds
 *          (ArrayIndexOutOfBoundsException). The stream is produced by serializing a grid whose lanes were
 *          replaced by empty arrays, which is byte-for-byte what a hand-written stream can carry.
 * @modules java.desktop/jdk.m3.swing.widgets:open
 * @run main/othervm -Djava.awt.headless=true M3GridZeroLengthLaneAfterDeserialization span
 * @run main/othervm -Djava.awt.headless=true M3GridZeroLengthLaneAfterDeserialization rowgroup
 * @run main/othervm -Djava.awt.headless=true M3GridZeroLengthLaneAfterDeserialization colgroup
 * @run main/othervm -Djava.awt.headless=true M3GridZeroLengthLaneAfterDeserialization ancestor
 */
/* SPDX-License-Identifier: Apache-2.0 */
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Field;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;
import jdk.m3.swing.widgets.M3Grid;

public class M3GridZeroLengthLaneAfterDeserialization {
    public static void main(String[] args) throws Exception {
        String scenario = args[0];
        Throwable[] failure = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                run(scenario);
            } catch (Throwable t) {
                failure[0] = t;
            }
        });
        if (failure[0] != null) throw new AssertionError(scenario + ": " + failure[0], failure[0]);
        System.out.println("PASS " + scenario);
    }

    static void run(String scenario) throws Exception {
        M3Grid grid = new M3Grid(new DefaultTableModel(10, 6));
        switch (scenario) {
            case "span" -> set(grid, "spanLanes", new int[0]);
            case "rowgroup" -> { set(grid, "groupLanes", new int[0]); set(grid, "groupLabels", new String[0]); }
            case "colgroup" -> {
                set(grid, "columnGroupLanes", new int[0]); set(grid, "columnGroupLabels", new String[0]);
                set(grid, "columnGroupSummary", new int[0]); set(grid, "columnGroupCollapsed", new boolean[0]);
                set(grid, "columnGroupOwners", new TableColumn[0][]);
            }
            case "ancestor" -> { set(grid, "ancestorGroupLanes", new int[0]); set(grid, "ancestorGroupTitles", new String[0]); }
            default -> throw new IllegalArgumentException(scenario);
        }
        M3Grid copy = roundTrip(grid); // readObject accepts the empty lanes (counts are 0)
        switch (scenario) {
            case "span" -> { copy.setCellSpan(0, 0, 2, 2); check(copy.getCellSpanCount() == 1, "spans"); }   // M3Grid.java:1192
            case "rowgroup" -> { copy.addRowGroup(0, 3, "g"); check(copy.getRowGroupCount() == 1, "row groups"); } // :749/750
            case "colgroup" -> { copy.setColumnGroup(0, 2, "c"); check(copy.getColumnGroupCount() == 1, "column groups"); } // :376-380
            case "ancestor" -> {
                copy.setColumnGroup(0, 2, "a");
                copy.setColumnGroup(2, 2, "b");
                copy.setColumnGroupAncestor(1, 0, 4, "ab"); // :217/218
                check(copy.getColumnAncestorGroupCount() == 1, "ancestors");
            }
            default -> throw new IllegalArgumentException(scenario);
        }
    }

    static void set(Object target, String name, Object value) throws Exception {
        Field f = M3Grid.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    static M3Grid roundTrip(M3Grid grid) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(grid);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (M3Grid) in.readObject();
        }
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
