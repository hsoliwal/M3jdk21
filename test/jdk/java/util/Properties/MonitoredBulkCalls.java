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
 */

/*
 * @test
 * @summary The monitored bulk calls of Properties read and write its own mappings, and
 *          the monitored copy calls put for each mapping, as a subclass may count on
 * @run main MonitoredBulkCalls
 */

import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.ProgressMonitor;

public class MonitoredBulkCalls {

    public static void main(String[] args) {
        Properties properties = new Properties();
        properties.setProperty("a", "1");
        check(properties.containsValueMonitored("1", ProgressMonitor.NONE), "value 1 is found");
        check(!properties.containsValueMonitored("2", ProgressMonitor.NONE),
                "value 2 is not found");

        Map<String, String> source = new TreeMap<>(Map.of("b", "2", "c", "3"));
        CountingProperties counting = new CountingProperties();
        counting.putAllMonitored(source, ProgressMonitor.NONE);
        check(counting.puts == 2, "put was called " + counting.puts + " times, not 2");
        check("2".equals(counting.getProperty("b")) && "3".equals(counting.getProperty("c")),
                "both mappings were copied: " + counting);
        check(counting.containsValueMonitored("3", ProgressMonitor.NONE), "value 3 is found");
    }

    private static void check(boolean condition, String what) {
        if (!condition) {
            throw new AssertionError("failed: " + what);
        }
    }

    /** Counts its puts, as java.security.Provider checks each of its puts. */
    private static final class CountingProperties extends Properties {
        private static final long serialVersionUID = 1L;
        int puts;

        @Override
        public synchronized Object put(Object key, Object value) {
            puts++;
            return super.put(key, value);
        }
    }
}
