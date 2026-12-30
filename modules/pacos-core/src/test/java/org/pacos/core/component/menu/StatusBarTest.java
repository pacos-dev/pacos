package org.pacos.core.component.menu;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.shared.Registration;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.pacos.base.component.statusbar.StatusBarContent;
import org.pacos.base.component.statusbar.StatusBarExtension;
import org.pacos.base.component.statusbar.StatusBarState;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StatusBarTest {
    private final UserSession session = mock(UserSession.class);
    private final PluginDataLoader owner = mock(PluginDataLoader.class);
    private final StatusBarExtension extension = mock(StatusBarExtension.class);
    private final Registration registration = mock(Registration.class);
    private final UUID activation = UUID.randomUUID();

    private void configure() {
        when(owner.activationId()).thenReturn(activation);
        when(owner.getStatusBarExtensions()).thenReturn(Set.of(extension));
        when(extension.getId()).thenReturn("test");
        when(extension.isAllowed(session)).thenReturn(true);
        when(extension.addStateChangeListener(any())).thenReturn(registration);
        when(extension.getState(session)).thenReturn(new StatusBarState("icons/package.svg", "Test", "2", true));
    }

    @Test
    void whenRefreshThenDisplayCounterAndRemoveRetiredOwner() {
        configure();
        try (MockedStatic<PluginResource> resources = mockStatic(PluginResource.class)) {
            resources.when(PluginResource::getStatusBarOwners).thenReturn(Set.of(owner));
            StatusBar bar = new StatusBar(session);
            bar.refresh();
            Button button = bar.getChildren().filter(Button.class::isInstance).map(Button.class::cast).findFirst().orElseThrow();
            assertEquals("2", button.getElement().getChildren()
                    .filter(element -> element.getClassList().contains("status-bar-label"))
                    .findFirst().orElseThrow().getText());
            assertTrue(button.isVisible());
            bar.removeOwner(activation);
            assertEquals(0, bar.getChildren().count());
            verify(registration).remove();
        }
    }

    @Test
    void whenStateBecomesInvisibleThenHideButton() {
        configure();
        try (MockedStatic<PluginResource> resources = mockStatic(PluginResource.class)) {
            resources.when(PluginResource::getStatusBarOwners).thenReturn(Set.of(owner));
            StatusBar bar = new StatusBar(session);
            bar.refresh();
            when(extension.getState(session)).thenReturn(new StatusBarState("icons/package.svg", "Test", null, false));
            bar.refresh();
            Button button = bar.getChildren().filter(Button.class::isInstance).map(Button.class::cast).findFirst().orElseThrow();
            assertFalse(button.isVisible());
            bar.removeOwner(activation);
        }
    }

    @Test
    void whenPermissionDeniedThenDoNotCreateEntry() {
        configure();
        when(extension.isAllowed(session)).thenReturn(false);
        try (MockedStatic<PluginResource> resources = mockStatic(PluginResource.class)) {
            resources.when(PluginResource::getStatusBarOwners).thenReturn(Set.of(owner));
            StatusBar bar = new StatusBar(session);
            bar.refresh();
            assertEquals(0, bar.getChildren().count());
            verify(extension, never()).addStateChangeListener(any());
        }
    }

    @Test
    void whenClickOpenButtonTwiceThenReleaseContentOnce() {
        configure();
        StatusBarContent content = mock(StatusBarContent.class);
        when(content.getComponent()).thenReturn(new Div());
        when(extension.createContent(session)).thenReturn(content);
        try (MockedStatic<PluginResource> resources = mockStatic(PluginResource.class)) {
            resources.when(PluginResource::getStatusBarOwners).thenReturn(Set.of(owner));
            StatusBar bar = new StatusBar(session);
            bar.refresh();
            Button button = bar.getChildren().filter(Button.class::isInstance).map(Button.class::cast).findFirst().orElseThrow();
            button.click();
            button.click();
            bar.removeOwner(activation);
            verify(content, times(1)).close();
        }
    }

    @Test
    void whenOpenAndRefreshThenCloseContentOnOwnerRemoval() {
        configure();
        StatusBarContent content = mock(StatusBarContent.class);
        when(content.getComponent()).thenReturn(new Div());
        when(extension.createContent(session)).thenReturn(content);
        try (MockedStatic<PluginResource> resources = mockStatic(PluginResource.class)) {
            resources.when(PluginResource::getStatusBarOwners).thenReturn(Set.of(owner));
            StatusBar bar = new StatusBar(session);
            bar.refresh();
            Button button = bar.getChildren().filter(Button.class::isInstance).map(Button.class::cast).findFirst().orElseThrow();
            button.click();
            bar.refresh();
            verify(content).refresh();
            bar.removeOwner(activation);
            verify(content).close();
            assertEquals(0, bar.getChildren().count());
        }
    }
}
