/*
 * Copyright (c) 2026, Oracle and/or its affiliates. All rights reserved.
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
 * @summary The Java code answers when a security manager refuses the native library
 * @modules jdk.m3.collections
 * @run main/othervm -Djava.security.manager=allow LibraryLoadDenied
 */

import java.security.Permission;

import jdk.m3.collections.IndexMaskCompactor;
import jdk.m3.collections.IndexPathMasks;
import jdk.m3.collections.SpanIndex;

public class LibraryLoadDenied {
    @SuppressWarnings("removal")
    public static void main(String[] args) {
        System.setSecurityManager(new SecurityManager() {
            @Override
            public void checkPermission(Permission permission) {
                String name = permission.getName();
                if (name.startsWith("m3.") || name.startsWith("loadLibrary.m3")) {
                    throw new SecurityException(name);
                }
            }
        });
        SpanIndex spans = new SpanIndex();
        spans.add(1, 5, 1);
        check(spans.size() == 1, "one span");
        check(!SpanIndex.nativeAvailable(), "span library refused");
        check(!IndexMaskCompactor.nativeAvailable(), "mask library refused");
        check(!IndexPathMasks.nativeAvailable(), "path mask library refused");
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}
