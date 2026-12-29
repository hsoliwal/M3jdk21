/*******************************************************************************
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Apache License, Version 2.0, or (at your option) the Eclipse
 * Public License 2.0, which are available at
 * https://www.apache.org/licenses/LICENSE-2.0 and
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 *
 * Contributors:
 *     Hitesh Soliwal (Synexia) - initial API and implementation
 *******************************************************************************/

/*
 * @test
 * @summary Shadow streams mirror physical reads and writes and failures
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ShadowStreamsContract.java ShadowStreamsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.ShadowStreamsTest
 */

package jdk.m3.collections;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ShadowStreamsTest {
    @Test void physicalReadWriteMirrorsAndFailures() throws Exception {
        ShadowStreamsContract.main(new String[0]);
    }

    @Test void originalWeightedChildIsCreditedByPhysicalBytes() throws Exception {
        DefaultProgressMonitor parent = new DefaultProgressMonitor();
        parent.beginTask("parent", 100L);
        ByteArrayOutputStream follower = new ByteArrayOutputStream();
        try (InputStream primary = parent.shadowInput(
                new ByteArrayInputStream(new byte[]{1, 2, 3, 4}), 25L, 4L, follower)) {
            assertEquals(4, primary.readAllBytes().length);
        }
        assertArrayEquals(new byte[]{1, 2, 3, 4}, follower.toByteArray());
        assertEquals(25L, parent.state().worked());
        assertFalse(parent.state().done());
    }
}
