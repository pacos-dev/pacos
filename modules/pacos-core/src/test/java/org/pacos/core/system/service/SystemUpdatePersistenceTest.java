package org.pacos.core.system.service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.config.repository.data.AppArtifact;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SystemUpdatePersistenceTest {

    private static final List<AppArtifact> MODULES = List.of(
            new AppArtifact("org.pacos", "engine", "25.3.7"),
            new AppArtifact("org.pacos", "pacos-core", "3.8.0"));

    private DataSource dataSource;
    private Connection transactionConnection;
    private Connection checkpointConnection;
    private Statement checkpointStatement;
    private SystemUpdatePersistence persistence;

    @BeforeEach
    void setUp() throws SQLException {
        dataSource = mock(DataSource.class);
        transactionConnection = mock(Connection.class);
        checkpointConnection = mock(Connection.class);
        checkpointStatement = mock(Statement.class);
        when(dataSource.getConnection()).thenReturn(transactionConnection, checkpointConnection);
        when(transactionConnection.prepareStatement(anyString())).thenAnswer(invocation -> mock(PreparedStatement.class));
        when(checkpointConnection.createStatement()).thenReturn(checkpointStatement);
        persistence = new SystemUpdatePersistence(dataSource, mock(org.pacos.core.component.plugin.proxy.PluginProxy.class));
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clear();
        TransactionSynchronizationManager.unbindResourceIfPossible(dataSource);
    }

    @Test
    void whenReplaceModulesOutsideTransactionThenRejectOperation() {
        assertThrows(IllegalStateException.class, () -> persistence.replaceModules(MODULES));
        verifyNoInteractions(dataSource);
    }

    @Test
    void whenReplaceModulesThenCheckpointOnlyAfterCommit() throws SQLException {
        beginTransaction();
        persistence.replaceModules(MODULES);
        verify(transactionConnection, never()).commit();
        verifyNoInteractions(checkpointConnection);

        TransactionSynchronizationManager.getSynchronizations().forEach(org.springframework.transaction.support.TransactionSynchronization::afterCommit);

        verify(checkpointStatement).execute("CHECKPOINT");
        verify(checkpointConnection).close();
    }

    @Test
    void whenCheckpointFailsThenPropagateFailureToUpdateCaller() throws SQLException {
        beginTransaction();
        persistence.replaceModules(MODULES);
        when(checkpointStatement.execute("CHECKPOINT")).thenThrow(new SQLException("Checkpoint failed"));
        var synchronizations = TransactionSynchronizationManager.getSynchronizations();

        assertThrows(IllegalStateException.class, synchronizations.getLast()::afterCommit);
        verify(checkpointConnection).close();
    }

    private void beginTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
    }
}
