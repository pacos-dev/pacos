package org.pacos.base.component.setting;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SettingTabIdTest {

    @Test
    void whenGetIdThenReturnStableSettingsPageIdentifiers() {
        assertEquals("pacos.system.update", SettingTabId.SYSTEM_UPDATE.getId());
        assertEquals("pacos.plugins", SettingTabId.PLUGIN_MANAGEMENT.getId());
        assertEquals("pacos.system.background", SettingTabId.SYSTEM_BACKGROUND.getId());
        assertEquals("pacos.system.restart", SettingTabId.SYSTEM_RESTART.getId());
    }

    @Test
    void whenGetAllIdsThenEachSettingsPageHasUniqueIdentifier() {
        assertEquals(SettingTabId.values().length,
                Arrays.stream(SettingTabId.values()).map(SettingTabId::getId).distinct().count());
    }
}
