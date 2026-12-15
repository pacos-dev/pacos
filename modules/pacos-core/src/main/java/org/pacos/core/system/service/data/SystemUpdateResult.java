package org.pacos.core.system.service.data;

import org.pacos.core.system.service.SemanticVersion;

public record SystemUpdateResult(String previousVersion, String currentVersion) {

    public boolean isToUpdate() {
        return previousVersion != null && currentVersion != null
                && new SemanticVersion(currentVersion).isNewestThan(new SemanticVersion(previousVersion));
    }

    public String updateResult() {
        StringBuilder sb = new StringBuilder();
        sb.append("System update result: \n");
        if (isToUpdate()) {
            sb.append(String.format("\tUpdated from version='%s' to version='%s'%n", previousVersion(), currentVersion()));
        } else {
            sb.append("\tNo updates");
        }
        return sb.toString();
    }
}
