/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Eclipse Collections factories are found on first access through every kind of context
 *          class loader, another provider keeps its effect, and the module descriptor lists none of
 *          them, so a virtual machine that uses no collection does not create their service entries
 *          at start
 * @modules jdk.m3.collections/jdk.m3.collections.eclipse.api.factory:+open
 *          jdk.m3.collections/jdk.m3.collections.eclipse.api.factory.bag
 *          jdk.m3.collections/jdk.m3.collections.eclipse.impl.bag.immutable
 * @run main EclipseFactoryLookupTest
 */

import java.io.IOException;
import java.lang.module.ModuleDescriptor;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import jdk.m3.collections.eclipse.api.factory.Bags;
import jdk.m3.collections.eclipse.api.factory.Lists;
import jdk.m3.collections.eclipse.api.factory.ServiceLoaderUtils;
import jdk.m3.collections.eclipse.api.factory.bag.ImmutableBagFactory;
import jdk.m3.collections.eclipse.impl.bag.immutable.ImmutableBagFactoryImpl;

public class EclipseFactoryLookupTest {
    private static final String LIBRARY = "jdk.m3.collections.eclipse.";
    private static final int SERVICES = 239;
    private static int checks;

    /** A second implementation of one of the library's services, as another jar could carry it. */
    public static class OtherBagFactory extends ImmutableBagFactoryImpl {
    }

    /** Finds classes through the application loader but has no parent, so no module is below it. */
    private static final class Detached extends URLClassLoader {
        Detached(URL... urls) {
            super(urls, null);
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            return Class.forName(name, false, EclipseFactoryLookupTest.class.getClassLoader());
        }
    }

    public static void main(String[] args) throws Exception {
        descriptorListsNoFactory();
        Map<Class<?>, String> services = services();
        ClassLoader application = EclipseFactoryLookupTest.class.getClassLoader();
        everyFactory(services, application, "application loader");
        everyFactory(services, null, "no context loader");
        everyFactory(services, ClassLoader.getPlatformClassLoader(), "platform loader");
        everyFactory(services, new URLClassLoader(new URL[0], application),
                "loader below the application loader");
        everyFactory(services, new URLClassLoader(new URL[0], null),
                "loader that does not reach the module");
        holders();
        otherProvider(application);
        System.out.println("ECLIPSE_FACTORY_LOOKUP_PASS checks=" + checks);
    }

    private static void descriptorListsNoFactory() {
        ModuleDescriptor descriptor = ServiceLoaderUtils.class.getModule().getDescriptor();
        check(descriptor.name().equals("jdk.m3.collections"), "owner module " + descriptor.name());
        check(descriptor.uses().stream().noneMatch(name -> name.startsWith(LIBRARY)),
                "descriptor uses");
        check(descriptor.provides().stream()
                .noneMatch(entry -> entry.service().startsWith(LIBRARY)), "descriptor provides");
    }

    /** The library's table of services and implementations, where the interface exists. */
    private static Map<Class<?>, String> services() throws Exception {
        Field table = ServiceLoaderUtils.class.getDeclaredField("FACTORY_IMPL");
        table.setAccessible(true);
        Map<Class<?>, String> services = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : new TreeMap<>((Map<?, ?>) table.get(null)).entrySet()) {
            try {
                services.put(Class.forName((String) entry.getKey()), (String) entry.getValue());
            } catch (ClassNotFoundException noSuchInterface) {
                // The table also names sixteen Boolean map factories the library does not have.
            }
        }
        check(services.size() == SERVICES, "services found: " + services.size());
        return services;
    }

    private static void everyFactory(Map<Class<?>, String> services, ClassLoader context,
            String message) {
        withContext(context, () -> {
            for (Map.Entry<Class<?>, String> entry : services.entrySet()) {
                Object factory = ServiceLoaderUtils.loadServiceClass(entry.getKey());
                check(factory.getClass().getName().equals(entry.getValue()),
                        message + ": " + entry.getKey().getName() + " found "
                                + factory.getClass().getName());
            }
        });
    }

    private static void holders() {
        check(Lists.immutable.with(1, 2, 3).sumOfInt(Integer::intValue) == 6, "Lists.immutable");
        check(Lists.mutable.with("a", "b").collect(String::length).size() == 2, "Lists.mutable");
        check(Bags.immutable.with("x", "x", "y").occurrencesOf("x") == 2, "Bags.immutable");
    }

    private static void otherProvider(ClassLoader application) throws IOException {
        Path directory = Files.createTempDirectory(Path.of("").toAbsolutePath(), "other-provider-");
        Path entries = Files.createDirectories(directory.resolve("META-INF").resolve("services"));
        Files.writeString(entries.resolve(ImmutableBagFactory.class.getName()),
                OtherBagFactory.class.getName() + "\n");
        URL url = directory.toUri().toURL();

        // Beside the module's own factory: the library refuses to choose, on use of the factory.
        withContext(new URLClassLoader(new URL[] {url}, application), () -> {
            ImmutableBagFactory refused =
                    ServiceLoaderUtils.loadServiceClass(ImmutableBagFactory.class);
            try {
                refused.empty();
            } catch (IllegalStateException expected) {
                String message = expected.getMessage();
                check(message.contains("Found multiple implementations of ImmutableBagFactory")
                                && message.contains("ImmutableBagFactoryImpl, OtherBagFactory"),
                        "message names both: " + message);
                return;
            }
            throw new AssertionError("two factories for one service were not refused");
        });

        // Through a loader that does not reach the module, the other provider is the only one.
        withContext(new Detached(url), () -> {
            ImmutableBagFactory other =
                    ServiceLoaderUtils.loadServiceClass(ImmutableBagFactory.class);
            check(other.getClass() == OtherBagFactory.class,
                    "the only visible provider is used: " + other.getClass());
        });
    }

    private static void withContext(ClassLoader context, Runnable action) {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(context);
        try {
            action.run();
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
