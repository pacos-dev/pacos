package org.pacos.core;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class JvmSchedulerPluginProbe {

    public static void initialize() {
        CompletableFuture.runAsync(() -> {},
                CompletableFuture.delayedExecutor(1, TimeUnit.MILLISECONDS, Runnable::run)).join();
    }
}
