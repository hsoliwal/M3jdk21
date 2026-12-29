/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary The rows and the fingerprint of a class index do not depend on the order in which the
 *          VM returns methods
 * @modules java.base/jdk.internal.mindex
 * @run main ClassIndexOrderTest
 */

import java.util.ArrayList;
import java.util.List;
import jdk.internal.mindex.M3CI;
import jdk.internal.mindex.M3MemberKind;

public final class ClassIndexOrderTest {
    /** The VM sorts by the address of the name, which follows the order of the class file. */
    interface Backwards {
        void orderTestNameJ();
        void orderTestNameI();
        void orderTestNameH();
        void orderTestNameG(String text);
        void orderTestNameG(int number);
        void orderTestNameF();
        void orderTestNameE();
        void orderTestNameD();
        void orderTestNameC();
        void orderTestNameB();
        void orderTestNameA();
    }

    private ClassIndexOrderTest() { }

    public static void main(String[] args) {
        M3CI index = M3CI.compile(Backwards.class);
        int[] rows = index.memberRows(index.classRow(1, Backwards.class.getName()),
                M3MemberKind.METHOD);
        List<String> found = new ArrayList<>();
        for (int row : rows) found.add(index.memberName(row) + index.memberDescriptor(row));
        List<String> sorted = found.stream().sorted().toList();
        if (found.size() != Backwards.class.getDeclaredMethods().length || !found.equals(sorted)) {
            throw new AssertionError("methods in the order of the VM: " + found);
        }
    }
}
