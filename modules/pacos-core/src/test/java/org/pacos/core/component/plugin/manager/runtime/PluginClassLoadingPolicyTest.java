package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import jakarta.persistence.Entity;
import javax.sql.DataSource;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaadin.flow.component.Component;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.hibernate.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.base.utils.ObjectMapperUtils;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.plugin.probe.PrivateDependency;
import org.springframework.core.SpringVersion;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginClassLoadingPolicyTest {

    private static final String PRIVATE_CLASS = PrivateDependency.class.getName();
    private static final String PRIVATE_RESOURCE = PRIVATE_CLASS.replace('.', '/') + ".class";
    private static final String SERVICE = "META-INF/services/org.flywaydb.core.extensibility.Plugin";
    private static final String SHARED_SERVICE = "META-INF/services/java.sql.Driver";
    private static final String MIGRATION = "db/migration/probe/V1__init.sql";
    private static final String MODULE = "probe-module.properties";
    private static final String SPRING = "META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports";

    @TempDir
    Path tempDir;

    private URL parentArchive;
    private URL localArchive;

    @BeforeEach
    void prepareArchives() throws IOException {
        parentArchive = createArchive("parent.jar", "parent");
        localArchive = createArchive("local.jar", "local");
    }

    @Test
    void whenUseLegacyPolicyThenParentClassAndResourcesRemainPreferred() throws Exception {
        try (var parent = new URLClassLoader(new URL[]{parentArchive}, getClass().getClassLoader());
             var loader = new PluginClassLoader(new URL[]{localArchive}, parent)) {
            assertSame(PrivateDependency.class, loader.loadClass(PRIVATE_CLASS));
            assertEquals("parent", read(loader.getResource(MIGRATION)));
            assertEquals(2, Collections.list(loader.getResources(MIGRATION)).size());
        }
    }

    @Test
    void whenUseIsolatedPolicyThenPrivateClassAndResourcesAreLocalOnly() throws Exception {
        try (var parent = new URLClassLoader(new URL[]{parentArchive}, getClass().getClassLoader());
             var loader = new PluginClassLoader(new URL[]{localArchive}, parent,
                     PluginClassLoadingPolicy.isolated("probe"))) {
            var type = loader.loadClass(PRIVATE_CLASS);
            assertSame(loader, type.getClassLoader());
            assertNotSame(PrivateDependency.class, type);
            assertTrue(loader.getResource(PRIVATE_RESOURCE).toExternalForm().contains("local.jar"));
            for (String resource : List.of(MIGRATION, MODULE, SPRING, SERVICE)) {
                assertEquals("local", read(loader.getResource(resource)));
                assertEquals(1, Collections.list(loader.getResources(resource)).size());
            }
            String sharedClass = WindowConfig.class.getName().replace('.', '/') + ".class";
            assertEquals(parent.getResource(sharedClass), loader.getResource(sharedClass));
            assertEquals(Collections.list(parent.getResources(sharedClass)),
                    Collections.list(loader.getResources(sharedClass)));
            assertTrue(Collections.list(loader.getResources(SHARED_SERVICE)).stream()
                    .anyMatch(resource -> resource.toExternalForm().contains("local.jar")));
        }
    }

    @Test
    void whenPrivateDependencyIsMissingThenNeverFallBackToParent() throws Exception {
        try (var parent = new URLClassLoader(new URL[]{parentArchive}, getClass().getClassLoader());
             var loader = new PluginClassLoader(new URL[0], parent, PluginClassLoadingPolicy.isolated("probe"))) {
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass(PRIVATE_CLASS));
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass(SpringVersion.class.getName()));
            assertNull(loader.getResource(MIGRATION));
            assertTrue(Collections.list(loader.getResources(SERVICE)).isEmpty());
        }
    }

    @Test
    void whenLoadPrivateLibrariesThenSharePlatformContractsWithParent() throws Exception {
        URL[] urls = List.of(SpringVersion.class, Flyway.class, HikariDataSource.class, ObjectMapper.class, JsonFactory.class)
                .stream().map(type -> type.getProtectionDomain().getCodeSource().getLocation()).toArray(URL[]::new);
        try (var first = new PluginClassLoader(urls, getClass().getClassLoader(), PluginClassLoadingPolicy.isolated("probe"));
             var second = new PluginClassLoader(urls, getClass().getClassLoader(), PluginClassLoadingPolicy.isolated("probe"))) {
            for (var type : List.of(SpringVersion.class, Flyway.class, HikariDataSource.class, ObjectMapper.class, JsonFactory.class)) {
                var privateType = first.loadClass(type.getName());
                assertSame(first, privateType.getClassLoader());
                assertNotSame(type, privateType);
                assertNotSame(privateType, second.loadClass(type.getName()));
            }
            for (var type : List.of(WindowConfig.class, Component.class, String.class, Entity.class,
                    DataSource.class, Session.class, ObjectMapperUtils.class, JsonMapper.class)) {
                assertSame(type, first.loadClass(type.getName()));
            }
        }
    }

    @Test
    void whenSharedContractIsMissingFromParentThenRejectLocalDuplicate() throws Exception {
        String name = WindowConfig.class.getName();
        var parent = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String candidate, boolean resolve) throws ClassNotFoundException {
                if (candidate.equals(name)) {
                    throw new ClassNotFoundException(candidate);
                }
                return super.loadClass(candidate, resolve);
            }
        };
        try (var loader = new PluginClassLoader(new URL[]{localArchive}, parent, PluginClassLoadingPolicy.isolated("probe"))) {
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass(name));
        }
    }

    @Test
    void whenConfigureInvalidPackageThenRejectPolicy() {
        assertThrows(IllegalArgumentException.class, () -> PluginClassLoadingPolicy.isolated("../probe"));
    }

    private URL createArchive(String name, String content) throws IOException {
        Path file = tempDir.resolve(name);
        try (var output = new JarOutputStream(Files.newOutputStream(file))) {
            for (var type : List.of(PrivateDependency.class, WindowConfig.class)) {
                String resource = type.getName().replace('.', '/') + ".class";
                try (var input = type.getResourceAsStream("/" + resource)) {
                    output.putNextEntry(new JarEntry(resource));
                    input.transferTo(output);
                    output.closeEntry();
                }
            }
            for (String resource : List.of(MIGRATION, MODULE, SPRING, SERVICE, SHARED_SERVICE)) {
                output.putNextEntry(new JarEntry(resource));
                output.write(content.getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        return file.toUri().toURL();
    }

    private static String read(URL resource) throws IOException {
        try (var input = resource.openStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
