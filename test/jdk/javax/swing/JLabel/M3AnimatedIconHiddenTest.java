/*
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others
 */

/*
 * @test
 * @key headful
 * @summary With -Dm3.swing.viewport=true animated icons of a JLabel and a
 *          JButton take no frame while their frame is iconified or an ancestor
 *          is hidden, and animate again when shown (every-widget H). Without
 *          the switch they behave as in JDK 21: only the label stops while an
 *          ancestor is hidden, and both animate while the frame is iconified.
 * @run main/othervm M3AnimatedIconHiddenTest
 * @run main/othervm -Dm3.swing.viewport=true M3AnimatedIconHiddenTest
 */

import java.awt.Frame;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.image.MemoryImageSource;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

public class M3AnimatedIconHiddenTest {

    static final int SIDE = 16;
    static final boolean VIEWPORT = Boolean.getBoolean("m3.swing.viewport");
    static final AtomicInteger labelFrames = new AtomicInteger(), buttonFrames = new AtomicInteger();
    static volatile boolean running = true;
    static JFrame frame;
    static JPanel panel;

    public static void main(String[] args) throws Exception {
        int[] pixels = new int[SIDE * SIDE];
        MemoryImageSource source = new MemoryImageSource(SIDE, SIDE, pixels, 0, SIDE);
        source.setAnimated(true);
        Image image = Toolkit.getDefaultToolkit().createImage(source);
        Thread animator = new Thread(() -> {
            int tick = 0;
            while (running) {
                java.util.Arrays.fill(pixels, 0xff000000 | (tick++ * 0x10101));
                source.newPixels();
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "animated-icon");
        animator.setDaemon(true);
        animator.start();
        try {
            SwingUtilities.invokeAndWait(() -> {
                frame = new JFrame("M3AnimatedIconHiddenTest");
                panel = new JPanel();
                panel.add(new JLabel(new ImageIcon(image)) {
                    @Override
                    public boolean imageUpdate(Image img, int flags, int x, int y, int w, int h) {
                        boolean more = super.imageUpdate(img, flags, x, y, w, h);
                        if (more) {
                            labelFrames.incrementAndGet();
                        }
                        return more;
                    }
                });
                panel.add(new JButton(new ImageIcon(image)) {
                    @Override
                    public boolean imageUpdate(Image img, int flags, int x, int y, int w, int h) {
                        boolean more = super.imageUpdate(img, flags, x, y, w, h);
                        if (more) {
                            buttonFrames.incrementAndGet();
                        }
                        return more;
                    }
                });
                frame.add(panel);
                frame.pack();
                frame.setVisible(true);
            });
            awaitFrames("the icons animate while shown");
            SwingUtilities.invokeAndWait(() -> panel.setVisible(false));
            Thread.sleep(300);
            reset();
            Thread.sleep(400);
            check(labelFrames.get() == 0, "label: no frame while an ancestor is hidden, got " + labelFrames.get());
            checkHidden(buttonFrames, "button", "while an ancestor is hidden");
            SwingUtilities.invokeAndWait(() -> panel.setVisible(true));
            awaitFrames("the icons animate again when shown");
            if (Toolkit.getDefaultToolkit().isFrameStateSupported(Frame.ICONIFIED)) {
                SwingUtilities.invokeAndWait(() -> frame.setExtendedState(Frame.ICONIFIED));
                Thread.sleep(500);
                reset();
                Thread.sleep(400);
                if ((frame.getExtendedState() & Frame.ICONIFIED) != 0) {
                    checkHidden(labelFrames, "label", "while iconified");
                    checkHidden(buttonFrames, "button", "while iconified");
                    SwingUtilities.invokeAndWait(() -> frame.setExtendedState(Frame.NORMAL));
                    awaitFrames("the icons animate again after deiconify");
                    System.out.println("iconify: checked");
                } else {
                    System.out.println("iconify: the frame did not iconify, not checked");
                }
            }
            System.out.println("PASSED");
        } finally {
            running = false;
            SwingUtilities.invokeAndWait(() -> {
                if (frame != null) {
                    frame.dispose();
                }
            });
        }
    }

    static void reset() {
        labelFrames.set(0);
        buttonFrames.set(0);
    }

    /* with the viewport switch a hidden icon takes no frame; JDK 21 hands it the frames */
    static void checkHidden(AtomicInteger frames, String icon, String when)
            throws InterruptedException {
        if (VIEWPORT) {
            check(frames.get() == 0, icon + ": no frame " + when + ", got " + frames.get());
        } else {
            awaitFrame(frames, icon + ": frames " + when + ", as in JDK 21");
        }
    }

    /* a loaded machine may need seconds for the first frame */
    static void awaitFrames(String message) throws InterruptedException {
        awaitFrame(labelFrames, message);
        awaitFrame(buttonFrames, message);
    }

    /* at most ten seconds times the timeout factor of jtreg */
    static void awaitFrame(AtomicInteger frames, String message) throws InterruptedException {
        String factor = System.getProperty("test.timeout.factor", "1");
        long end = System.nanoTime() + Math.round(10e9 * Double.parseDouble(factor));
        while (frames.get() == 0) {
            check(System.nanoTime() < end, message);
            Thread.sleep(50);
        }
    }

    static void check(boolean condition, String message) {
        if (!condition) {
            throw new RuntimeException(message);
        }
    }
}
