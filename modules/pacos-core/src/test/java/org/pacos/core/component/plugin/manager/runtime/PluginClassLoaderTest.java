package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.net.URL;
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
}
