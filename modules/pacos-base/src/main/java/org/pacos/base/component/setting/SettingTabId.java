package org.pacos.base.component.setting;

/** Stable identifiers of built-in settings pages. */
public enum SettingTabId {
    SYSTEM_UPDATE("pacos.system.update"),
    PLUGIN_MANAGEMENT("pacos.plugins"),
    SYSTEM_BACKGROUND("pacos.system.background"),
    SYSTEM_RESTART("pacos.system.restart"),
    FILE_PICKER("pacos.system.file-picker"),
    RESOURCE_MANAGEMENT("pacos.system.resource-management");

    private final String id;

    SettingTabId(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }
}
