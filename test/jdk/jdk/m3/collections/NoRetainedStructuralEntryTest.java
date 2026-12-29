// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// Modified 2026 by Hitesh Soliwal and Contributors to the Synexia Project: Synexia-to-M3 package/type adaptation.
// Modified 2026 by Hitesh Soliwal and Contributors to the Synexia Project: align API projection identity checks with the existing bounded facade cache.
// Modified 2026-10-29: restore caller-owned projection identity and owner-wide retention checks.
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Collection storage retains no entry, node, bucket or cell object per element
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          NoRetainedStructuralEntryTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.NoRetainedStructuralEntryTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Mechanical LEAN guard: logical collection entries are not retained as structural objects.
 *
 * <p>Map.Entry objects are fresh caller-owned projections. Neither the map nor canonical packed
 * storage retains or pools them. Storage remains payload lanes plus primitive slot/index/topology
 * state; navigation snapshots remain fresh and detached.</p>
 */
final class NoRetainedStructuralEntryTest {
    private static final String PACKAGE = "jdk.m3.collections.";

    private static final List<Class<?>> STORAGE_ROOTS = List.of(
            M3LinkedHashMap.class,
            M3TreeMap.class,
            M3LinkedList.class,
            M3WeakHashMap.class,
            M3BlockingDeque.class,
            M3TransferQueue.class);

    @Test
    void storageRootsAndNestedOwnersHaveNoRetainedEntryNodeBucketOrCellFields() {
        for (Class<?> root : STORAGE_ROOTS) {
            inspectFieldsRecursively(root);
        }
    }

    @Test
    void onlySlotMapDefinesTheExplicitMapEntryCompatibilityProjection() {
        List<String> entryImplementations = new ArrayList<>();
        collectEntryImplementations(SlotMap.class, entryImplementations);
        collectEntryImplementations(OrderedSlotMap.class, entryImplementations);
        for (Class<?> root : STORAGE_ROOTS) {
            collectEntryImplementations(root, entryImplementations);
        }
        entryImplementations.sort(String::compareTo);
        assertEquals(
                List.of(SlotMap.class.getName() + "$LiveEntry"),
                entryImplementations,
                "new collection-owned Map.Entry implementations require explicit API-boundary review");
    }

    @Test
    void liveEntriesAreFreshOutsideCanonicalStorageAndSnapshotsRemainFresh() {
        var hash = new M3LinkedHashMap<Integer, Integer>();
        hash.put(1, 10);
        hash.put(2, 20);
        Map.Entry<Integer, Integer> hashEntry = hash.entrySet().iterator().next();
        Map.Entry<Integer, Integer> hashEntryAgain = hash.entrySet().iterator().next();
        assertNotSame(hashEntry, hashEntryAgain, "hash live API projections are caller-owned");
        assertFalse(retainsIdentity(hash, hashEntry), "map retained caller entry");
        assertFalse(retainsIdentity(hash, hashEntryAgain), "map retained repeated caller entry");
        Object hashStorage = canonicalStorage(hash, "table");
        assertFalse(
                retainsIdentity(hashStorage, hashEntry),
                "PackedHashMap retained an entry API projection as canonical storage");
        assertFalse(
                retainsIdentity(hashStorage, hashEntryAgain),
                "PackedHashMap retained a repeated entry API projection");

        var tree = new M3TreeMap<Integer, Integer>();
        tree.put(1, 10);
        tree.put(2, 20);
        Map.Entry<Integer, Integer> treeEntry = tree.entrySet().iterator().next();
        Map.Entry<Integer, Integer> treeEntryAgain = tree.entrySet().iterator().next();
        assertNotSame(treeEntry, treeEntryAgain, "tree live API projections are caller-owned");
        assertFalse(retainsIdentity(tree, treeEntry), "map retained caller entry");
        assertFalse(retainsIdentity(tree, treeEntryAgain), "map retained repeated caller entry");
        Object treeStorage = canonicalStorage(tree, "tree");
        assertFalse(
                retainsIdentity(treeStorage, treeEntry),
                "PackedTreeMap retained an entry API projection as canonical storage");
        assertFalse(
                retainsIdentity(treeStorage, treeEntryAgain),
                "PackedTreeMap retained a repeated entry API projection");

        hashEntry.setValue(11);
        treeEntry.setValue(11);
        assertEquals(11, hash.get(hashEntry.getKey()));
        assertEquals(11, tree.get(treeEntry.getKey()));
        assertEquals(11, hashEntryAgain.getValue());
        assertEquals(11, treeEntryAgain.getValue());

        assertFreshBurst(hash::firstEntry, "hash firstEntry");
        assertFreshBurst(tree::firstEntry, "tree firstEntry");
        assertFreshBurst(
                () -> hash.entrySet().iterator().next(),
                "hash entrySet iterator projection");
        assertFreshBurst(
                () -> tree.entrySet().iterator().next(),
                "tree entrySet iterator projection");
    }

