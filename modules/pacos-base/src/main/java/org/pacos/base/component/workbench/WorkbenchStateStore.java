package org.pacos.base.component.workbench;

import java.util.Optional;

/** Platform-owned persistence for the authenticated user's layout preferences. */
public interface WorkbenchStateStore {

    Optional<WorkbenchState> load(WorkbenchKey key);

    void save(WorkbenchKey key, WorkbenchState state);

    void reset(WorkbenchKey key);
}
