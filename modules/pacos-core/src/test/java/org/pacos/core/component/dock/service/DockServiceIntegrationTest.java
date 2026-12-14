package org.pacos.core.component.dock.service;

import java.util.List;

import org.config.IntegrationTestContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.core.component.dock.domain.DockConfiguration;
import org.pacos.core.component.dock.repository.DockConfigurationRepository;
import org.pacos.core.component.user.domain.User;
import org.pacos.core.component.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DockServiceIntegrationTest extends IntegrationTestContext {

    @Autowired
    private DockService dockService;
    @Autowired
    private DockConfigurationRepository repository;

    @Autowired
    private UserRepository users;
    private int firstUserId;
    private int secondUserId;

    @BeforeEach
    void prepareUsers() {
        firstUserId = createUser("dock-first");
        secondUserId = createUser("dock-second");
    }

    private int createUser(String login) {
        User user = new User();
        user.setLogin(login);
        user.setPasswordHash("test");
        return users.saveAndFlush(user).getId();
    }

    @Test
    void whenAddActivatorThenEntityIsStoredInDB() {
        //when
        DockConfiguration activator = dockService.addActivator("org.pacos.test.class", firstUserId);
        //then
        assertNotNull(activator.getId());
        assertEquals(1, repository.count());
    }

    @Test
    void whenRemoveActivatorThenRemoveFromDB() {
        //given
        dockService.addActivator("org.pacos.test.class", firstUserId);
        dockService.addActivator("org.pacos.test.class2", firstUserId);
        assertEquals(2, repository.count());
        //when
        dockService.removeActivator("org.pacos.test.class", firstUserId);
        //then
        assertEquals(1, repository.count());
    }

    @Test
    void whenFindByUserIdThenReturnTwoResults() {
        //given
        dockService.addActivator("org.pacos.test.class", firstUserId);
        DockConfiguration config1 = dockService.addActivator("org.pacos.test.class", secondUserId);
        DockConfiguration config2 = dockService.addActivator("org.pacos.test.class2", secondUserId);
        assertEquals(3, repository.count());
        //when
        List<DockConfiguration> configurations = dockService.findByUserIdOrderByOrderNum(secondUserId);
        //then
        assertEquals(2, configurations.size());
        assertTrue(configurations.contains(config1));
        assertTrue(configurations.contains(config2));
    }

    @Test
    void whenNoConfigurationThenReturnEmptyList() {
        //when
        List<DockConfiguration> configurations = dockService.findByUserIdOrderByOrderNum(firstUserId);
        //then
        assertTrue(configurations.isEmpty());
    }
}