package org.pacos.core.component.plugin.manager.runtime;

/** Compatibility decision for a declared V2 contract and the resolved host contract. */
interface HostContractVersionPolicy {
    boolean compatible(String requestedGav, String availableGav);
}

/** Temporary fail-closed policy until contract ABI compatibility is specified. */
final class ExactGavHostContractVersionPolicy implements HostContractVersionPolicy {
    @Override
    public boolean compatible(String requestedGav, String availableGav) {
        return requestedGav.equals(availableGav);
    }
}
