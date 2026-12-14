package org.pacos.core.component.plugin.manager.isolation.persistence;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

public final class V2__InsertFixture extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        try (var statement = context.getConnection().prepareStatement(
                "INSERT INTO ISOLATION_FIXTURE (ID, LABEL) VALUES (1, 'java')")) {
            statement.executeUpdate();
        }
    }
}
