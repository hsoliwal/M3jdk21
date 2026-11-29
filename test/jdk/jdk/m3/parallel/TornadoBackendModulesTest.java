/*
 * Copyright 2026 Hitesh Soliwal and contributors.
 * SPDX-License-Identifier: Apache-2.0
 */

import java.io.InputStream;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReference;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import uk.ac.manchester.tornado.runtime.TornadoBackendProvider;
import uk.ac.manchester.tornado.runtime.TornadoCoreRuntime;
import uk.ac.manchester.tornado.runtime.common.TornadoOptions;

/**
 * Installed-image acceptance test for the real fork's selectable driver modules.
 * Like TornadoParallelTest, this is an explicit integration test, not an automatic
 * jtreg test for ordinary JDK images without the optional Tornado modules.
 *
 * <p>Run in a fresh VM as {@code TornadoBackendModulesTest installed enabled},
 * where each argument is a comma-separated list of opencl, cuda and metal. The
 * second argument may be {@code all} to expect the fork's empty/default filter.
 * For example, {@code opencl,cuda,metal cuda} expects all three installed drivers
 * and only CUDA selected by the effective {@code tornado.enabled.backends}
 * property. Supply that property through the launcher or ordinary JVM options;
 * the test does not set, clear or override it.</p>
 *
 * <p>Compile with preview enabled for Java 21 and {@code --add-modules
 * tornado.runtime}. Run with the image's {@code m3-parallel} launcher, or with
 * preview and the Tornado runtime and installed drivers resolved explicitly.
 * A later {@code -Dtornado.enabled.backends=...} argument can exercise an
 * explicit override of the launcher's default. Use a separate VM for each
 * filter because the fork caches runtime options at class initialization.</p>
 *
 * <p>This checks installed module identity, both forms of service registration,
 * actual service discovery, and the real runtime's lazy backend count. It does
 * not request a backend or device, invoke a backend factory, load device native
 * libraries, compile a kernel or qualify accelerator hardware.</p>
 */
public final class TornadoBackendModulesTest {
    private static final String SERVICE = TornadoBackendProvider.class.getName();
    private static final String SERVICE_RESOURCE = "META-INF/services/" + SERVICE;
    private static final Map<String, String> PROVIDERS = Map.of(
            "opencl", "uk.ac.manchester.tornado.drivers.opencl.OCLTornadoDriverProvider",
            "cuda", "uk.ac.manchester.tornado.drivers.cuda.CUDATornadoDriverProvider",
            "metal", "uk.ac.manchester.tornado.drivers.metal.MetalTornadoDriverProvider");
    private static final List<String> CORE_MODULES = List.of(
            "tornado.api", "tornado.runtime", "tornado.drivers.common",
            "tornado.tc.check", "tornado.tc.codegen", "tornado.tc.debug",
            "tornado.tc.frontend", "tornado.tc.ir", "tornado.tc.lower",
            "tornado.tc.opt", "tornado.tc.runtime", "tornado.tc.selftest",
            "tornado.tc.tornado", "m3.parallel", "m3.parallel.bulk.provider",
            "jdk.m3.tornado");
    private static int checks;

