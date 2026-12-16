package io.github.git13166956007.dsh.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.git13166956007.dsh.plugin.DshPlugin;
import io.github.git13166956007.dsh.plugin.PluginContext;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class DshRuntimePluginLoadingTest {
    @Test
    void loadsPluginsDeclaredByJarServiceFile() throws Exception {
        Path directory = Files.createTempDirectory("dsh-plugins");
        Path jar = directory.resolve("demo.jar");
        try (OutputStream output = Files.newOutputStream(jar);
             JarOutputStream archive = new JarOutputStream(output)) {
            archive.putNextEntry(new JarEntry("META-INF/services/io.github.git13166956007.dsh.plugin.DshPlugin"));
            archive.write(DemoPlugin.class.getName().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            archive.closeEntry();
        }

        DshRuntime runtime = new DshRuntime();
        runtime.start();
        assertEquals(java.util.List.of("jar-demo"), runtime.loadPlugins(directory));
        assertEquals(java.util.List.of(), runtime.loadPlugins(directory));
        assertEquals(java.util.List.of("jar-demo"), runtime.pluginIds());
        assertEquals("0.1.0", runtime.pluginInfo().get(0).version());
        assertEquals(true, runtime.pluginInfo().get(0).dynamic());
        runtime.close();
    }

    @Test
    void ordersJarPluginsByDependenciesAndReloadsTheirEffects() throws Exception {
        Path directory = Files.createTempDirectory("dsh-plugin-deps");
        writeServiceJar(directory.resolve("a-dependent.jar"), DependentPlugin.class);
        writeServiceJar(directory.resolve("z-dependency.jar"), DependencyPlugin.class);
        DependencyPlugin.starts.set(0);
        DependentPlugin.starts.set(0);
        DependentPlugin.closes.set(0);

        DshRuntime runtime = new DshRuntime();
        runtime.start();

        assertEquals(java.util.List.of("jar-dependency", "jar-dependent"), runtime.loadPlugins(directory));
        assertEquals(1, DependencyPlugin.starts.get());
        assertEquals(1, DependentPlugin.starts.get());
        assertEquals(java.util.List.of("jar-dependent", "jar-dependency"), runtime.unloadPlugins());
        assertEquals(1, DependentPlugin.closes.get());

        assertEquals(java.util.List.of("jar-dependency", "jar-dependent"), runtime.reloadPlugins(directory));
        assertEquals(2, DependencyPlugin.starts.get());
        assertEquals(2, DependentPlugin.starts.get());
        runtime.close();
    }

    @Test
    void rejectsMissingPluginDependencies() throws Exception {
        Path directory = Files.createTempDirectory("dsh-plugin-missing");
        writeServiceJar(directory.resolve("missing.jar"), MissingDependencyPlugin.class);

        DshRuntime runtime = new DshRuntime();
        runtime.start();

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> runtime.loadPlugins(directory));
        assertEquals(java.util.List.of(), runtime.pluginIds());
        runtime.close();
    }

    @Test
    void loadsManifestPluginLazilyAndValidatesManifestMetadata() throws Exception {
        Path directory = Files.createTempDirectory("dsh-plugins-manifest");
        writeManifestJar(directory.resolve("manifest-demo.jar"), ManifestPlugin.class.getName(), """
                DSH-Plugin-Id: manifest-demo
                DSH-Plugin-Version: 1.2.0
                DSH-Plugin-Class: %s
                """.formatted(ManifestPlugin.class.getName()));
        ManifestPlugin.instantiations.set(0);

        DshRuntime runtime = new DshRuntime();
        runtime.start();
        assertEquals(java.util.List.of("manifest-demo"), runtime.loadPlugins(directory));
        assertEquals("1.2.0", runtime.pluginInfo().get(0).version());
        runtime.close();
    }

    @Test
    void rejectsManifestImplementationMismatch() throws Exception {
        Path directory = Files.createTempDirectory("dsh-plugins-manifest-mismatch");
        writeManifestJar(directory.resolve("mismatch.jar"), ManifestPlugin.class.getName(), """
                DSH-Plugin-Id: mismatch
                DSH-Plugin-Version: 2.0.0
                DSH-Plugin-Class: %s
                """.formatted(ManifestPlugin.class.getName()));

        DshRuntime runtime = new DshRuntime();
        runtime.start();
        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                () -> runtime.loadPlugins(directory));
        assertEquals(java.util.List.of(), runtime.pluginIds());
        runtime.close();
    }

    @Test
    void rejectsUnpinnedPluginJarWhenAllowlistExists() throws Exception {
        Path directory = Files.createTempDirectory("dsh-plugins-pinned");
        writeServiceJar(directory.resolve("pinned-demo.jar"), DemoPlugin.class);
        Files.writeString(directory.resolve("plugins.sha256"),
                "# test allowlist\nnot-a-real-hash  pinned-demo.jar\n");

        DshRuntime runtime = new DshRuntime();
        runtime.start();
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> runtime.loadPlugins(directory));
        assertEquals(java.util.List.of(), runtime.pluginIds());
        runtime.close();
    }

    private static void writeServiceJar(Path jar, Class<?> plugin) throws Exception {
        try (OutputStream output = Files.newOutputStream(jar);
             JarOutputStream archive = new JarOutputStream(output)) {
            archive.putNextEntry(new JarEntry("META-INF/services/io.github.git13166956007.dsh.plugin.DshPlugin"));
            archive.write(plugin.getName().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            archive.closeEntry();
        }
    }

    private static void writeManifestJar(Path jar, String implementation, String manifest) throws Exception {
        try (OutputStream output = Files.newOutputStream(jar);
             JarOutputStream archive = new JarOutputStream(output)) {
            Path pluginClass = Path.of("build/classes/java/test", implementation.replace('.', '/')
                    + ".class");
            if (Files.exists(pluginClass)) {
                archive.putNextEntry(new JarEntry(implementation.replace('.', '/') + ".class"));
                Files.copy(pluginClass, archive);
                archive.closeEntry();
            }
            archive.putNextEntry(new JarEntry("META-INF/MANIFEST.MF"));
            archive.write(manifest.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            archive.closeEntry();
        }
    }

    public static final class DemoPlugin implements DshPlugin {
        @Override
        public String id() {
            return "jar-demo";
        }

        @Override
        public void start(PluginContext context) {
        }
    }

    public static final class ManifestPlugin implements DshPlugin {
        private static final AtomicInteger instantiations = new AtomicInteger();

        @Override
        public String id() {
            return "manifest-demo";
        }

        @Override
        public String version() {
            return "1.2.0";
        }

        @Override
        public void start(PluginContext context) {
        }
    }

    public static final class DependencyPlugin implements DshPlugin {
        private static final AtomicInteger starts = new AtomicInteger();

        @Override
        public String id() {
            return "jar-dependency";
        }

        @Override
        public String version() {
            return "1.0.0";
        }

        @Override
        public void start(PluginContext context) {
            starts.incrementAndGet();
        }
    }

    public static final class DependentPlugin implements DshPlugin {
        private static final AtomicInteger starts = new AtomicInteger();
        private static final AtomicInteger closes = new AtomicInteger();

        @Override
        public String id() {
            return "jar-dependent";
        }

        @Override
        public Set<String> dependencies() {
            return Set.of("jar-dependency");
        }

        @Override
        public void start(PluginContext context) {
            starts.incrementAndGet();
            context.effect(() -> closes.incrementAndGet());
        }
    }

    public static final class MissingDependencyPlugin implements DshPlugin {
        @Override
        public String id() {
            return "jar-missing";
        }

        @Override
        public Set<String> dependencies() {
            return Set.of("does-not-exist");
        }

        @Override
        public void start(PluginContext context) {
        }
    }
}
