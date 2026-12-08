package org.pacos.core.component.plugin.manager.type;

/** Runtime status shown in Plugin Management and used to gate lifecycle actions. */
public enum PluginStatusEnum {

    OFF,
    INITIALIZATION,
    ERROR,
    ON,
    SHUTDOWN,
    /** The installed entry is intact and its archive can be restored before retrying startup. */
    FILE_MISSING,
    /** Shutdown did not complete; retained teardown state may only be stopped again. */
    STOP_FAILED;

    public boolean canRun() {
        return this == ERROR || this == OFF || this == FILE_MISSING;
    }

    public boolean canStop() {
        return this == ON || this == INITIALIZATION || this == SHUTDOWN || this == STOP_FAILED;
    }

    public boolean canProcess() {
        return this == ON || this == STOP_FAILED || canRun();
    }

    public boolean isInitialized() {
        return this == INITIALIZATION;
    }

    public boolean isOn() {
        return this == ON;
    }
}
