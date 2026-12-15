package org.pacos.core.component.plugin.manager.isolation;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Set;
import java.util.function.Supplier;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.core.component.plugin.manager.isolation.fixture.PluginCache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SelectivePluginClassLoaderTest {

    @TempDir
    Path tempDir;

    @Test
    void whenLoadPackagedFixtureWithParentFirstThenHostClassIsReused() throws Exception {
        try (URLClassLoader loader = new URLClassLoader(fixtureUrls(), getClass().getClassLoader())) {
            assertSame(PluginCache.class, loader.loadClass(PluginCache.class.getName()));
        }
    }

    @Test
    void whenLoadPrivateFixtureInTwoRuntimesThenStaticStateIsIndependentAndContractIsShared() throws Exception {
        URL[] urls = fixtureUrls();
        Set<String> privatePackages = Set.of(PluginCache.class.getPackageName() + ".");
        try (var first = new SelectivePluginClassLoader(urls, getClass().getClassLoader(), privatePackages);
             var second = new SelectivePluginClassLoader(urls, getClass().getClassLoader(), privatePackages)) {
            Class<?> firstType = first.loadClass(PluginCache.class.getName());
            Class<?> secondType = second.loadClass(PluginCache.class.getName());

            assertSame(first, firstType.getClassLoader());
            assertSame(second, secondType.getClassLoader());
            assertNotSame(firstType, secondType);
            assertNotSame(PluginCache.class, firstType);
            assertSame(Supplier.class, first.loadClass(Supplier.class.getName()));
            assertSame(Supplier.class, second.loadClass(Supplier.class.getName()));

            Supplier<?> firstCache = (Supplier<?>) firstType.getConstructor().newInstance();
            Supplier<?> secondCache = (Supplier<?>) secondType.getConstructor().newInstance();
            assertEquals(1, firstCache.get());
            assertEquals(2, firstCache.get());
            assertEquals(1, secondCache.get());
        }
    }

    @Test
    void whenPrivateClassIsMissingThenLoaderDoesNotFallBackToHost() throws Exception {
        URL[] urls = new URL[0];
        Set<String> privatePackages = Set.of(PluginCache.class.getPackageName() + ".");
        try (var loader = new SelectivePluginClassLoader(urls, getClass().getClassLoader(), privatePackages)) {
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass(PluginCache.class.getName()));
        }
    }

    @Test
    void whenGetPrivateResourceThenOnlyLocalArchiveIsVisible() throws Exception {
        URL[] urls = fixtureUrls();
        Set<String> privatePackages = Set.of(PluginCache.class.getPackageName() + ".");
        String resource = PluginCache.class.getName().replace('.', '/') + ".class";
        try (var loader = new SelectivePluginClassLoader(urls, getClass().getClassLoader(), privatePackages)) {
            URL local = loader.getResource(resource);
            assertNotNull(local);
            assertTrue(local.toExternalForm().contains("fixture.jar"));
            assertEquals(1, Collections.list(loader.getResources(resource)).size());
        }
        try (var loader = new SelectivePluginClassLoader(new URL[0], getClass().getClassLoader(), privatePackages)) {
            assertNull(loader.getResource(resource));
            assertTrue(Collections.list(loader.getResources(resource)).isEmpty());
        }
    }

    private URL[] fixtureUrls() throws IOException {
        Path jar = tempDir.resolve("fixture.jar");
        String classPath = PluginCache.class.getName().replace('.', '/') + ".class";
        try (var input = PluginCache.class.getResourceAsStream("/" + classPath);
             var output = new JarOutputStream(Files.newOutputStream(jar))) {
            assertNotNull(input);
            output.putNextEntry(new JarEntry(classPath));
            input.transferTo(output);
            output.closeEntry();
        }
        return new URL[]{jar.toUri().toURL()};
    }
}
