package org.pacos.core.system.service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import org.pacos.config.jdbc.ModuleJDBCService;
import org.pacos.config.repository.data.AppArtifact;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Persists module selection with the core transaction and flushes it before restart. */
@Component
class SystemUpdatePersistence {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    SystemUpdatePersistence(DataSource dataSource) {
        this.dataSource = dataSource;
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    void replaceModules(List<AppArtifact> modules) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("System update requires an active core transaction");
        }
        jdbcTemplate.execute((ConnectionCallback<Void>) connection -> {
            ModuleJDBCService.replaceActiveModules(modules, connection);
            return null;
        });
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                checkpoint();
            }
        });
    }

    private void checkpoint() {
        // HSQLDB can buffer a committed transaction; the starter may force-stop the JVM
        // immediately after update. Use a separate connection after the outer commit.
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("CHECKPOINT");
        } catch (SQLException failure) {
            throw new IllegalStateException("Cannot confirm durable system update before restart", failure);
        }
    }
}
