package org.pacos.core.component.user.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import org.pacos.core.component.user.domain.User;

@Repository
public interface UserRepository extends JpaRepository<User, Integer> {

    boolean existsByLogin(String userName);

    @Query(value = "VALUES (NEXT VALUE FOR APP_USER_SEQ)", nativeQuery = true)
    int nextUserIdentity();

    @Modifying
    @Query(value = """
            INSERT INTO APP_USER (ID, LOGIN, PASSWORD_HASH, ONBOARDING_DISMISSED)
            VALUES (:id, :login, :passwordHash, false)
            """, nativeQuery = true)
    void insertInitialAccount(@Param("id") int id, @Param("login") String login,
            @Param("passwordHash") String passwordHash);

    /** Serializes preference writes for an owner, including the first insert. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :userId")
    Optional<User> findForWorkbenchUpdate(@Param("userId") int userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :userId")
    Optional<User> findForTabSheetUpdate(@Param("userId") int userId);

    boolean existsByIdAndOnboardingDismissedTrue(Integer id);

    @Modifying
    @Query("UPDATE User SET onboardingDismissed = true WHERE id = :userId")
    void markOnboardingDismissed(@Param("userId") int userId);

    Optional<User> findByLogin(String login);

    Optional<User> findByToken(String tokenValue);

    @Modifying
    @Query("UPDATE User set token=:token where id = :id")
    void saveToken(@Param("token") String token, @Param("id") int id);

    @Modifying
    @Query("UPDATE User set variableCollectionId=:collectionId where id = :userId")
    void saveVariableCollection(@Param("userId") int id, @Param("collectionId") Integer variableCollectionId);

    @Query("FROM User u LEFT JOIN FETCH u.roles")
    Collection<User> findAllWithRoles();

    @Query("select r.id from User u join u.roles r where u.id = :userId")
    List<Integer> findRoleIdsByUserId(@Param("userId") int userId);
}
