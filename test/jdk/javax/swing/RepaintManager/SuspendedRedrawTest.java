/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @summary The end of a suspended redraw repaints all that was asked for meanwhile, also after a
 *          request with the largest width, and a request that meets the end is not kept back.
 *          The property suspends only with -Dm3.swing.viewport=true; SuspendedRedrawDifferential
 *          checks that it is an ordinary client property without the switch.
 * @run main/othervm -Djava.awt.headless=true -Dm3.swing.viewport=true SuspendedRedrawTest
 */

import java.awt.Rectangle;
import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.RepaintManager;

public class SuspendedRedrawTest {
    private static final String SUSPENDED = "m3.redrawSuspended";

    private static final JPanel parent = new JPanel(null);
    private static final JPanel child = new JPanel(null);
    private static final JPanel corner = new JPanel(null);

    /** The regions of the parent that were asked for. */
    private static final List<Rectangle> asked = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        parent.setBounds(0, 0, 100, 100);
        child.setBounds(10, 10, 50, 50);
        corner.setBounds(0, 0, 5, 5);
        parent.add(child);
        parent.add(corner);
        RepaintManager manager = new RepaintManager() {
            @Override
            public void addDirtyRegion(JComponent component, int x, int y, int w, int h) {
                if (component == parent) {
                    asked.add(new Rectangle(x, y, w, h));
                }
                super.addDirtyRegion(component, x, y, w, h);
            }
        };
        RepaintManager.setCurrentManager(manager);

        unionIsRepaintedOnce();
        largestSizeIsClipped();
        regionOutsideIsNotRepainted();
        requestAtTheEndIsNotKept(manager);
    }

    private static void unionIsRepaintedOnce() {
        parent.putClientProperty(SUSPENDED, true);
        child.repaint(0, 0, 5, 5);
        child.repaint(20, 30, 10, 10);
        check(new Rectangle(10, 10, 30, 40));
    }

    private static void largestSizeIsClipped() {
        int max = Integer.MAX_VALUE;
        parent.putClientProperty(SUSPENDED, true);
        corner.repaint();
        child.repaint(0, 0, max, max);
        check(new Rectangle(0, 0, 60, 60));

        parent.putClientProperty(SUSPENDED, true);
        child.repaint(20, 30, max, max);
        corner.repaint(-max, -max, max, max);
        child.repaint(-max, -max, max, max);
        check(new Rectangle(30, 40, 30, 20));
    }

    private static void regionOutsideIsNotRepainted() {
        parent.putClientProperty(SUSPENDED, true);
        child.repaint(50, 0, 10, 10);
        child.repaint(0, 0, 0, 10);
        check();
    }

    /**
     * Holds the lock of the manager until the request waits for it, so that the suspension ends
     * after the request has seen it and before the request is recorded.
     */
    private static void requestAtTheEndIsNotKept(RepaintManager manager) throws Exception {
        parent.putClientProperty(SUSPENDED, true);
        Thread request = new Thread(() -> child.repaint());
        synchronized (manager) {
            request.start();
            while (request.isAlive() && !waitsFor(request, manager)) {
                Thread.sleep(1);
            }
            parent.putClientProperty(SUSPENDED, false);
        }
        request.join();
        asked.clear();
        // A region that was kept back would come out with the end of this suspension.
        parent.putClientProperty(SUSPENDED, true);
        check();
    }

    private static boolean waitsFor(Thread thread, Object lock) {
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        ThreadInfo info = threads.getThreadInfo(thread.threadId());
        LockInfo wanted = info == null ? null : info.getLockInfo();
        return info != null && info.getThreadState() == Thread.State.BLOCKED && wanted != null
                && wanted.getIdentityHashCode() == System.identityHashCode(lock);
    }

    /** Ends the suspension and compares the regions of the parent that are asked for by that. */
    private static void check(Rectangle... expected) {
        if (!asked.isEmpty()) {
            throw new AssertionError("asked for while suspended: " + asked);
        }
        parent.putClientProperty(SUSPENDED, false);
        if (!asked.equals(List.of(expected))) {
            throw new AssertionError(asked + " instead of " + List.of(expected));
        }
        asked.clear();
    }
}