    private static void assertFreshBurst(
            Supplier<? extends Map.Entry<?, ?>> supplier, String label) {
        Object[] seen = new Object[1_024];
        for (int iteration = 0; iteration < seen.length; iteration++) {
            Map.Entry<?, ?> current = supplier.get();
            for (int prior = 0; prior < iteration; prior++) {
                assertNotSame(
                        seen[prior],
                        current,
                        label + " reused/pool-cycled an Entry identity at " + iteration);
            }
            seen[iteration] = current;
        }
    }

    private static Object canonicalStorage(Object map, String fieldName) {
        try {
            Field storage = map.getClass().getDeclaredField(fieldName);
            assertTrue(storage.trySetAccessible(), () -> "cannot inspect canonical " + fieldName);
            return storage.get(map);
        } catch (ReflectiveOperationException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static void inspectFieldsRecursively(Class<?> type) {
        for (Field field : type.getDeclaredFields()) {
            Class<?> retained = field.getType();
            Class<?> component = retained.isArray() ? retained.getComponentType() : retained;
            assertFalse(
                    Map.Entry.class.isAssignableFrom(component),
                    () -> type.getName() + " retains Map.Entry field " + field.getName()
                            + (Modifier.isStatic(field.getModifiers()) ? " (static cache/pool)" : ""));
            assertFalse(
                    isStructuralCarrier(component),
                    () -> type.getName() + " retains structural object field "
                            + field.getName() + ":" + component.getName());
        }
        for (Class<?> nested : type.getDeclaredClasses()) {
            inspectFieldsRecursively(nested);
        }
    }

    private static boolean isStructuralCarrier(Class<?> type) {
        if (type.isPrimitive()) {
            return false;
        }
        String simple = type.getSimpleName();
        return simple.equals("Node")
                || simple.endsWith("Node")
                || simple.equals("Entry")
                || simple.endsWith("Entry")
                || simple.equals("Bucket")
                || simple.endsWith("Bucket")
                || simple.equals("Cell")
                || simple.endsWith("Cell");
    }

    private static void collectEntryImplementations(Class<?> type, List<String> result) {
        if (type != Map.Entry.class && Map.Entry.class.isAssignableFrom(type)) {
            result.add(type.getName());
        }
        for (Class<?> nested : type.getDeclaredClasses()) {
            collectEntryImplementations(nested, result);
        }
    }

    private static boolean retainsIdentity(Object owner, Object target) {
        return retainsIdentity(owner, target, new ArrayList<>());
    }

    private static boolean retainsIdentity(Object value, Object target, List<Object> seen) {
        if (value == null) {
            return false;
        }
        if (value == target) {
            return true;
        }
        if (seenIdentity(seen, value)) {
            return false;
        }
        seen.add(value);

        Class<?> type = value.getClass();
        if (type.isArray()) {
            if (type.getComponentType().isPrimitive()) {
                return false;
            }
            int length = Array.getLength(value);
            for (int index = 0; index < length; index++) {
                Object element = Array.get(value, index);
                if (element == target) {
                    return true;
                }
                if (element != null
                        && element.getClass().getName().startsWith(PACKAGE)
                        && retainsIdentity(element, target, seen)) {
                    return true;
                }
            }
            return false;
        }
        if (!type.getName().startsWith(PACKAGE)) {
            return false;
        }

        for (Class<?> current = type; current != null && current.getName().startsWith(PACKAGE);
                current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) {
                    continue;
                }
                assertTrue(field.trySetAccessible(), () -> "cannot inspect " + type.getName() + "." + field.getName());
                try {
                    Object retained = field.get(value);
                    if (retained == target || retainsIdentity(retained, target, seen)) {
                        return true;
                    }
                } catch (IllegalAccessException impossible) {
                    throw new AssertionError(impossible);
                }
            }
        }
        return false;
    }

    private static boolean seenIdentity(List<Object> seen, Object candidate) {
        for (Object value : seen) {
            if (value == candidate) {
                return true;
            }
        }
        return false;
    }
}
