package org.pacos.core.component.token.view;

import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.pacos.base.event.UISystem;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.ModalWindow;
import org.pacos.base.session.UserDTO;
import org.pacos.core.component.token.dto.ApiTokenPermissionSnapshot;
import org.pacos.core.component.token.domain.ApiTokenStatus;
import org.pacos.core.component.token.dto.ApiTokenDTO;
import org.pacos.core.component.token.service.ApiTokenService;
import org.pacos.core.component.token.service.ApiTokenPermissionService;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;

class ApiTokenGridViewTest {

    private final ApiTokenService tokenService = Mockito.mock(ApiTokenService.class);
    private final ApiTokenPermissionService permissionService = Mockito.mock(ApiTokenPermissionService.class);

    @Test
    void whenDeleteBtnClickedThenShowConfirmationWindow() {
        VaadinMock.mockSystem();
        ApiTokenGridView gridView = new ApiTokenGridView(tokenService, permissionService);
        ButtonUtils deleteBtn = new ButtonUtils("delete");
        ApiTokenDTO dto = new ApiTokenDTO("test", LocalDate.of(2026, 12, 12), false, ApiTokenStatus.ACTIVE);

        gridView.buildDeleteBtn(deleteBtn, dto);
        //when
        deleteBtn.click();
        //then
        verify(UISystem.getCurrent().getWindowManager()).showModalWindow(any(ConfirmationWindowConfig.class));
    }

    @Test
    void whenRevokedBtnClickedThenShowConfirmationWindow() {
        VaadinMock.mockSystem();
        ApiTokenGridView gridView = new ApiTokenGridView(tokenService, permissionService);
        ButtonUtils deleteBtn = new ButtonUtils("revoke");
        ApiTokenDTO dto = new ApiTokenDTO("test", LocalDate.of(2026, 12, 12), false, ApiTokenStatus.ACTIVE);

        gridView.buildRevokeBtn(deleteBtn, dto);
        //when
        deleteBtn.click();
        //then
        verify(UISystem.getCurrent().getWindowManager()).showModalWindow(any(ConfirmationWindowConfig.class));
    }

    @Test
    void whenDeleteTokenEventThenTriggerService() {
        ApiTokenGridView gridView = new ApiTokenGridView(tokenService, permissionService);
        ApiTokenDTO dto = new ApiTokenDTO("test", LocalDate.of(2026, 12, 12), false, ApiTokenStatus.ACTIVE);
        //when
        gridView.removeTokenEvent(dto);
        //then
        verify(tokenService).removeManagedToken(dto.name());
    }

    @Test
    void whenRevokeTokenEventThenTriggerService() {
        ApiTokenGridView gridView = new ApiTokenGridView(tokenService, permissionService);
        ApiTokenDTO dto = new ApiTokenDTO("test", LocalDate.of(2026, 12, 12), false, ApiTokenStatus.ACTIVE);
        //when
        gridView.revokeTokenEvent(dto);
        //then
        verify(tokenService).revokeManagedToken(dto.name());
    }

    @Test
    void whenGetSearchIndexThenReturnNotEmptyString(){
        assertNotNull(ApiTokenGridView.getSearchIndex());
    }

    @Test
    void whenPermissionsClickedThenOpenManagedChildModal() {
        VaadinMock.mockSystem();
        var grid = new ApiTokenGridView(tokenService, permissionService);
        var owner = Mockito.mock(DesktopWindow.class);
        grid.setWindowOwner(owner);
        when(owner.addWindow(any(ModalWindowConfig.class))).thenAnswer(invocation ->
                new ModalWindow(invocation.getArgument(0)));
        when(permissionService.loadPermissionsConfig("test")).thenReturn(
                new ApiTokenPermissionSnapshot("test", LocalDateTime.now(), Set.of(), List.of()));
        var button = new ButtonUtils();
        var dto = new ApiTokenDTO("test", null, true, ApiTokenStatus.ACTIVE);

        grid.buildPermissionsBtn(button, dto);
        button.click();

        assertTrue(button.isEnabled());
        verify(owner).addWindow(any(ModalWindowConfig.class));
    }

    @Test
    void whenTokenRevokedOrExpiredThenDisablePermissionsAction() {
        VaadinMock.mockSystem();
        var grid = new ApiTokenGridView(tokenService, permissionService);
        var revoked = new ButtonUtils();
        var expired = new ButtonUtils();
        grid.buildPermissionsBtn(revoked, new ApiTokenDTO("revoked", null, true, ApiTokenStatus.REVOKED));
        grid.buildPermissionsBtn(expired, new ApiTokenDTO("expired", LocalDate.now(), false, ApiTokenStatus.ACTIVE));

        assertFalse(revoked.isEnabled());
        assertFalse(expired.isEnabled());
    }

    @Test
    void whenUserLacksGeneratePermissionThenDisablePermissionsAction() {
        VaadinMock.mockSystem(new UserDTO(7, "regular", 0));
        var grid = new ApiTokenGridView(tokenService, permissionService);
        var button = new ButtonUtils();

        grid.buildPermissionsBtn(button, new ApiTokenDTO("test", null, true, ApiTokenStatus.ACTIVE));

        assertFalse(button.isEnabled());
        verify(permissionService, never()).loadPermissionsConfig("test");
    }
}