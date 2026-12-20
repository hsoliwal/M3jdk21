/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Packed table and list models keep long text, and a listener that reads the model while
 *          an event is delivered always finds the rows the event is about, in batches too
 * @modules java.desktop/jdk.m3.swing.viewport
 * @run main/othervm -Djava.awt.headless=true PackedModelEventsTest
 */

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import javax.swing.JTable;
import javax.swing.ListModel;
import javax.swing.event.ListDataEvent;
import javax.swing.event.ListDataListener;
import javax.swing.event.TableModelEvent;
import javax.swing.table.DefaultTableModel;
import jdk.m3.swing.viewport.M3PackedListModel;
import jdk.m3.swing.viewport.M3PackedTableModel;

public class PackedModelEventsTest {
    private static int checks;

    private static void same(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    public static void main(String[] args) {
        overwriteLongText();
        overwriteRandomText();
        for (int seed = 0; seed < 60; seed++) {
            tableFollowsEvents(seed);
            listFollowsEvents(seed);
        }
        sortedTableTakesBatch();
        batchEventsStayTogether();
        System.out.println("checks " + checks);
    }

    /** The second write used to copy the characters of the first one with the new length. */
    private static void overwriteLongText() {
        M3PackedTableModel model = new M3PackedTableModel(1, 1);
        for (int i = 0; i < 5; i++) {
            String text = String.valueOf((char) ('a' + i)).repeat(1000 + i);
            model.setValueAt(text, 0, 0);
            same(text, model.getValueAt(0, 0), "rewritten text " + i);
        }
    }

    private static void overwriteRandomText() {
        Random random = new Random(5);
        M3PackedTableModel packed = new M3PackedTableModel(20, 2);
        DefaultTableModel plain = new DefaultTableModel(20, 2);
        for (int step = 0; step < 4000; step++) {
            int row = random.nextInt(20);
            int column = random.nextInt(2);
            String text = random.nextInt(8) == 0 ? null : "x".repeat(random.nextInt(90)) + step;
            packed.setValueAt(text, row, column);
            plain.setValueAt(text, row, column);
            if (random.nextInt(40) == 0) {
                packed.removeRow(row);
                plain.removeRow(row);
                packed.addRow(new Object[] {text, "new"});
                plain.addRow(new Object[] {text, "new"});
            }
        }
        same(plain.getDataVector().toString(), rows(packed).toString(), "random writes");
    }

    private static List<List<Object>> rows(M3PackedTableModel model) {
        List<List<Object>> rows = new ArrayList<>();
        for (int r = 0; r < model.getRowCount(); r++) {
            rows.add(row(model, r));
        }
        return rows;
    }

    private static List<Object> row(M3PackedTableModel model, int row) {
        List<Object> cells = new ArrayList<>();
        for (int c = 0; c < model.getColumnCount(); c++) {
            cells.add(model.getValueAt(row, c));
        }
        return cells;
    }

    /** Keeps a copy of the rows from the events alone, as a view does. */
    private static void tableFollowsEvents(int seed) {
        Random random = new Random(seed);
        M3PackedTableModel model = new M3PackedTableModel(3, 2);
        List<List<Object>> copy = rows(model);
        model.addTableModelListener(e -> {
            if (e.getFirstRow() == TableModelEvent.HEADER_ROW) {
                copy.clear();
                copy.addAll(rows(model));
                return;
            }
            for (int r = e.getFirstRow(); r <= e.getLastRow(); r++) {
                switch (e.getType()) {
                    case TableModelEvent.INSERT -> copy.add(r, row(model, r));
                    case TableModelEvent.DELETE -> copy.remove(e.getFirstRow());
                    default -> copy.set(r, row(model, r));
                }
            }
            same(model.getRowCount(), copy.size(), "row count while the event is delivered");
        });
        for (int step = 0; step < 40; step++) {
            boolean batch = random.nextInt(4) != 0;
            if (batch) {
                model.beginBatch();
            }
            for (int op = 1 + random.nextInt(6); op > 0; op--) {
                change(model, random, seed + "/" + step + "/" + op);
            }
            if (batch) {
                model.endBatch();
            }
            same(rows(model), copy, "table copy, seed " + seed + " step " + step);
        }
    }

    private static void change(M3PackedTableModel model, Random random, String text) {
        int rows = model.getRowCount();
        Object[] data = {text, random.nextInt()};
        switch (random.nextInt(rows == 0 ? 3 : 9)) {
            case 0 -> model.addRow(data);
            case 1 -> model.insertRow(random.nextInt(rows + 1), data);
            case 2 -> model.setRowCount(random.nextInt(8));
            case 3, 4 -> model.setValueAt(text, random.nextInt(rows), random.nextInt(2));
            case 5 -> model.removeRow(random.nextInt(rows));
            case 6 -> model.moveRow(0, 0, random.nextInt(rows));
            case 7 -> model.setColumnIdentifiers(new Object[] {text, "b"});
            default -> model.removeRow(rows - 1);
        }
    }

    private static void listFollowsEvents(int seed) {
        Random random = new Random(seed);
        M3PackedListModel<String> model = new M3PackedListModel<>();
        List<String> copy = new ArrayList<>();
        model.addListDataListener(new ListDataListener() {
            @Override
            public void intervalAdded(ListDataEvent e) {
                for (int i = e.getIndex0(); i <= e.getIndex1(); i++) {
                    copy.add(i, model.get(i));
                }
                same(model.getSize(), copy.size(), "size while elements are added");
            }

            @Override
            public void intervalRemoved(ListDataEvent e) {
                copy.subList(e.getIndex0(), e.getIndex1() + 1).clear();
                same(model.getSize(), copy.size(), "size while elements are removed");
            }

            @Override
            public void contentsChanged(ListDataEvent e) {
                for (int i = e.getIndex0(); i <= e.getIndex1(); i++) {
                    copy.set(i, model.get(i));
                }
            }
        });
        for (int step = 0; step < 40; step++) {
            model.beginBatch();
            for (int op = 1 + random.nextInt(6); op > 0; op--) {
                change(model, random, seed + "/" + step + "/" + op);
            }
            model.endBatch();
            same(elements(model), copy, "list copy, seed " + seed + " step " + step);
        }
    }

    private static List<String> elements(ListModel<String> model) {
        List<String> all = new ArrayList<>();
        for (int i = 0; i < model.getSize(); i++) {
            all.add(model.getElementAt(i));
        }
        return all;
    }

    private static void change(M3PackedListModel<String> model, Random random, String text) {
        int size = model.getSize();
        switch (random.nextInt(size == 0 ? 3 : 9)) {
            case 0 -> model.addElement(text);
            case 1 -> model.add(random.nextInt(size + 1), text);
            case 2 -> model.addAll(random.nextInt(size + 1), List.of(text, text + "+"));
            case 3, 4 -> model.set(random.nextInt(size), text);
            case 5 -> model.remove(random.nextInt(size));
            case 6 -> model.removeRange(size / 2, size - 1);
            case 7 -> model.setSize(random.nextInt(8));
            default -> model.clear();
        }
    }

    /** The sorter throws when it is told of a row that is no longer there. */
    private static void sortedTableTakesBatch() {
        M3PackedTableModel model = new M3PackedTableModel(new Object[] {"a"}, 0);
        model.addRow(new Object[] {"b"});
        JTable table = new JTable(model);
        table.setAutoCreateRowSorter(true);
        model.beginBatch();
        model.addRow(new Object[] {"c"});
        model.removeRow(0);
        model.insertRow(0, new Object[] {"d"});
        model.setValueAt("e", 1, 0);
        model.endBatch();
        table.getRowSorter().toggleSortOrder(0);
        same(2, table.getRowCount(), "sorted rows");
        same("d", table.getValueAt(0, 0), "first sorted row");
        same("e", table.getValueAt(1, 0), "second sorted row");
    }

    /** Adjacent changes still arrive as one event. */
    private static void batchEventsStayTogether() {
        M3PackedTableModel model = new M3PackedTableModel(2, 1);
        List<String> events = new ArrayList<>();
        model.addTableModelListener(e ->
                events.add(e.getType() + ":" + e.getFirstRow() + "-" + e.getLastRow()));
        model.beginBatch();
        for (int i = 0; i < 100; i++) {
            model.addRow(new Object[] {i});
        }
        model.setValueAt("x", 5, 0);
        model.setValueAt("y", 9, 0);
        model.endBatch();
        same(List.of("1:2-101", "0:5-9"), events, "merged events");
    }
}
