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
 * @summary The default methods that this JDK adds to interfaces of Java 21, such as Runnable,
 *          are not operations of an MBean whose interface extends one of them
 * @run main InheritedOperationsTest
 */

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.management.JMX;
import javax.management.MBeanOperationInfo;
import javax.management.MBeanServer;
import javax.management.MBeanServerFactory;
import javax.management.ObjectName;
import javax.management.StandardMBean;

public class InheritedOperationsTest {
    public interface TaskMXBean extends Runnable {
        int getCount();

        default String describe(String text) {
            return text + getCount();
        }
    }

    public static class Task implements TaskMXBean {
        private int count;

        @Override
        public int getCount() {
            return count;
        }

        @Override
        public void run() {
            count++;
        }
    }

    public interface CallMBean extends Callable<String> {}

    public interface SupplyMBean extends Supplier<String> {}

    public interface ApplyMBean extends Function<String, String> {}

    public interface ExecuteMBean extends Executor {}

    public interface ElementsMBean extends List<String> {}

    public interface EntriesMBean extends Map<String, String> {}

    public static void main(String[] args) throws Exception {
        MBeanServer server = MBeanServerFactory.newMBeanServer();
        ObjectName name = new ObjectName("test:type=Task");
        server.registerMBean(new Task(), name);
        check(operations(server, name), Set.of("run", "describe"));
        server.invoke(name, "run", null, null);
        TaskMXBean proxy = JMX.newMXBeanProxy(server, name, TaskMXBean.class);
        proxy.run();
        check(proxy.describe("count "), "count 2");
        check(server.getAttribute(name, "Count"), 2);

        Set<String> call = checkOperations(server, CallMBean.class);
        check(call, Set.of("call"));
        Set<String> supply = checkOperations(server, SupplyMBean.class);
        check(supply, Set.of("get"));
        Set<String> apply = checkOperations(server, ApplyMBean.class);
        check(apply, Set.of("andThen", "apply", "compose"));
        Set<String> execute = checkOperations(server, ExecuteMBean.class);
        check(execute, Set.of("execute"));
        Set<String> elements = checkOperations(server, ElementsMBean.class);
        check(elements.containsAll(List.of("add", "forEach", "reversed", "stream")), true);
        check(elements.contains("copyRangeToArray"), false);
        Set<String> entries = checkOperations(server, EntriesMBean.class);
        check(entries.containsAll(List.of("compute", "forEach", "merge", "put")), true);
    }

    private static <T> Set<String> checkOperations(MBeanServer server, Class<T> type)
            throws Exception {
        ObjectName name = new ObjectName("test:type=" + type.getSimpleName());
        T bean = type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, arguments) -> null));
        server.registerMBean(new StandardMBean(bean, type), name);
        Set<String> operations = operations(server, name);
        for (String operation : operations) {
            check(operation.matches(".*(Monitored|Scoped|Progress)"), false);
        }
        return operations;
    }

    private static Set<String> operations(MBeanServer server, ObjectName name) throws Exception {
        MBeanOperationInfo[] operations = server.getMBeanInfo(name).getOperations();
        System.out.println(name + " " + Arrays.toString(operations));
        Set<String> names = new TreeSet<>();
        for (MBeanOperationInfo operation : operations) {
            names.add(operation.getName());
        }
        return names;
    }

    private static void check(Object found, Object expected) {
        if (!found.equals(expected)) {
            throw new AssertionError(found + " instead of " + expected);
        }
    }
}
