package org.pacos.core.component.plugin.manager.isolation.persistence.jpa;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaIsolationRepository extends JpaRepository<JpaIsolationEntity, Long> {

    List<JpaIsolationSummary> findByName(String name);
}
