/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A string column of the packed table model refuses more rows than its int lane can
 *          hold with an OutOfMemoryError before it changes, instead of wrapping the lane length;
 *          moving rows places each row as Collections.rotate does, also where an int sum of the
 *          row and the shift would wrap
 * @modules java.desktop/jdk.m3.swing.viewport:+open
 * @run main/othervm -Djava.awt.headless=true PackedColumnRowLimitTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Objects;
import javax.swing.table.DefaultTableModel;

import jdk.m3.swing.viewport.M3PackedTableModel;

public class PackedColumnRowLimitTest {
    /** Most rows of a string column: two ints a row in an int array of at most MAX - 8. */
    private static final int STRING_ROWS = (Integer.MAX_VALUE - 8) / 2;
    private static final String REFUSAL = "required array size too large";

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws Exception {
        run("string column of 2^30 rows", PackedColumnRowLimitTest::stringColumnOfManyRows);
        run("string column grown to 2^30 rows", PackedColumnRowLimitTest::stringColumnGrown);
        run("string lane lengths", PackedColumnRowLimitTest::stringLaneLengths);
        run("rotated places", PackedColumnRowLimitTest::rotatedPlaces);
        run("moveRow as DefaultTableModel", PackedColumnRowLimitTest::movesAsDefaultTableModel);
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("PackedColumnRowLimitTest PASS checks=" + checks);
    }

    /** The first string of a column with 2^30 null rows: two ints a row do not fit an int array. */
    private static void stringColumnOfManyRows() throws Exception {
        M3PackedTableModel model = new M3PackedTableModel(1 << 30, 1);
        for (int attempt = 1; attempt <= 2; attempt++) {
            refused("setValueAt(\"x\", 0, 0), attempt " + attempt,
                    () -> model.setValueAt("x", 0, 0));
        }
        check("row count after the refusals", model.getRowCount() == 1 << 30, model.getRowCount());
        check("cell after the refusals", model.getValueAt(0, 0) == null, model.getValueAt(0, 0));
        int kind = kind(model, 0);
        check("column kind after the refusals (0 = AUTO)", kind == 0, kind);
    }

    /** A string column of 8 rows set to 2^30 rows: refused, and its rows are kept. */
    private static void stringColumnGrown() throws Exception {
        M3PackedTableModel model = new M3PackedTableModel(8, 1);
        for (int r = 0; r < 8; r++) {
            model.setValueAt("row" + r, r, 0);
        }
        refused("setRowCount(1 << 30)", () -> model.setRowCount(1 << 30));
        check("row count after the refusal", model.getRowCount() == 8, model.getRowCount());
        for (int r = 0; r < 8; r++) {
            check("row " + r + " after the refusal", ("row" + r).equals(model.getValueAt(r, 0)),
                    model.getValueAt(r, 0));
        }
        model.setRowCount(9);
        model.setValueAt("nine", 8, 0);
        check("a ninth row after the refusal", "nine".equals(model.getValueAt(8, 0)),
                model.getValueAt(8, 0));
        check("row 7 after the ninth row", "row7".equals(model.getValueAt(7, 0)),
                model.getValueAt(7, 0));
    }

    /** The private string lane helper: grows as needed, refuses past STRING_ROWS rows. */
    private static void stringLaneLengths() throws Exception {
        Method lane = columnMethod("stringLane", int[].class, int.class);
        int[] ints = new int[16];
        Arrays.setAll(ints, i -> i + 1);
        Object same = lane.invoke(null, ints, 8);
        check("stringLane(16 ints, 8 rows) keeps the lane", same == ints, same);
        int[] grown = (int[]) lane.invoke(null, ints, 9);
        check("stringLane(16 ints, 9 rows) holds 9 rows", grown.length >= 18, grown.length);
        check("stringLane(16 ints, 9 rows) has an even length", grown.length % 2 == 0,
                grown.length);
        check("stringLane(16 ints, 9 rows) keeps the ints",
                Arrays.equals(ints, Arrays.copyOf(grown, 16)), Arrays.toString(grown));
        int[] refusedRows = {STRING_ROWS + 1, 1 << 30, (1 << 30) + 1, Integer.MAX_VALUE};
        for (int rows : refusedRows) {
            refused("stringLane(16 ints, " + rows + " rows)", () -> invoke(lane, ints, rows));
        }
        Method rowsOf = columnMethod("stringRows", int.class);
        check("stringRows(STRING_ROWS)", Objects.equals(rowsOf.invoke(null, STRING_ROWS),
                STRING_ROWS), STRING_ROWS);
        refused("stringRows(STRING_ROWS + 1)", () -> invoke(rowsOf, STRING_ROWS + 1));
    }

