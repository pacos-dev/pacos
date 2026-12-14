package org.pacos.core.component.plugin.manager.isolation;

import java.util.Objects;

import org.pacos.base.automation.ExecutableBlock;
import org.pacos.base.automation.ProcessVariableManager;

final class ContractRuntimeRegistration {

    private ContractRuntimeProbe runtime;
    private int admittedUses;
    private boolean retiring;

    ContractRuntimeRegistration(ContractRuntimeProbe runtime) {
        this.runtime = Objects.requireNonNull(runtime);
    }

    synchronized Use acquireBlock() {
        if (retiring || runtime == null) {
            throw new IllegalStateException("Extension admission is closed");
        }
        var block = runtime.blocks().getFirst();
        admittedUses++;
        return new Use(block);
    }

    synchronized void stop() {
        if (runtime == null) {
            return;
        }
        retiring = true;
        if (admittedUses != 0) {
            throw new IllegalStateException("Dependent execution is active");
        }
        runtime.prepareShutdown();
        runtime.close();
        runtime = null;
    }

    synchronized boolean registered() {
        return runtime != null;
    }

    final class Use implements AutoCloseable {

        private ExecutableBlock<?> block;

        private Use(ExecutableBlock<?> block) {
            this.block = block;
        }

        synchronized void invoke(ContractRuntimeProbe consumer, ProcessVariableManager variables) throws Exception {
            if (block == null) {
                throw new IllegalStateException("Extension lease is closed");
            }
            consumer.invoke(block, variables);
        }

        @Override
        public synchronized void close() {
            if (block != null) {
                block = null;
                synchronized (ContractRuntimeRegistration.this) {
                    admittedUses--;
                }
            }
        }
    }
}
