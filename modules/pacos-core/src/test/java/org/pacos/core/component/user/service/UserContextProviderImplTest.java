package org.pacos.core.component.user.service;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.pacos.base.session.UserDTO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserContextProviderImplTest {

    @Test
    void whenFindUserContextThenReturnPersistedUser() {
        UserService users = mock(UserService.class);
        UserDTO user = new UserDTO(1, "owner", 3);
        when(users.loadUserById(1)).thenReturn(Optional.of(user));
        assertEquals(Optional.of(user), new UserContextProviderImpl(users).findUserContext(1));
    }

    @Test
    void whenFindMissingUserContextThenReturnEmpty() {
        UserService users = mock(UserService.class);
        when(users.loadUserById(1)).thenReturn(Optional.empty());
        assertEquals(Optional.empty(), new UserContextProviderImpl(users).findUserContext(1));
    }
}
