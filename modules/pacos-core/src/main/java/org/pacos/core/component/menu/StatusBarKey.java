package org.pacos.core.component.menu;

import java.util.UUID;

/** Identifies an extension within a single plugin runtime activation. */
record StatusBarKey(UUID owner, String id) {}
