package com.vaadin.flow.component.internal;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.dependency.JavaScript;
import com.vaadin.flow.component.dependency.JsModule;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.page.Page;
import com.vaadin.flow.function.DeploymentConfiguration;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.shared.ui.LoadMode;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.*;

class UIInternalsDependencyTest {

    @Test
    void whenAddAnnotatedComponentThenRegisterExternalDependenciesAndChunks() {
        var ui = spy(new UI());
        var page = mock(Page.class);
        var service = mock(VaadinService.class);
        var configuration = mock(DeploymentConfiguration.class);
        var session = mock(VaadinSession.class);
        doReturn(page).when(ui).getPage();
        doReturn(session).when(ui).getSession();
        when(session.getService()).thenReturn(service);
        when(session.getConfiguration()).thenReturn(configuration);
        when(service.getDeploymentConfiguration()).thenReturn(configuration);
        when(configuration.isProductionMode()).thenReturn(true);
        var runtime = new UIInternals(ui, mock(UIInternalUpdater.class));
        ReflectionTestUtils.setField(runtime, "session", session);

        runtime.addComponentDependencies(DependencyProbe.class);

        verify(page).addJavaScript("https://example.invalid/probe.js", LoadMode.EAGER, JavaScript.Type.SCRIPT);
        verify(page).addJavaScript("https://example.invalid/probe.mjs", LoadMode.EAGER, JavaScript.Type.MODULE);
        assertFalse(runtime.getDependencyList().getPendingSendToClient().isEmpty());
        assertSame(configuration, runtime.getDeploymentConfiguration());
    }

    @JavaScript("https://example.invalid/probe.js")
    @JsModule("https://example.invalid/probe.mjs")
    public static class DependencyProbe extends Div {
    }
}
