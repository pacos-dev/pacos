package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.net.JarURLConnection;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import com.vaadin.flow.internal.ReflectionCache;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import org.pacos.core.component.plugin.manager.isolation.fixture.PluginCache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Registers a test-specific Vaadin cache clearing action")
class PluginClassLoaderTest {

    @TempDir
    Path tempDir;

    private URL[] urls;
    private ClassLoader parent;

    @BeforeEach
    void prepareArchive() throws IOException {
        String name = PluginCache.class.getName();
        String path = name.replace('.', '/') + ".class";
        Path jar = tempDir.resolve("fixture.jar");
        try (var input = PluginCache.class.getResourceAsStream("/" + path);
             var output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry(path));
            input.transferTo(output);
            output.closeEntry();
            output.putNextEntry(new JarEntry("plugin-local-resource.txt"));
            output.write(new byte[]{(byte) 202, 2, 3});
            output.closeEntry();
        }
        urls = new URL[]{jar.toUri().toURL()};
        parent = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String className, boolean resolve) throws ClassNotFoundException {
                if (name.equals(className)) {
                    throw new ClassNotFoundException(className);
                }
                return super.loadClass(className, resolve);
            }
        };
    }

    @Test
    void whenClosePluginLoaderThenOnlyOwnedMetadataIsEvicted() throws Exception {
        var cache = new ReflectionCache<Object, String>(Class::getName);
        try (var first = new PluginClassLoader(urls, parent);
             var second = new PluginClassLoader(urls, parent)) {
            var firstType = first.loadClass(PluginCache.class.getName());
            var secondType = second.loadClass(PluginCache.class.getName());
            assertNotSame(firstType, secondType);
            assertSame(first, firstType.getClassLoader());
            assertSame(String.class, first.loadClass(String.class.getName()));

            cache.get(firstType);
            cache.get(secondType);
            cache.get(String.class);
            first.close();

            assertFalse(cache.contains(firstType));
            assertTrue(cache.contains(secondType));
            assertTrue(cache.contains(String.class));

            second.close();

            assertFalse(cache.contains(secondType));
            assertTrue(cache.contains(String.class));
        }
    }

    @Test
    void whenMetadataEvictionFailsThenRetainOwnershipForRetry() throws Exception {
        var cache = new ReflectionCache<Object, String>(Class::getName);
        try (var loader = new PluginClassLoader(urls, parent)) {
            var type = loader.loadClass(PluginCache.class.getName());
            var attempts = new AtomicInteger();
            Consumer<Class<?>> action = candidate -> {
                if (candidate == type && attempts.incrementAndGet() == 1) {
                    throw new IllegalStateException("Metadata eviction failed");
                }
            };
            var registration = ReflectionCache.addClearAllAction(action);
            try {
                cache.get(type);
                assertThrows(IllegalStateException.class, loader::close);
                cache.get(type);

                loader.close();

                assertFalse(cache.contains(type));
                loader.close();
                assertEquals(2, attempts.get());
            } finally {
                registration.remove();
                cache.clear(type);
            }
        }
    }

    @Test
    void whenReadParentResourceAndClosePluginThenSharedArchiveRemainsOpen() throws Exception {
        Path archive = tempDir.resolve("host.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(archive))) {
            output.putNextEntry(new JarEntry("host-resource.txt"));
            output.write(new byte[]{1, 2, 3});
            output.closeEntry();
        }
        try (var host = new URLClassLoader(new URL[]{archive.toUri().toURL()}, parent);
             var plugin = new PluginClassLoader(urls, host)) {
            var connection = (JarURLConnection) host.getResource("host-resource.txt").openConnection();
            try (var hostJar = connection.getJarFile()) {
                try (var stream = plugin.getResourceAsStream("host-resource.txt")) {
                    assertNotNull(stream);
                    assertEquals(1, stream.read());
                }
                plugin.close();
                assertNotNull(hostJar.getJarEntry("host-resource.txt"));
                try (var stream = host.getResourceAsStream("host-resource.txt")) {
                    assertNotNull(stream);
                    assertEquals(1, stream.read());
                }
            }
        }
    }

    @Test
    void whenCloseLoaderWithOpenLocalResourceThenCloseOwnedStream() throws Exception {
        String resource = "plugin-local-resource.txt";
        try (var loader = new PluginClassLoader(urls, parent)) {
            try (var stream = loader.getResourceAsStream(resource)) {
                assertNotNull(stream);
                assertEquals(202, stream.read());
                loader.close();
                assertThrows(IOException.class, stream::read);
            }
        }
    }

    @Test
    void whenOpenLocalResourceUrlThenConnectionDoesNotCacheArchive() throws Exception {
        try (var loader = new PluginClassLoader(urls, parent)) {
            var resource = loader.getResource("plugin-local-resource.txt");
            assertNotNull(resource);
            var connection = (JarURLConnection) resource.openConnection();
            assertFalse(connection.getUseCaches());
            try (var stream = connection.getInputStream()) {
                assertEquals(202, stream.read());
            }
        }
    }

    @Test
    void whenEnumerateLocalResourcesThenConnectionsDoNotCacheArchives() throws Exception {
        try (var loader = new PluginClassLoader(urls, parent)) {
            var resources = loader.getResources("plugin-local-resource.txt");
            assertTrue(resources.hasMoreElements());
            var connection = (JarURLConnection) resources.nextElement().openConnection();
            assertFalse(connection.getUseCaches());
            try (var stream = connection.getInputStream()) {
                assertEquals(202, stream.read());
            }
        }
    }

    @Test
    void whenOpenAnotherLocalJarResourceThenReadRequestedEntryWithoutCaching() throws Exception {
        try (var loader = new PluginClassLoader(urls, parent)) {
            var resource = loader.findResource("plugin-local-resource.txt");
            assertNotNull(resource);
            var relative = loader.findResource(PluginCache.class.getName().replace('.', '/') + ".class");
            assertNotNull(relative);
            assertEquals(resource.toExternalForm().split("!/", 2)[0],
                    relative.toExternalForm().split("!/", 2)[0]);
            var connection = (JarURLConnection) relative.openConnection();
            assertFalse(connection.getUseCaches());
            try (var stream = connection.getInputStream()) {
                assertEquals(202, stream.read());
                assertEquals(254, stream.read());
            }
        }
    }
}
