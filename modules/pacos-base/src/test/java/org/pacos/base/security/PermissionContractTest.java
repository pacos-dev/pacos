package org.pacos.base.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

class PermissionContractTest {

    @Test
    void whenPermissionDoesNotDeclareScopeThenDefaultToUi() {
        var permission = mock(Permission.class, CALLS_REAL_METHODS);
        assertEquals(PermissionScope.UI, permission.getScope());
    }
}
