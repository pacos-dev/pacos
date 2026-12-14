package org.pacos.core.component.plugin.manager.isolation.persistence.jpa;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "ISOLATION_ENTITY")
public class JpaIsolationEntity {

    @Id
    private Long id;

    @Version
    private Long version;

    private String name;

    protected JpaIsolationEntity() {
    }

    public JpaIsolationEntity(long id, String name) {
        this.id = id;
        this.name = name;
    }

    public Long getId() {
        return id;
    }

    public Long getVersion() {
        return version;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
