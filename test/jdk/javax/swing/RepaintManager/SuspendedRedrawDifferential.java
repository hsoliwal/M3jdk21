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
 * @summary Without -Dm3.swing.viewport=true the client property "m3.redrawSuspended" is an
 *          ordinary client property, as in JDK 21: setting and clearing it asks for no repaint.
 *          With the switch, clearing it repaints once the union of what was asked for meanwhile.
 *          The same script runs both ways; the client property events are the same in both.
 * @run main/othervm -Djava.awt.headless=true SuspendedRedrawDifferential
 * @run main/othervm -Djava.awt.headless=true -Dm3.swing.viewport=true
 *      SuspendedRedrawDifferential
 */

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.RepaintManager;

public final class SuspendedRedrawDifferential {
    private static final String KEY = "m3.redrawSuspended";
    private static final boolean SWITCH = Boolean.getBoolean("m3.swing.viewport");

    private static final JPanel parent = new JPanel(null);
    private static final JPanel child = new JPanel(null);

    /** Every repaint request that reached the manager, in order. */
    private static final List<String> asked = new ArrayList<>();
    /** Every client property event for the key, in order. */
    private static final List<String> events = new ArrayList<>();

    private SuspendedRedrawDifferential() { }

    public static void main(String[] args) {
        parent.setName("parent");
        child.setName("child");
        parent.setBounds(0, 0, 100, 100);
        child.setBounds(10, 10, 50, 50);
        parent.add(child);
        parent.addPropertyChangeListener(KEY, e -> events.add(e.getSource() == parent
                ? "parent " + e.getOldValue() + "->" + e.getNewValue() : "other"));
        child.addPropertyChangeListener(KEY, e -> events.add(e.getSource() == child
                ? "child " + e.getOldValue() + "->" + e.getNewValue() : "other"));
        RepaintManager.setCurrentManager(new RepaintManager() {
            @Override
            public void addDirtyRegion(JComponent c, int x, int y, int w, int h) {
                asked.add(c.getName() + " " + x + "," + y + " " + w + "x" + h);
                super.addDirtyRegion(c, x, y, w, h);
            }
        });

        // A suspension of the parent, ended with false.
        parent.putClientProperty(KEY, Boolean.TRUE);
        child.repaint(0, 0, 5, 5);
        child.repaint(20, 30, 10, 10);
        parent.putClientProperty(KEY, Boolean.FALSE);
        expect("suspended parent", List.of("child 0,0 5x5", "child 20,30 10x10"),
                "parent 10,10 30x40");

        // A suspension of the component itself, ended by removing the property.
        child.putClientProperty(KEY, Boolean.TRUE);
        child.repaint(1, 2, 3, 4);
        child.putClientProperty(KEY, null);
        expect("suspended child", List.of("child 1,2 3x4"), "child 1,2 3x4");

        // A value that is not Boolean.TRUE suspends nothing, with or without the switch.
        parent.putClientProperty(KEY, "true");
        child.repaint(5, 5, 5, 5);
        parent.putClientProperty(KEY, null);
        expect("string value", List.of("child 5,5 5x5"), null);

        // No suspension: the request reaches the manager once, as in JDK 21.
        child.repaint(7, 8, 9, 10);
        expect("no suspension", List.of("child 7,8 9x10"), null);

        List<String> expectedEvents = List.of("parent null->true", "parent true->false",
                "child null->true", "child true->null", "parent false->true", "parent true->null");
        if (!events.equals(expectedEvents)) {
            throw new AssertionError("events " + events + " instead of " + expectedEvents);
        }
        System.out.println("passed, switch " + (SWITCH ? "on" : "off") + ": requests and "
                + "events as " + (SWITCH ? "documented for the suspension" : "in JDK 21"));
    }

    /**
     * Compares the requests since the last check: the given ones, followed by the repaint of
     * the union only with the switch.
     */
    private static void expect(String step, List<String> requests, String union) {
        List<String> expected = new ArrayList<>(requests);
        if (SWITCH && union != null) {
            expected.add(union);
        }
        if (!asked.equals(expected)) {
            throw new AssertionError(step + ", switch " + (SWITCH ? "on" : "off") + ": "
                    + asked + " instead of " + expected);
        }
        asked.clear();
    }
}
