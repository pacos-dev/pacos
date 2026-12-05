package org.pacos.core.component.variable.view.help;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.component.textfield.TextArea;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserDTO;
import org.pacos.base.variable.ScopeDefinition;
import org.pacos.base.variable.VariableProcessor;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.proxy.UserVariableCollectionProxy;
import org.pacos.core.component.variable.proxy.UserVariableProxy;
import org.pacos.core.component.variable.service.ProcessVariable;
import org.pacos.core.component.variable.service.provider.UserVariableProviderImpl;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.pacos.core.component.variable.view.config.VariableHelpConfig;
import org.pacos.core.system.view.PacosJS;
import org.vaadin.addons.variablefield.field.VariableTextField;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PanelVariableHelpTest {

    private final UserDTO user = new UserDTO(2, "admin", null);
    private final VariableProcessor processor = mock(VariableProcessor.class);
    private final UserVariableCollectionProxy collections = mock(UserVariableCollectionProxy.class);
    private PanelVariableHelp window;
    private TabSheet tabs;
    private Component overview;
    private Component playground;
    private VariableTextField expression;
    private TextArea output;

    @BeforeEach
    void setUp() {
        VaadinMock.mockSystem(user);
        initialize(processor);
        tabs.setSelectedIndex(1);
    }

    private void initialize(VariableProcessor variableProcessor) {
        window = new PanelVariableHelp(new VariableHelpConfig(), variableProcessor, collections);
        tabs = descendants(window).filter(TabSheet.class::isInstance).map(TabSheet.class::cast).findFirst().orElseThrow();
        overview = tabs.getComponent(tabs.getTabAt(0));
        playground = tabs.getComponent(tabs.getTabAt(1));
        expression = descendants(playground).filter(VariableTextField.class::isInstance)
                .map(VariableTextField.class::cast).findFirst().orElseThrow();
        output = descendants(playground).filter(TextArea.class::isInstance)
                .map(TextArea.class::cast).findFirst().orElseThrow();
    }

    @Test
    void whenOpenHelpThenInitializeOverviewAndPlayground() {
        initialize(processor);
        assertEquals(2, tabs.getTabCount());
        assertEquals("Overview", tabs.getSelectedTab().getLabel());
        assertEquals("Playground", tabs.getTabAt(1).getLabel());
        assertFalse(descendants(overview).anyMatch(VariableTextField.class::isInstance));
        assertEquals("UUID: {{$uuid}} | Date: {{$current_date}} | Time: {{$current_time}}", expression.getValue());
        assertEquals("Run a test to see the resolved expression.", output.getPlaceholder());
        assertTrue(output.isReadOnly());
        assertFalse(button(playground, "Copy result").isEnabled());
    }

    @Test
    void whenClickOpenPlaygroundThenSelectTabAndShowActiveCollection() {
        tabs.setSelectedIndex(0);
        user.setVariableCollectionId(15);
        when(collections.loadCollection(15)).thenReturn(Optional.of(
                UserVariableCollectionDTO.builder().id(15).userId(user.getId()).name("Development").build()));

        button(overview, "Open Playground").click();

        assertEquals("Playground", tabs.getSelectedTab().getLabel());
        assertTrue(hasCollectionLabel("Development"));
        tabs.setSelectedIndex(0);
        assertEquals("Overview", tabs.getSelectedTab().getLabel());
    }

    @Test
    void whenActiveCollectionChangesThenRefreshLabelOnlyWhileAttached() {
        UI.getCurrent().add(window);
        user.setVariableCollectionId(15);
        when(collections.loadCollection(15)).thenReturn(Optional.of(
                UserVariableCollectionDTO.builder().id(15).userId(user.getId()).name("Development").build()));

        UISystem.getCurrent().notify(UserVariableEvent.ACTIVE_COLLECTION_CHANGED);
        assertTrue(hasCollectionLabel("Development"));

        UI.getCurrent().remove(window);
        user.setVariableCollectionId(16);
        UISystem.getCurrent().notify(UserVariableEvent.ACTIVE_COLLECTION_CHANGED);

        verify(collections).loadCollection(15);
        verifyNoMoreInteractions(collections);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{{host}};localhost",
            "{{host}}:{{port}};localhost:8080",
            "Connect to {{host}};Connect to localhost",
            "{{notes}};<notes>\\n  Second line"
    }, delimiter = ';')
    void whenTestExpressionThenResolveUsingCurrentCollectionWithoutModifyingVariables(String input, String expected) {
        UserVariableProxy variables = mock(UserVariableProxy.class);
        UserVariableDTO host = variable("host", "default", "localhost");
        when(variables.loadVariable(15, "host")).thenReturn(Optional.of(host));
        when(variables.loadVariable(15, "port")).thenReturn(Optional.of(variable("port", "8080", "")));
        when(variables.loadVariable(15, "notes")).thenReturn(Optional.of(variable("notes", "<notes>\n  Second line", null)));
        initialize(new ProcessVariable());
        tabs.setSelectedIndex(1);
        user.setVariableCollectionId(15);

        try (MockedStatic<PluginResource> resources = Mockito.mockStatic(PluginResource.class)) {
            resources.when(PluginResource::getAllVariableProvider).thenReturn(Set.of(new UserVariableProviderImpl(variables)));
            expression.setValue(input);
            button(playground, "Test").click();
        }

        assertEquals(expected.replace("\\n", "\n"), output.getValue());
        assertEquals("default", host.getInitialValue());
        assertEquals("localhost", host.getCurrentValue());
        assertEquals(15, user.getVariableCollectionId());
        verify(collections).loadCollection(15);
        verifyNoMoreInteractions(collections);
    }

    @Test
    void whenClickTestTwiceThenResolveAgainWithLatestSessionContext() {
        String input = "{{$uuid}}";
        expression.setValue(input);
        when(processor.process(ScopeDefinition.userScopes(user.getId()), input, user)).thenReturn("first", "second");

        button(playground, "Test").click();
        assertEquals("first", output.getValue());
        button(playground, "Test").click();
        assertEquals("second", output.getValue());
        verify(processor, times(2)).process(ScopeDefinition.userScopes(user.getId()), input, user);
    }

    @Test
    void whenTestBlankExpressionThenShowPromptWithoutCallingProcessor() {
        expression.setValue("  ");
        button(playground, "Test").click();

        assertEquals("", output.getValue());
        assertEquals("Enter an expression to test.", statusText());
        verifyNoInteractions(processor);
    }

    @Test
    void whenProcessorFailsThenClearPreviousResultAndAllowRetry() {
        String input = "{{$uuid}}";
        expression.setValue(input);
        when(processor.process(ScopeDefinition.userScopes(user.getId()), input, user))
                .thenReturn("old result").thenThrow(new IllegalStateException("private details")).thenReturn("new result");
        button(playground, "Test").click();

        button(playground, "Test").click();

        assertEquals(input, expression.getValue());
        assertEquals("", output.getValue());
        assertFalse(button(playground, "Copy result").isEnabled());
        assertEquals("The expression could not be evaluated. Check the variables and try again.", statusText());

        button(playground, "Test").click();
        assertEquals("new result", output.getValue());
    }

    @Test
    void whenClickClearThenResetExpressionResultAndStatus() {
        when(processor.process(ScopeDefinition.userScopes(user.getId()), expression.getValue(), user)).thenReturn("result");
        button(playground, "Test").click();

        button(playground, "Clear").click();

        assertEquals("", expression.getValue());
        assertEquals("", output.getValue());
        assertEquals("", statusText());
        assertFalse(button(playground, "Copy result").isEnabled());
    }

    @Test
    void whenClickCopyResultThenCopyResolvedTextToClipboard() {
        String resolved = "first line\n  second line";
        when(processor.process(ScopeDefinition.userScopes(user.getId()), expression.getValue(), user)).thenReturn(resolved);
        button(playground, "Test").click();

        try (MockedStatic<PacosJS> clipboard = Mockito.mockStatic(PacosJS.class)) {
            button(playground, "Copy result").click();
            clipboard.verify(() -> PacosJS.pasteToClipboard(resolved));
        }
    }

    private boolean hasCollectionLabel(String name) {
        return descendants(playground).anyMatch(component ->
                component instanceof Span span && ("Active collection: " + name).equals(span.getText()));
    }

    private String statusText() {
        return descendants(playground).filter(component -> "status".equals(component.getElement().getAttribute("role")))
                .map(Span.class::cast).findFirst().orElseThrow().getText();
    }

    private static UserVariableDTO variable(String name, String initial, String current) {
        UserVariableDTO variable = new UserVariableDTO();
        variable.setId(1);
        variable.setName(name);
        variable.setInitialValue(initial);
        variable.setCurrentValue(current);
        variable.setEnabled(true);
        return variable;
    }

    private static Button button(Component parent, String text) {
        return descendants(parent).filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> text.equals(button.getText())).findFirst().orElseThrow();
    }

    private static Stream<Component> descendants(Component component) {
        return component.getChildren().flatMap(child -> Stream.concat(Stream.of(child), descendants(child)));
    }
}
