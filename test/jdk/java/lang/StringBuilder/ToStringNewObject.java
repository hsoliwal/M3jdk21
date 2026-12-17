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
 * @summary toString returns a new String object, also for an empty builder
 * @run main ToStringNewObject
 */

public class ToStringNewObject {
    public static void main(String[] args) {
        for (String text : new String[] {"", "a", "ā"}) {
            check(new StringBuilder(text), text);
            check(new StringBuffer(text), text);
        }
        StringBuilder emptied = new StringBuilder("text");
        emptied.setLength(0);
        check(emptied, "");
    }

    private static void check(CharSequence builder, String text) {
        String first = builder.toString();
        String second = builder.toString();
        if (!first.equals(text) || first.hashCode() != text.hashCode()) {
            throw new AssertionError("wrong text: " + first);
        }
        if (first == second || first == text || first.intern() != text.intern()) {
            throw new AssertionError(builder.getClass() + " shares \"" + text + '"');
        }
    }
}
