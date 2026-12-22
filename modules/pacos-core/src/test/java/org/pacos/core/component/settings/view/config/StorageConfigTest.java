package org.pacos.core.component.settings.view.config;

import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.settings.view.tab.StorageLayout;
import org.pacos.core.system.service.StorageCleanupService;
import org.pacos.core.system.service.StorageInfoService;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StorageConfigTest {
    @Test
    void whenCallStorageConfigThenExposeAdminSettings() {
        VaadinMock.mockSystem();
        var config = new StorageConfig(mock(StorageCleanupService.class), mock(StorageInfoService.class));
        assertEquals("system.storage", config.getId());
        assertEquals("Storage", config.getTitle());
        assertArrayEquals(new String[] { "System" }, config.getGroup());
        assertEquals(100, config.getOrder());
        assertTrue(config.getSearchIndex().contains("cleanup"));
        assertFalse(config.shouldBeDisplayed(null));
        var user = mock(UserSession.class);
        assertFalse(config.shouldBeDisplayed(user));
        when(user.isAdminSession()).thenReturn(true);
        assertTrue(config.shouldBeDisplayed(user));
        assertInstanceOf(StorageLayout.class, config.generateContent());
    }
}
