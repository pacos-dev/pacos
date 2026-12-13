package org.pacos.core.component.plugin.manager.isolation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.pacos.core.component.plugin.manager.isolation.persistence.FlywayFixture;
import org.pacos.core.component.plugin.manager.isolation.persistence.SpringDataFixture;
import org.pacos.core.component.plugin.manager.isolation.persistence.V2__InsertFixture;
import org.pacos.core.component.plugin.manager.isolation.persistence.jpa.JpaContextFixture;
import org.pacos.core.component.plugin.manager.isolation.persistence.jpa.JpaIsolationConfiguration;
import org.pacos.core.component.plugin.manager.isolation.persistence.jpa.JpaIsolationEntity;
import org.pacos.core.component.plugin.manager.isolation.persistence.jpa.JpaIsolationRepository;
import org.pacos.core.component.plugin.manager.isolation.persistence.jpa.JpaIsolationSummary;

final class PersistenceFixtureArchive {

    private PersistenceFixtureArchive() {
    }

    static Path create(Path jar) throws IOException {
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            Set<String> directories = new HashSet<>();
            for (Class<?> type : new Class<?>[]{FlywayFixture.class, V2__InsertFixture.class,
                    SpringDataFixture.class, SpringDataFixture.Model.class, SpringDataFixture.Summary.class,
                    JpaIsolationConfiguration.class, JpaIsolationEntity.class, JpaIsolationRepository.class,
                    JpaIsolationSummary.class, JpaContextFixture.class}) {
                String name = type.getName().replace('.', '/') + ".class";
                addDirectories(output, directories, name);
                try (var source = type.getResourceAsStream("/" + name)) {
                    if (source == null) {
                        throw new IOException("Missing compiled fixture " + name);
                    }
                    output.putNextEntry(new JarEntry(name));
                    source.transferTo(output);
                    output.closeEntry();
                }
            }
            String sql = "db/migration/isolation-poc/V1__CreateFixture.sql";
            addDirectories(output, directories, sql);
            output.putNextEntry(new JarEntry(sql));
            output.write("CREATE TABLE ISOLATION_FIXTURE (ID INTEGER PRIMARY KEY, LABEL VARCHAR(32));"
                    .getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return jar;
    }

    private static void addDirectories(JarOutputStream output, Set<String> directories, String name)
            throws IOException {
        for (int slash = name.indexOf('/'); slash >= 0; slash = name.indexOf('/', slash + 1)) {
            String directory = name.substring(0, slash + 1);
            if (directories.add(directory)) {
                output.putNextEntry(new JarEntry(directory));
                output.closeEntry();
            }
        }
    }
}
