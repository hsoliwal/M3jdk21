/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A month view paints only the chosen day in the selection colour and keeps it selected
 *          for the keys, and a print preview paints nothing outside the clip it was given and
 *          uses every pixel of a scaled display
 * @modules java.desktop/jdk.m3.swing.widgets
 * @run main/othervm -Djava.awt.headless=true MonthAndPreviewPaintTest
 */

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.print.Book;
import java.awt.print.PageFormat;
import java.awt.print.Printable;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Locale;
import java.util.Objects;
import java.util.TreeSet;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import jdk.m3.swing.widgets.M3MonthView;
import jdk.m3.swing.widgets.M3PrintPreview;

public class MonthAndPreviewPaintTest {
    private static final int SIZE = 400;

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            onlyChosenDayIsMarked();
            chosenDayStaysSelected();
            previewKeepsToClip();
            previewUsesDevicePixels();
        });
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) {
                layout(container);
            }
        }
    }

    private static void onlyChosenDayIsMarked() {
        M3MonthView view = new M3MonthView();
        view.setSelectedDate(LocalDate.of(2026, 12, 10));
        view.setMonth(YearMonth.of(2026, 12));
        view.setDateRange(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 20));
        view.setSize(SIZE, SIZE);
        layout(view);
        for (int day : new int[] {10, 18, 5}) {
            LocalDate date = LocalDate.of(2026, 12, day);
            view.setSelectedDate(date);
            BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            view.paint(g);
            g.dispose();
            same("[" + date + "]", marked(view, image).toString(), "days in the selection colour");
        }
    }

    private static void chosenDayStaysSelected() {
        M3MonthView view = new M3MonthView(Locale.ROOT);
        view.setSelectedDate(LocalDate.of(2026, 12, 10));
        JTable table = view.getTable();
        same("2026-12-10", selectedCell(view), "selected cell");
        for (int step = 1; step < 4; step++) { // the right arrow key, then the enter key
            int column = table.getSelectedColumn();
            if (column < 6) {
                table.changeSelection(table.getSelectedRow(), column + 1, false, false);
            }
            String day = selectedCell(view);
            table.getActionMap().get("m3.commitDay").actionPerformed(null);
            same(day, view.getSelectedDate().toString(), "chosen day");
            same(day, selectedCell(view), "selected cell after the choice");
        }
        view.commitCell(5, 6); // a day of the next month
        same(YearMonth.of(2027, 1), view.getMonth(), "month of the chosen day");
        same(view.getSelectedDate().toString(), selectedCell(view), "cell in the new month");
        view.shiftMonth(3);
        same(-1, table.getSelectedRow(), "selected row in a month without the chosen day");
        same(false, table.getTableHeader().getReorderingAllowed(), "weekdays can change places");
    }

    private static String selectedCell(M3MonthView view) {
        JTable table = view.getTable();
        same(table.getSelectionModel().getLeadSelectionIndex(), table.getSelectedRow(), "lead row");
        return view.dateAt(table.getSelectedRow(), table.getSelectedColumn()).toString();
    }

    /** The days whose cell has the selection colour in its corner. */
    private static TreeSet<LocalDate> marked(M3MonthView view, BufferedImage image) {
        JTable table = view.getTable();
        Point at = SwingUtilities.convertPoint(table, 0, 0, view);
        TreeSet<LocalDate> days = new TreeSet<>();
        for (int row = 0; row < table.getRowCount(); row++) {
            for (int column = 0; column < table.getColumnCount(); column++) {
                Rectangle cell = table.getCellRect(row, column, false);
                int rgb = image.getRGB(at.x + cell.x + 2, at.y + cell.y + 2);
                if (rgb == table.getSelectionBackground().getRGB()) {
                    days.add(view.dateAt(row, column));
                }
            }
        }
        return days;
    }

    private static void previewKeepsToClip() {
        Printable black = (graphics, format, index) -> {
            graphics.setColor(Color.BLACK);
            graphics.fillRect(0, 0, 2000, 2000);
            return Printable.PAGE_EXISTS;
        };
        Book book = new Book();
        book.append(black, new PageFormat());
        M3PrintPreview preview = new M3PrintPreview(book);
        for (double zoom : new double[] {0.5, 1, 4}) { // 4: too large for a cached page
            preview.setZoom(zoom);
            preview.setSize(preview.getPreferredSize());
            BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            g.setColor(Color.GREEN);
            g.fillRect(0, 0, SIZE, SIZE);
            g.clipRect(0, 0, 200, 200);
            preview.paint(g);
            g.dispose();
            for (int i = 0; i < SIZE; i++) {
                same(Color.GREEN.getRGB(), image.getRGB(200, i), "right of the clip, zoom " + zoom);
                same(Color.GREEN.getRGB(), image.getRGB(i, 200), "below the clip, zoom " + zoom);
            }
            same(null, preview.getLastFailure(), "print failure");
        }
    }

    private static void previewUsesDevicePixels() {
        Printable line = (graphics, format, index) -> {
            graphics.setColor(Color.BLACK);
            ((Graphics2D) graphics).fill(new Rectangle2D.Double(10, 10.5, 50, 0.5));
            return Printable.PAGE_EXISTS;
        };
        Book book = new Book();
        book.append(line, new PageFormat());
        M3PrintPreview preview = new M3PrintPreview(book);
        preview.setSize(SIZE, SIZE);
        for (int scale : new int[] {2, 1, 2}) {
            BufferedImage image = scaled(preview, scale);
            if (scale == 2) { // the page starts at 12, 12
                same(Color.WHITE.getRGB(), image.getRGB(60, 44), "above the line");
                same(Color.BLACK.getRGB(), image.getRGB(60, 45), "line of half a unit");
            }
            same(true, preview.isPageCached(), "page kept for the next paint");
        }
        int prints = preview.getPrintCallCount();
        scaled(preview, 2);
        same(prints, preview.getPrintCallCount(), "pages printed for the same picture");
    }

    private static BufferedImage scaled(M3PrintPreview preview, int scale) {
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.scale(scale, scale);
        preview.paint(g);
        g.dispose();
        return image;
    }
}
