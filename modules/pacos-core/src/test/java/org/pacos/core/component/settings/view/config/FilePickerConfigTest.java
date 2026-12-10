package org.pacos.core.component.settings.view.config;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.setting.SettingTabId;
import org.pacos.base.component.setting.SettingTabName;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.filepicker.service.FilePickerPolicyService;
import org.pacos.core.component.security.domain.Role;
import org.pacos.core.component.security.service.RoleService;
import org.pacos.core.component.settings.view.tab.FilePickerLayout;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FilePickerConfigTest {

    private FilePickerConfig config;
    private UserSession session;

    @BeforeEach
    void setUp() {
        FilePickerPolicyService policy = mock(FilePickerPolicyService.class);
        RoleService roles = mock(RoleService.class);
        when(policy.currentRoots()).thenReturn(List.of());
        when(roles.loadAllRoles()).thenReturn(List.of());
        config = new FilePickerConfig(policy, roles);
        session = mock(UserSession.class);
    }

    @Test
    void whenGetMetadataThenReturnSystemFilePickerTab() {
        assertEquals(SettingTabId.FILE_PICKER.getId(), config.getId());
        assertEquals(SettingTabName.FILE_PICKER.getName(), config.getTitle());
        assertEquals(20, config.getOrder());
        assertArrayEquals(new String[]{"System"}, config.getGroup());
        assertEquals(FilePickerLayout.getSearchIndex(), config.getSearchIndex());
    }

    @Test
    void whenGenerateContentTwiceThenCreateIndependentSettingsPages() {
        var first = config.generateContent();
        var second = config.generateContent();

        assertInstanceOf(FilePickerLayout.class, first);
        assertInstanceOf(FilePickerLayout.class, second);
        assertNotSame(first, second);
    }

    @Test
    void whenAdminSessionThenDisplayTabWithoutRoleLookup() {
        when(session.getUser()).thenReturn(new UserDTO(2, "admin", 0));

        assertTrue(config.shouldBeDisplayed(session));
        verify(session, never()).hasRole(Role.ROOT_ROLE);
    }

    @Test
    void whenNonAdminHasRootRoleThenDisplayTab() {
        when(session.getUser()).thenReturn(new UserDTO(3, "user", 0));
        when(session.hasRole(Role.ROOT_ROLE)).thenReturn(true);

        assertTrue(config.shouldBeDisplayed(session));
    }

    @Test
    void whenNonAdminLacksRootRoleThenHideTab() {
        when(session.getUser()).thenReturn(new UserDTO(3, "user", 0));

        assertFalse(config.shouldBeDisplayed(session));
    }
}
