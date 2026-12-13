package org.pacos.core.component.plugin.manager.isolation.persistence;

import java.sql.SQLException;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;

public final class FlywayFixture implements Runnable {

    private final DataSource dataSource;

    public FlywayFixture(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run() {
        Flyway flyway = Flyway.configure(getClass().getClassLoader())
                .dataSource(dataSource)
                .locations("classpath:db/migration/isolation-poc")
                .javaMigrations(new V2__InsertFixture())
                .load();
        flyway.migrate();
        flyway.migrate();
        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT COUNT(*) FROM ISOLATION_FIXTURE WHERE LABEL = 'java'")) {
            if (!rows.next() || rows.getInt(1) != 1) {
                throw new IllegalStateException("Expected SQL and Java migrations to execute exactly once");
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("Cannot verify migrated database", failure);
        }
    }
}