    private TornadoBackendModulesTest() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException(
                    "usage: TornadoBackendModulesTest <installed CSV> <enabled CSV|all>");
        }
        Set<String> installed = names(args[0]);
        Set<String> enabled = "all".equals(args[1]) ? installed : names(args[1]);
        Set<String> selected = new TreeSet<>(installed);
        selected.retainAll(enabled);
        require(!selected.isEmpty(), "this acceptance run must select an installed backend");

        ModuleFinder system = ModuleFinder.ofSystem();
        for (String name : CORE_MODULES) {
            installedModule(system, name);
        }
        Map<String, String> expectedProviders = new TreeMap<>();
        for (String backend : new TreeSet<>(PROVIDERS.keySet())) {
            String moduleName = "tornado.drivers." + backend;
            require(system.find(moduleName).isPresent() == installed.contains(backend),
                    "installed driver selection differs for " + moduleName
                            + "; expected installed=" + installed);
            if (installed.contains(backend)) {
                ModuleReference reference = installedModule(system, moduleName);
                String provider = PROVIDERS.get(backend);
                List<String> declarations = reference.descriptor().provides().stream()
                        .filter(value -> value.service().equals(SERVICE))
                        .flatMap(value -> value.providers().stream()).toList();
                require(declarations.equals(List.of(provider)),
                        moduleName + " module descriptor provider: " + declarations);
                try (var reader = reference.open();
                     InputStream input = reader.open(SERVICE_RESOURCE).orElseThrow(
                             () -> new AssertionError(moduleName + " lacks " + SERVICE_RESOURCE))) {
                    List<String> resourceProviders = new String(input.readAllBytes(),
                            StandardCharsets.UTF_8).lines()
                            .map(line -> line.split("#", 2)[0].strip())
                            .filter(line -> !line.isEmpty()).toList();
                    require(resourceProviders.equals(List.of(provider)),
                            moduleName + " service resource provider: " + resourceProviders);
                }
                expectedProviders.put(moduleName, provider);
            }
        }

        Map<String, String> discovered = new TreeMap<>();
        for (ServiceLoader.Provider<TornadoBackendProvider> provider
                : ServiceLoader.load(TornadoBackendProvider.class).stream().toList()) {
            Class<? extends TornadoBackendProvider> type = provider.type();
            imageClass(type);
            String previous = discovered.put(type.getModule().getName(), type.getName());
            require(previous == null, "duplicate backend provider in " + type.getModule());
        }
        require(discovered.equals(expectedProviders),
                "discovered providers=" + discovered + "; expected=" + expectedProviders);
        imageClass(TornadoCoreRuntime.class);
        imageClass(TornadoOptions.class);

        String filter = TornadoOptions.ENABLED_BACKENDS;
        if ("all".equals(args[1])) {
            require(filter.isBlank(), "expected empty/default backend filter, found " + filter);
        } else {
            require(!filter.isBlank() && names(filter).equals(enabled),
                    "effective backend filter=" + filter + "; expected=" + enabled);
        }
        // This public method reads the lazy slot count. getBackend(), getBackendType(),
        // getDefaultDevice() and provider.createBackend() would cross the device boundary.
        int backendCount = TornadoCoreRuntime.getTornadoRuntime().getNumBackends();
        require(backendCount == selected.size(),
                "runtime backend count=" + backendCount + "; selected=" + selected);
        System.out.println("PASS TornadoBackendModulesTest installed=" + installed
                + " enabled=" + selected + " checks=" + checks);
    }

    private static Set<String> names(String csv) {
        Set<String> names = new TreeSet<>();
        for (String item : csv.split(",", -1)) {
            String name = item.strip().toLowerCase(Locale.ROOT);
            if (!PROVIDERS.containsKey(name)) {
                throw new IllegalArgumentException("unknown backend in CSV: " + csv);
            }
            names.add(name);
        }
        return names;
    }

    private static ModuleReference installedModule(ModuleFinder finder, String name) {
        ModuleReference reference = finder.find(name).orElseThrow(
                () -> new AssertionError("module missing from installed image: " + name));
        require(reference.location().map(location -> location.toString().equals("jrt:/" + name))
                        .orElse(false),
                name + " must come from the installed image: " + reference.location());
        return reference;
    }

    private static void imageClass(Class<?> type) {
        Module module = type.getModule();
        require(module.isNamed() && module.getLayer() == ModuleLayer.boot(),
                type.getName() + " must come from a named boot-layer module: " + module);
        String resource = "/" + type.getName().replace('.', '/') + ".class";
        URL location = type.getResource(resource);
        require(location != null
                        && location.toExternalForm().equals("jrt:/" + module.getName() + resource),
                type.getName() + " must load from the installed image: " + location);
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
