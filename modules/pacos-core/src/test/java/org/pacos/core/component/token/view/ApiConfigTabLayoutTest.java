package org.pacos.core.component.token.view;

import com.vaadin.flow.component.html.Span;
import java.time.LocalDate;
import java.util.List;

import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.utils.component.TabSheetUtils;
import org.pacos.core.component.token.domain.ApiTokenStatus;
import org.pacos.core.component.token.dto.ApiTokenDTO;
import org.pacos.core.component.token.service.ApiTokenService;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ApiConfigTabLayoutTest {

    private ApiTokenService tokenService;

    @BeforeEach
    void setUp() {
        VaadinMock.mockSystem();
        tokenService = mock(ApiTokenService.class);
    }

    @Test
    void whenInitializeTabLayoutThenNoExceptionOnEmptyTokenList() {
        when(tokenService.findAll()).thenReturn(List.of());
        //then
        assertDoesNotThrow(() -> new ApiConfigTabLayout(tokenService));
    }

    @Test
    void whenInitializeTabLayoutThenNoExceptionOnFilledTokenList() {
        when(tokenService.findAll()).thenReturn(
                List.of(
                        new ApiTokenDTO("test", "token", null, true, ApiTokenStatus.ACTIVE),
                        new ApiTokenDTO("test2", "token", LocalDate.now(), false, ApiTokenStatus.REVOKED)
                ));
        //then
        assertDoesNotThrow(() -> new ApiConfigTabLayout(tokenService));
    }

    @Test
    void whenGetSearchIndexThenReturnNotEmptyString(){
        assertNotNull(ApiConfigTabLayout.getSearchIndex());
    }


    @Test
    void whenInitializeTabLayoutThenGridTabIsSelected() {
        when(tokenService.findAll()).thenReturn(List.of());
        var layout = new ApiConfigTabLayout(tokenService);
        TabSheetUtils tabs = layout.getChildren()
                .filter(TabSheetUtils.class::isInstance)
                .map(TabSheetUtils.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(0, tabs.getSelectedIndex());
        Span label = tabs.getSelectedTab().getChildren().filter(Span.class::isInstance)
                .map(Span.class::cast).findFirst().orElseThrow();
        assertEquals("API Tokens", label.getText());
    }
}
