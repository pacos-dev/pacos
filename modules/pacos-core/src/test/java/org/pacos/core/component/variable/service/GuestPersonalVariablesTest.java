package org.pacos.core.component.variable.service;

import com.vaadin.flow.internal.CurrentInstance;
import java.util.List;
import java.util.Set;

import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.session.UserDTO;
import org.pacos.core.component.security.domain.Role;
import org.pacos.core.component.variable.domain.UserVariable;
import org.pacos.core.component.variable.domain.UserVariableCollection;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.repository.UserVariableCollectionRepository;
import org.pacos.core.component.variable.repository.UserVariableRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GuestPersonalVariablesTest {

    private final UserVariableRepository variables = mock(UserVariableRepository.class);
    private final UserVariableCollectionRepository collections = mock(UserVariableCollectionRepository.class);
    private final UserVariableService variableService = new UserVariableService(variables);
    private final UserVariableCollectionService collectionService =
            new UserVariableCollectionService(collections, variableService, null);

    @AfterEach
    void clearCurrentSession() {
        CurrentInstance.clearAll();
    }

    @Test
    void whenGuestLoadsCollectionsThenDoNotInitializeOrExposeSharedPersonalData() {
        VaadinMock.mockSystem(new UserDTO("Guest 1"));

        assertTrue(collectionService.getForUser(UserDTO.GUEST_ID).isEmpty());
        assertTrue(collectionService.getForUser(3).isEmpty());
        assertTrue(collectionService.findById(12).isEmpty());

        verifyNoInteractions(collections, variables);
    }

    @Test
    void whenGuestLoadsVariablesThenDoNotReadPersonalData() {
        VaadinMock.mockSystem(new UserDTO("Guest 1"));

        assertTrue(variableService.loadForCollection(12).isEmpty());
        assertTrue(variableService.loadForCollections(3, List.of(12)).isEmpty());
        assertTrue(variableService.findByCollectionIdAndName(12, "secret").isEmpty());
        assertTrue(variableService.loadGlobalVariables(UserDTO.GUEST_ID).isEmpty());
        assertTrue(variableService.loadGlobalVariablesByName(3, "secret").isEmpty());

        verifyNoInteractions(variables);
    }

    @Test
    void whenGuestMutatesVariablesThenRejectBeforeRepositoryAccess() {
        VaadinMock.mockSystem(new UserDTO("Guest 1"));
        UserVariableDTO variable = new UserVariableDTO();
        variable.setId(8);
        variable.setCollectionId(12);
        UserVariableCollectionDTO collection = UserVariableCollectionDTO.builder()
                .id(12).userId(3).name("Registered collection").build();

        assertThrows(IllegalStateException.class, () -> variableService.save(variable));
        assertThrows(IllegalStateException.class, () -> variableService.delete(variable));
        assertThrows(IllegalStateException.class, () -> variableService.deleteAllByCollectionId(12));
        assertThrows(IllegalStateException.class, () -> variableService.cloneForCollection(13, collection));

        verifyNoInteractions(collections, variables);
    }

    @Test
    void whenGuestMutatesCollectionThenRejectBeforeRepositoryAccess() {
        VaadinMock.mockSystem(new UserDTO("Guest 1"));
        UserVariableCollectionDTO collection = UserVariableCollectionDTO.builder()
                .id(12).userId(3).name("Registered collection").build();
        List<UserVariable> rows = List.of(new UserVariable());

        assertThrows(IllegalStateException.class, () -> collectionService.save(collection));
        assertThrows(IllegalStateException.class, () -> collectionService.remove(collection));
        assertThrows(IllegalStateException.class, () -> collectionService.saveVariables(12, rows));
        assertThrows(IllegalStateException.class, () -> collectionService.createGlobalCollection(3));
        assertThrows(IllegalStateException.class, () -> collectionService.clone(collection));

        verifyNoInteractions(collections, variables);
    }

    @Test
    void whenNoUiSessionTargetsGuestAccountThenDoNotInitializeCollections() {
        CurrentInstance.clearAll();
        UserVariableCollectionDTO collection = UserVariableCollectionDTO.builder()
                .userId(UserDTO.GUEST_ID).name("Preview collection").build();

        assertTrue(collectionService.getForUser(UserDTO.GUEST_ID).isEmpty());
        assertTrue(variableService.loadGlobalVariables(UserDTO.GUEST_ID).isEmpty());
        assertTrue(variableService.loadGlobalVariablesByName(UserDTO.GUEST_ID, "secret").isEmpty());
        assertThrows(IllegalStateException.class, () -> collectionService.save(collection));
        assertThrows(IllegalStateException.class,
                () -> collectionService.createGlobalCollection(UserDTO.GUEST_ID));

        verifyNoInteractions(collections, variables);
    }

    @Test
    void whenRegisteredUserHasOnlyGuestRoleThenAllowPersonalVariableAndCollectionWrites() {
        VaadinMock.mockSystem(new UserDTO(3, "registered", null), Set.of(Role.GUEST_ROLE));
        UserVariableCollectionDTO collection = UserVariableCollectionDTO.builder()
                .userId(3).name("Registered collection").build();
        UserVariableDTO variable = new UserVariableDTO();
        variable.setCollectionId(12);
        variable.setName("example");
        when(collections.saveAndFlush(any(UserVariableCollection.class))).thenAnswer(invocation -> {
            UserVariableCollection saved = invocation.getArgument(0);
            saved.setId(12);
            return saved;
        });
        when(variables.saveAndFlush(any(UserVariable.class))).thenAnswer(invocation -> {
            UserVariable saved = invocation.getArgument(0);
            saved.setId(8);
            return saved;
        });

        assertEquals(12, collectionService.save(collection).getId());
        assertEquals(8, variableService.save(variable));
        verify(collections).saveAndFlush(any(UserVariableCollection.class));
        verify(variables).saveAndFlush(any(UserVariable.class));
    }
}
