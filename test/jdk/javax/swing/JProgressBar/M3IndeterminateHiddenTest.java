/*
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others
 */

/*
 * @test
 * @key headful
 * @summary With -Dm3.swing.viewport=true an indeterminate JProgressBar paints
 *          no animation frame while it cannot be seen (an ancestor hidden, or
 *          its frame iconified) and animates again when it is shown, also in a
 *          frame that was given the iconified state before it was shown
 *          (every-widget H). Without the switch it animates also then, as in
 *          JDK 21. A bar that is removed from an iconified frame leaves no
 *          listener on the frame.
 * @run main/othervm M3IndeterminateHiddenTest
 * @run main/othervm -Dm3.swing.viewport=true M3IndeterminateHiddenTest
 */

import java.awt.Frame;
import java.awt.Toolkit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import javax.swing.CellRendererPane;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;

public class M3IndeterminateHiddenTest {

    static final boolean VIEWPORT = Boolean.getBoolean("m3.swing.viewport");
    static final AtomicInteger frames = new AtomicInteger();
    static JFrame frame;
    static JPanel panel;
    static JProgressBar bar;

    public static void main(String[] args) throws Exception {
        try {
            SwingUtilities.invokeAndWait(() -> {
                frame = new JFrame("M3IndeterminateHiddenTest");
                panel = new JPanel();
                bar = new JProgressBar() {
                    @Override
                    public void repaint(long tm, int x, int y, int width, int height) {
                        frames.incrementAndGet();
                        super.repaint(tm, x, y, width, height);
                    }
                };
                bar.setIndeterminate(true);
                panel.add(bar);
                frame.add(panel);
                frame.pack();
                frame.setVisible(true);
            });
            check(eventually(() -> frames.get() > 0), "the bar animates while shown");
            SwingUtilities.invokeAndWait(() -> panel.setVisible(false));
            Thread.sleep(300);
            frames.set(0);
            Thread.sleep(500);
            checkHidden("while an ancestor is hidden");
            SwingUtilities.invokeAndWait(() -> panel.setVisible(true));
            check(eventually(() -> frames.get() > 0), "the bar animates again when shown");
            if (Toolkit.getDefaultToolkit().isFrameStateSupported(Frame.ICONIFIED)) {
                SwingUtilities.invokeAndWait(() -> frame.setExtendedState(Frame.ICONIFIED));
                Thread.sleep(500);
                frames.set(0);
                Thread.sleep(500);
                boolean iconified = (frame.getExtendedState() & Frame.ICONIFIED) != 0;
                if (iconified) {
                    checkHidden("while the frame is iconified");
                    SwingUtilities.invokeAndWait(() -> frame.setExtendedState(Frame.NORMAL));
                    check(eventually(() -> frames.get() > 0),
                            "the bar animates again after deiconify");
                    SwingUtilities.invokeAndWait(() -> frame.setExtendedState(Frame.ICONIFIED));
                    Thread.sleep(500);
                    SwingUtilities.invokeAndWait(() -> panel.remove(bar));
                    int listeners = frame.getWindowStateListeners().length;
                    check(listeners == 0, "listeners left by the removed bar: " + listeners);
                    frames.set(0);
                    SwingUtilities.invokeAndWait(() -> {
                        frame.setExtendedState(Frame.NORMAL);
                        panel.add(bar);
                        panel.revalidate();
                    });
                    check(eventually(() -> frames.get() > 0),
                            "the bar animates when it is added again");
                    System.out.println("iconify: checked");
                } else {
                    System.out.println("iconify: the frame did not iconify, not checked");
                }
            }
            SwingUtilities.invokeAndWait(() -> {
                frame.dispose();
                frame.setExtendedState(Frame.ICONIFIED);
                frame.setVisible(true);
            });
            Thread.sleep(500);
            SwingUtilities.invokeAndWait(() -> frame.setExtendedState(Frame.NORMAL));
            frames.set(0);
            check(eventually(() -> frames.get() >= 3),
                    "the bar animates in a frame that was shown iconified");
            checkRenderer();
            System.out.println("PASSED");
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (frame != null) {
                    frame.dispose();
                }
            });
        }
    }

    /* a bar in a renderer pane never shows, but whoever paints it expects the next frames */
    static void checkRenderer() throws Exception {
        CellRendererPane pane = new CellRendererPane();
        SwingUtilities.invokeAndWait(() -> {
            panel.add(pane);
            pane.add(bar);
        });
        frames.set(0);
        check(eventually(() -> frames.get() >= 3), "the bar of a cell renderer animates");
    }

    /* with the viewport switch a bar nobody can see paints no frame; JDK 21 paints them */
    static void checkHidden(String when) throws InterruptedException {
        if (VIEWPORT) {
            int count = frames.get();
            check(count == 0, "no frame " + when + ", got " + count);
        } else {
            check(eventually(() -> frames.get() > 0), "frames " + when + ", as in JDK 21");
        }
    }

    /** Waits for the condition, at most ten seconds times the timeout factor of jtreg. */
    static boolean eventually(BooleanSupplier condition) throws InterruptedException {
        String factor = System.getProperty("test.timeout.factor", "1");
        long end = System.nanoTime() + Math.round(10e9 * Double.parseDouble(factor));
        while (!condition.getAsBoolean() && System.nanoTime() - end < 0) {
            Thread.sleep(50);
        }
        return condition.getAsBoolean();
    }

    static void check(boolean condition, String message) {
        if (!condition) {
            throw new RuntimeException(message);
        }
    }
}
