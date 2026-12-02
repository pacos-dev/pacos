package org.pacos.core.component.plugin.manager.type;

/** Runtime status shown in Plugin Management and used to gate lifecycle actions. */
public enum PluginStatusEnum {

    OFF,
    INITIALIZATION,
    ERROR,
    ON,
    SHUTDOWN,
    /** The installed entry is intact and its archive can be restored before retrying startup. */
    FILE_MISSING;

    public boolean canRun() {
        return this == ERROR || this == OFF || this == FILE_MISSING;
    }

    public boolean canStop() {
        return this == ON || this == INITIALIZATION || this == SHUTDOWN;
    }

    public boolean canProcess() {
        return this == ON || canRun();
    }

    public boolean isInitialized() {
        return this == INITIALIZATION;
    }

    public boolean isOn() {
        return this == ON;
    }
}
