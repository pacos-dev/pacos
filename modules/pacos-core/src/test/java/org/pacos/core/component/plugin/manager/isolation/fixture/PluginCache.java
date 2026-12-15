package org.pacos.core.component.plugin.manager.isolation.fixture;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

public final class PluginCache implements Supplier<Integer> {

    private static final AtomicInteger INVOCATIONS = new AtomicInteger();

    @Override
    public Integer get() {
        return INVOCATIONS.incrementAndGet();
    }
}
