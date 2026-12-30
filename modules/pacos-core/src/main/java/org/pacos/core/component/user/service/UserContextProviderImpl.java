package org.pacos.core.component.user.service;

import java.util.Optional;

import org.pacos.base.session.UserContextProvider;
import org.pacos.base.session.UserDTO;
import org.springframework.stereotype.Component;

/**
 * Resolves persisted user context through the platform account service without
 * depending on a Vaadin session or the variable provider registry.
 */
@Component
public class UserContextProviderImpl implements UserContextProvider {

    private final UserService users;

    /**
     * Creates a provider backed by the platform account service.
     *
     * @param users service used to load persisted account data
     */
    public UserContextProviderImpl(UserService users) {
        this.users = users;
    }

    /** {@inheritDoc} */
    @Override
    public Optional<UserDTO> findUserContext(int userId) {
        return users.loadUserById(userId);
    }
}
