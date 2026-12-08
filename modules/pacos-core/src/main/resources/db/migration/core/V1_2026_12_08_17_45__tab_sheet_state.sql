CREATE TABLE IF NOT EXISTS PACOS_TAB_SHEET_STATE (
    id              VARCHAR(36) NOT NULL PRIMARY KEY,
    user_id         INTEGER NOT NULL REFERENCES APP_USER (id) ON DELETE CASCADE,
    plugin_id       VARCHAR(255) NOT NULL,
    tab_sheet_id    VARCHAR(255) NOT NULL,
    state_scope     VARCHAR(255) NOT NULL,
    revision        VARCHAR(36) NOT NULL,
    schema_version  INTEGER NOT NULL,
    state_json      CLOB NOT NULL,
    updated_at      TIMESTAMP NOT NULL,
    CONSTRAINT UK_TAB_SHEET_STATE UNIQUE (user_id, plugin_id, tab_sheet_id, state_scope)
);
