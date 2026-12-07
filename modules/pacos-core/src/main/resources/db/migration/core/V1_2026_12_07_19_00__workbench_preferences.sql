CREATE TABLE IF NOT EXISTS PACOS_WORKBENCH_PREFERENCE (
    id              VARCHAR(36) NOT NULL PRIMARY KEY,
    user_id         INTEGER NOT NULL REFERENCES APP_USER (id) ON DELETE CASCADE,
    plugin_id       VARCHAR(255) NOT NULL,
    workbench_id    VARCHAR(255) NOT NULL,
    workspace_id    VARCHAR(255) NOT NULL,
    revision        VARCHAR(36) NOT NULL,
    schema_version  INTEGER NOT NULL,
    layout_json     CLOB NOT NULL,
    updated_at      TIMESTAMP NOT NULL,
    CONSTRAINT UK_WORKBENCH_PREFERENCE UNIQUE (user_id, plugin_id, workbench_id, workspace_id)
);

CREATE TABLE IF NOT EXISTS PACOS_WORKBENCH_VIEW_PREF
(
    id
    VARCHAR
(
    36
) NOT NULL PRIMARY KEY,
    user_id INTEGER NOT NULL REFERENCES APP_USER
(
    id
) ON DELETE CASCADE,
    plugin_id VARCHAR
(
    255
) NOT NULL,
    workbench_id VARCHAR
(
    255
) NOT NULL,
    workspace_id VARCHAR
(
    255
) NOT NULL,
    view_id VARCHAR
(
    255
) NOT NULL,
    view_scope VARCHAR
(
    255
) NOT NULL,
    revision VARCHAR
(
    36
) NOT NULL,
    schema_version INTEGER NOT NULL,
    state_json CLOB NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT UK_WORKBENCH_VIEW_PREF UNIQUE
(
    user_id,
    plugin_id,
    workbench_id,
    workspace_id,
    view_id,
    view_scope
)
    );
