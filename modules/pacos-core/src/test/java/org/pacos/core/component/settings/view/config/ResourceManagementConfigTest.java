package org.pacos.core.component.settings.view.config;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.setting.SettingTabId;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.settings.service.ResourceManagementService;
import org.pacos.core.component.settings.view.tab.ResourceManagementLayout;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ResourceManagementConfigTest {

    @Test
    void whenCreatePageThenExposeResourceManagementInSystemSettings() {
        var service = mock(ResourceManagementService.class);
        when(service.maximumOpenTabs()).thenReturn(25);
        var config = new ResourceManagementConfig(service);

        assertEquals(SettingTabId.RESOURCE_MANAGEMENT.getId(), config.getId());
        assertEquals("Resource Management", config.getTitle());
        assertArrayEquals(new String[]{"System"}, config.getGroup());
        assertEquals(30, config.getOrder());
        assertTrue(config.shouldBeDisplayed(new UserSession(new UserDTO(7, "admin", null), Set.of(), Set.of(UserSession.ROOT_ROLE))));
        assertFalse(config.shouldBeDisplayed(new UserSession(new UserDTO("guest"))));
        assertTrue(config.getSearchIndex().contains("retention"));
        assertInstanceOf(ResourceManagementLayout.class, config.generateContent());
        assertNotSame(config.generateContent(), config.generateContent());
    }
}
