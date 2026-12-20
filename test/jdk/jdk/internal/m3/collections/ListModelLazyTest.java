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
 * @summary The lazy list model keeps its slots, widths, search and selection bounds
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          ListModelLazyTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.internal.m3.collections.ListModelLazyTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

/** Direct tests of the flat list model: lazy widths and slots, argument errors, search and prefetch epochs. */
public class ListModelLazyTest {
	@Test
	public void lazySlotsAndWidths () {
		ListModel model = new ListModel (String::length, true);
		model.add ("abc");
		model.add ("a", 0);
		assertEquals (2, model.getPendingWidthCount (), "lazy add measures nothing");
		assertEquals (0, model.getMeasuredWidestWidth ());
		model.setItem (1, "abcdef");
		assertEquals (6, model.getWidestWidth (), "measures every pending slot");
		assertEquals (0, model.getPendingWidthCount ());
		model.setItemCount (5);
		assertEquals (5, model.getItemCount ());
		assertFalse (model.isMaterialized (4));
		assertTrue (model.isMaterialized (0));
		assertEquals (0, model.measureItem (4), "an unmaterialized slot measures as empty text");
		model.setItemCount (5);
		long epoch = model.prefetchEpoch ();
		model.clear (0);
		assertFalse (model.isMaterialized (0));
		assertEquals (epoch + 1, model.prefetchEpoch ());
		model.clearAll ();
		assertFalse (model.isMaterialized (1));
		model.invalidateWidths ();
		assertEquals (5, model.getPendingWidthCount ());
		model.setItemCount (2);
		assertEquals (2, model.getItemCount ());
		model.setItems (new String [] {"x", "yy"});
		assertEquals (2, model.getPendingWidthCount ());
		assertThrows (IllegalArgumentException.class, () -> model.setItemCount (-1));
		ListModel empty = new ListModel (String::length, true);
		long before = empty.prefetchEpoch ();
		empty.clearAll ();
		assertEquals (before, empty.prefetchEpoch (), "clearing an empty model is no structural change");
	}

	@Test
	public void eagerModelRejectsLazyOperations () {
		ListModel model = new ListModel (String::length);
		model.add ("a");
		assertThrows (IllegalStateException.class, () -> model.setItemCount (3));
		assertThrows (IllegalStateException.class, () -> model.clear (0));
		assertThrows (IllegalStateException.class, model::clearAll);
		assertThrows (IllegalStateException.class, model::invalidateWidths);
		assertThrows (IllegalArgumentException.class, () -> model.setItem (0, null));
		assertThrows (IllegalArgumentException.class, () -> model.setItems (null));
		assertThrows (IllegalArgumentException.class, () -> model.setItems (new String [] {"a", null}));
		assertTrue (model.isMaterialized (0));
	}

	@Test
	public void searchAndSelectionBounds () {
		ListModel model = new ListModel (String::length);
		model.setItems (new String [] {"a", "b", "a", "c"});
		assertEquals (0, model.indexOf ("a"));
		assertEquals (2, model.indexOf ("a", 1));
		assertEquals (-1, model.indexOf ("z"));
		assertEquals (-1, model.indexOf ("a", -1));
		assertEquals (-1, model.indexOf ("a", 4));
		assertThrows (IllegalArgumentException.class, () -> model.indexOf (null, 0));
		model.select (1);
		assertTrue (model.isSelected (1));
		assertFalse (model.isSelected (2));
		assertFalse (model.isSelected (-1));
		assertFalse (model.isSelected (4));
	}

	@Test
	public void prefetchEpochExhaustion () throws ReflectiveOperationException {
		ListModel model = new ListModel (String::length);
		Field epoch = ListModel.class.getDeclaredField ("prefetchEpoch");
		epoch.setAccessible (true);
		epoch.setLong (model, Long.MAX_VALUE);
		assertThrows (IllegalStateException.class, () -> model.add ("a"));
		assertEquals (0, model.getItemCount (), "an exhausted epoch changes nothing");
	}
}
