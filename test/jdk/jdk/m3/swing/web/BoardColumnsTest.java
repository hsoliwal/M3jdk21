/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A board shows a column for each group up to the last, and a card with a very large
 *          group number shares the last column of the board instead of making one column for
 *          each number below it
 * @modules java.desktop/jdk.m3.swing.web.model
 * @run main/othervm BoardColumnsTest
 */

import java.util.Objects;
import jdk.m3.swing.web.model.M3KanbanBoardModel;
import jdk.m3.swing.web.model.M3WebPaint;

public class BoardColumnsTest {
    private static final int COLUMNS = 400;
    private static final int LINES = 240;

    public static void main(String[] args) {
        columnForEachGroup();
        for (boolean rtl : new boolean[] {false, true}) {
            largeGroup(rtl);
        }
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static M3KanbanBoardModel board(int... groups) {
        M3KanbanBoardModel model = new M3KanbanBoardModel();
        for (int group : groups) {
            model.setGroup(model.add("card in " + group), group);
        }
        model.layout(COLUMNS, LINES);
        return model;
    }

    private static int titles(M3WebPaint paint) {
        int titles = 0;
        for (int i = 0; i < paint.count(); i++) {
            if (paint.get(i, M3WebPaint.F_OP) == M3WebPaint.TEXT
                    && paint.text(paint.get(i, M3WebPaint.F_REF)).startsWith("#")) {
                titles++;
            }
        }
        return titles;
    }

    private static void columnForEachGroup() {
        M3KanbanBoardModel model = board(0, 1, 5);
        M3WebPaint paint = new M3WebPaint();
        model.paint(paint);
        same(6, titles(paint), "columns of groups 0 to 5");
        same(5 * (COLUMNS / 6), model.itemRect(2, 0) - model.itemRect(0, 0), "place of group 5");
    }

    private static void largeGroup(boolean rtl) {
        int last = COLUMNS - 1; // one column for each pixel at most, as the board has fewer cards
        M3KanbanBoardModel model = board(0, Integer.MAX_VALUE - 1, last);
        model.setRtl(rtl);
        M3WebPaint paint = new M3WebPaint();
        model.paint(paint);
        same(last + 1, titles(paint), "columns of a board as wide as " + COLUMNS + ", rtl " + rtl);
        same(model.itemRect(2, 0), model.itemRect(1, 0), "column of the large group, rtl " + rtl);
        model.setGroup(1, Integer.MAX_VALUE);
        model.layout(COLUMNS, LINES);
        same(model.itemRect(2, 0), model.itemRect(1, 0), "column of the largest group, rtl " + rtl);
        same(2L * model.itemExtent(), model.logicalExtent(),
                "cards in the last column, rtl " + rtl);
    }
}
