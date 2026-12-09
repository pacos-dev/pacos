package org.pacos.core.component.variable.event.user;

import java.util.Optional;

import com.vaadin.flow.internal.CurrentInstance;
import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.pacos.base.event.UISystem;
import org.pacos.base.variable.ScopeDefinition;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.dto.mapper.UserVariableToVariableMapper;
import org.pacos.core.component.variable.proxy.UserVariableCollectionProxy;
import org.pacos.core.component.variable.proxy.UserVariableProxy;
import org.pacos.core.component.variable.system.user.UserVariableEvent;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RemoveUserVariableEventTest {

    private UISystem system;
    private UserVariableProxy variables;
    private UserVariableCollectionProxy collections;
    private UserVariableDTO variable;

    @BeforeEach
    void setUp() {
        system = VaadinMock.mockSystem();
        variables = mock(UserVariableProxy.class);
        collections = mock(UserVariableCollectionProxy.class);
        variable = new UserVariableDTO();
        variable.setId(1);
        variable.setCollectionId(10);
        variable.setName("example");
        variable.setCurrentValue("value");
    }

    @AfterEach
    void tearDown() {
        CurrentInstance.clearAll();
    }

    @Test
    void whenCollectionMissingThenDoNotDeleteOrRefreshVariable() {
        when(collections.loadCollection(10)).thenReturn(Optional.empty());

        RemoveUserVariableEvent.fireEvent(variable, variables, collections);

        verifyNoInteractions(variables, system.getVariableManager());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void whenCollectionExistsThenDeleteAndRefreshCorrectScope(boolean global) {
        when(collections.loadCollection(10)).thenReturn(Optional.of(
                UserVariableCollectionDTO.builder().global(global).build()));
        var scope = global ? ScopeDefinition.globalCollectionId(2) : ScopeDefinition.userCollection(2);
        var mapped = UserVariableToVariableMapper.map(variable);
        var manager = system.getVariableManager();

        RemoveUserVariableEvent.fireEvent(variable, variables, collections);

        var order = inOrder(variables, manager, system);
        order.verify(variables).deleteVariable(variable);
        order.verify(manager).removeVariable(eq(scope), argThat(mapped::equals));
        order.verify(system).notify(UserVariableEvent.REFRESH_VARIABLE, variable);
    }
}