    /** rotated(i, shift, n) against the long arithmetic of Collections.rotate. */
    private static void rotatedPlaces() throws Exception {
        Method rotated = columnMethod("rotated", int.class, int.class, int.class);
        for (int n = 1; n <= 9; n++) {
            for (int shift = -20; shift <= 20; shift++) {
                for (int i = 0; i < n; i++) {
                    place(rotated, i, shift, n);
                }
            }
        }
        int[] sizes = {Integer.MAX_VALUE, Integer.MAX_VALUE - 1, 1_400_000_001, (1 << 30) + 1};
        int[] shifts = {Integer.MAX_VALUE, Integer.MAX_VALUE - 1, Integer.MIN_VALUE, -1, 1,
                1 << 30, -(1 << 30) - 7, 1_399_999_999};
        for (int n : sizes) {
            for (int shift : shifts) {
                for (int i : new int[] {0, 1, n / 2, n - 2, n - 1}) {
                    place(rotated, i, shift, n);
                }
            }
        }
    }

    private static void place(Method rotated, int i, int shift, int n) throws Exception {
        long expected = ((long) i + Math.floorMod(shift, n)) % n;
        Object actual = rotated.invoke(null, i, shift, n);
        check("rotated(" + i + ", " + shift + ", " + n + ") = " + expected,
                Objects.equals(actual, (int) expected), actual);
    }

    /** Every move of a small table, as DefaultTableModel moves the rows. */
    private static void movesAsDefaultTableModel() {
        for (int n = 1; n <= 6; n++) {
            for (int start = 0; start < n; start++) {
                for (int end = start; end < n; end++) {
                    for (int to = 0; to + end - start < n; to++) {
                        DefaultTableModel stock = new DefaultTableModel(n, 2);
                        M3PackedTableModel packed = new M3PackedTableModel(n, 2);
                        for (int r = 0; r < n; r++) {
                            stock.setValueAt("r" + r, r, 0);
                            packed.setValueAt("r" + r, r, 0);
                            stock.setValueAt(r * 10, r, 1);
                            packed.setValueAt(r * 10, r, 1);
                        }
                        stock.moveRow(start, end, to);
                        packed.moveRow(start, end, to);
                        StringBuilder want = new StringBuilder();
                        StringBuilder got = new StringBuilder();
                        for (int r = 0; r < n; r++) {
                            want.append(stock.getValueAt(r, 0)).append('/')
                                    .append(stock.getValueAt(r, 1)).append(' ');
                            got.append(packed.getValueAt(r, 0)).append('/')
                                    .append(packed.getValueAt(r, 1)).append(' ');
                        }
                        check("moveRow(" + start + ", " + end + ", " + to + ") of " + n
                                + " rows: " + want, want.toString().equals(got.toString()), got);
                    }
                }
            }
        }
    }

    private static int kind(M3PackedTableModel model, int column) throws Exception {
        Field columns = M3PackedTableModel.class.getDeclaredField("columns");
        columns.setAccessible(true);
        Object col = ((Object[]) columns.get(model))[column];
        Field kind = col.getClass().getDeclaredField("kind");
        kind.setAccessible(true);
        return kind.getInt(col);
    }

    private static Method columnMethod(String name, Class<?>... types) throws Exception {
        Method m = Class.forName("jdk.m3.swing.viewport.M3PackedColumn")
                .getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m;
    }

    private static Object invoke(Method m, Object... args) throws Throwable {
        try {
            return m.invoke(null, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private interface Action {
        void run() throws Throwable;
    }

    /** One group of checks; an unexpected throwable fails the group and the next one runs. */
    private static void run(String group, Action action) {
        try {
            action.run();
        } catch (Throwable t) {
            checks++;
            failed++;
            System.out.println("failed: " + group + ": " + t);
        }
    }

    private static void refused(String what, Action action) {
        checks++;
        try {
            action.run();
            failed++;
            System.out.println("failed: " + what + ": expected OutOfMemoryError(\"" + REFUSAL
                    + "\") but it returned");
        } catch (Throwable t) {
            if (!(t instanceof OutOfMemoryError) || !REFUSAL.equals(t.getMessage())) {
                failed++;
                System.out.println("failed: " + what + ": expected OutOfMemoryError(\"" + REFUSAL
                        + "\") but was " + t);
            }
        }
    }

    private static void check(String what, boolean ok, Object actual) {
        checks++;
        if (!ok) {
            failed++;
            System.out.println("failed: " + what + ": was " + actual);
        }
    }
}
