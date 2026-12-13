package org.pacos.core.component.plugin.manager.isolation;

import java.io.IOException;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.hsqldb.jdbc.JDBCDriver;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.SpringVersion;
import org.springframework.data.core.TypeInformation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.expression.ExpressionParser;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;

final class PluginArtifactArchive {

    private PluginArtifactArchive() {
    }

    static URL[] createBundled(Path fixture, Path plugin, Class<?>... fixtureTypes) throws IOException {
        writeFixture(fixture, fixtureTypes);
        Set<URL> urls = new LinkedHashSet<>();
        urls.add(fixture.toUri().toURL());
        urls.add(plugin.toUri().toURL());
        Path directory = Files.createDirectory(fixture.resolveSibling(fixture.getFileName() + "-libs"));
        String prefix = "META-INF/pacos/lib/";
        try (var archive = new JarFile(plugin.toFile())) {
            for (var entry : archive.stream().filter(candidate -> !candidate.isDirectory()
                    && candidate.getName().startsWith(prefix)).toList()) {
                String name = entry.getName().substring(prefix.length());
                if (!name.matches("[A-Za-z0-9][A-Za-z0-9_.+-]*[.]jar")) {
                    throw new IOException("Unexpected private library: " + name);
                }
                Path library = directory.resolve(name);
                try (var input = archive.getInputStream(entry)) {
                    Files.copy(input, library);
                }
                urls.add(library.toUri().toURL());
            }
        }
        if (urls.size() == 2) {
            throw new IOException("No bundled private libraries in " + plugin);
        }
        return urls.toArray(URL[]::new);
    }

    private static void writeFixture(Path fixture, Class<?>... fixtureTypes) throws IOException {
        try (var output = new JarOutputStream(Files.newOutputStream(fixture))) {
            for (Class<?> type : fixtureTypes) {
                String name = type.getName().replace('.', '/') + ".class";
                try (var source = type.getResourceAsStream("/" + name)) {
                    if (source == null) {
                        throw new IOException("Missing fixture " + name);
                    }
                    output.putNextEntry(new JarEntry(name));
                    source.transferTo(output);
                    output.closeEntry();
                }
            }
        }
    }

    static URL[] create(Path fixture, Path plugin, boolean extended, Class<?>... fixtureTypes) throws IOException {
        writeFixture(fixture, fixtureTypes);
        Set<URL> urls = new LinkedHashSet<>();
        urls.add(fixture.toUri().toURL());
        urls.add(plugin.toUri().toURL());
        for (Class<?> type : new Class<?>[]{SpringVersion.class, BeanFactory.class, AnnotationConfigApplicationContext.class,
                ProxyFactory.class, ExpressionParser.class, DriverManagerDataSource.class, JpaTransactionManager.class,
                PlatformTransactionManager.class, TypeInformation.class, JpaRepository.class,
                WebApplicationContext.class, DispatcherServlet.class, SpringBootVersion.class,
                ConditionalOnMissingBean.class, Flyway.class}) {
            urls.add(type.getProtectionDomain().getCodeSource().getLocation());
        }
        if (extended) {
            for (Class<?> type : new Class<?>[]{JsonFactory.class, ObjectMapper.class, YAMLFactory.class,
                    JavaTimeModule.class, JDBCDriver.class, HikariDataSource.class}) {
                urls.add(type.getProtectionDomain().getCodeSource().getLocation());
            }
        }
        var descriptors = Flyway.class.getClassLoader().getResources(
                "META-INF/services/org.flywaydb.core.extensibility.Plugin");
        while (descriptors.hasMoreElements()) {
            if (descriptors.nextElement().openConnection() instanceof JarURLConnection connection) {
                urls.add(connection.getJarFileURL());
            }
        }
        return urls.toArray(URL[]::new);
    }
}
