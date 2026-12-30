package org.pacos.base.session;

import java.util.Optional;

/**
 * Resolves the current persisted user context for session-independent operations.
 * Implementations do not require or create a UI session. Resolving a context
 * does not authenticate the caller or authorize operations on behalf of the user.
 */
public interface UserContextProvider {

    /**
     * Loads the current user context, including the selected variable collection.
     *
     * @param userId persisted account identifier
     * @return the current context, or an empty optional if the account does not exist
     */
    Optional<UserDTO> findUserContext(int userId);
}
