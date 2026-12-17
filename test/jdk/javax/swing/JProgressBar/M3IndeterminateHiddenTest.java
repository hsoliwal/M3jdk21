/*
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others
 */

/*
 * @test
 * @key headful
 * @summary An indeterminate JProgressBar paints no animation frame while it
 *          cannot be seen (an ancestor hidden, or its frame iconified) and
 *          animates again when it is shown, also in a frame that was given the
 *          iconified state before it was shown (every-widget H). A bar that is
 *          removed from an iconified frame leaves no listener on the frame.
 * @run main M3IndeterminateHiddenTest
 */

import java.awt.Frame;
import java.awt.Toolkit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.CellRendererPane;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;

public class M3IndeterminateHiddenTest {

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
            Thread.sleep(500);
            check(frames.get() > 0, "the bar animates while shown");
            SwingUtilities.invokeAndWait(() -> panel.setVisible(false));
            Thread.sleep(300);
            frames.set(0);
            Thread.sleep(500);
            check(frames.get() == 0, "no frame while an ancestor is hidden, got " + frames.get());
            SwingUtilities.invokeAndWait(() -> panel.setVisible(true));
            Thread.sleep(500);
            check(frames.get() > 0, "the bar animates again when shown");
            if (Toolkit.getDefaultToolkit().isFrameStateSupported(Frame.ICONIFIED)) {
                SwingUtilities.invokeAndWait(() -> frame.setExtendedState(Frame.ICONIFIED));
                Thread.sleep(500);
                frames.set(0);
                Thread.sleep(500);
                boolean iconified = (frame.getExtendedState() & Frame.ICONIFIED) != 0;
                if (iconified) {
                    check(frames.get() == 0, "no frame while the frame is iconified, got " + frames.get());
                    SwingUtilities.invokeAndWait(() -> frame.setExtendedState(Frame.NORMAL));
                    Thread.sleep(500);
                    check(frames.get() > 0, "the bar animates again after deiconify");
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
                    Thread.sleep(500);
                    check(frames.get() > 0, "the bar animates when it is added again");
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
            for (int i = 0; i < 100 && frames.get() < 3; i++) {
                Thread.sleep(50);
            }
            check(frames.get() >= 3, "the bar animates in a frame that was shown iconified");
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
        for (int i = 0; i < 100 && frames.get() < 3; i++) {
            Thread.sleep(50);
        }
        check(frames.get() >= 3, "the bar of a cell renderer animates");
    }

    static void check(boolean condition, String message) {
        if (!condition) {
            throw new RuntimeException(message);
        }
    }
}
