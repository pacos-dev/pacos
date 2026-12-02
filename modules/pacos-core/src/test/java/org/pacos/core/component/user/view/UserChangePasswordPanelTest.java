package org.pacos.core.component.user.view;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.textfield.PasswordField;
import java.util.List;

import org.config.ProxyMock;
import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.pacos.core.component.user.view.config.UserPasswordConfig;

class UserChangePasswordPanelTest {

    @Test
    void whenInitializeThenNoException() {
        VaadinMock.mockSystem();

        assertDoesNotThrow(() -> new UserChangePasswordPanel(new UserPasswordConfig(), ProxyMock.userProxyService()));
    }

    @Test
    void whenInitializeThenRenderStandardPasswordForm() {
        VaadinMock.mockSystem();
        UserChangePasswordPanel window = new UserChangePasswordPanel(
                new UserPasswordConfig(), ProxyMock.userProxyService());

        assertEquals(1, window.getContent().getComponentCount());
        FormLayout form = assertInstanceOf(FormLayout.class, window.getContent().getComponentAt(0));
        List<PasswordField> fields = form.getChildren()
                .map(component -> assertInstanceOf(PasswordField.class, component))
                .toList();

        assertEquals(List.of("Current password", "New password", "Repeat new password"),
                fields.stream().map(PasswordField::getLabel).toList());
        assertFalse(window.isResizable());
        assertEquals("auto", window.getHeight());
    }
}