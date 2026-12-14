package org.pacos.config.repository.data;

import org.pacos.config.property.ApplicationProperties;
import org.pacos.config.property.PropertyName;

public record AppRepository(
        String id,
        String url) {

    public static final String DEFAULT_MODULE_REPOSITORY_URL =
            "https://repo.pacos.dev/repository/pacos-maven-repo";
    public static final String DEFAULT_PLUGIN_REPOSITORY_URL = DEFAULT_MODULE_REPOSITORY_URL;

    /** An explicitly configured alternate module repository may contain development builds. */
    public boolean allowsAutomaticSnapshotSelection() {
        return url != null && !url.isBlank()
                && !DEFAULT_MODULE_REPOSITORY_URL.equals(url.replaceFirst("/+$", ""));
    }

    public static AppRepository moduleRepo() {
        return new AppRepository("pacos-module-repo", ApplicationProperties.get()
                .getProperty(PropertyName.MODULE_LIST_REPO_URL.getPropertyName()));
    }

    public static AppRepository pluginRepo() {
        return new AppRepository("pacos-plugin-repo", DEFAULT_PLUGIN_REPOSITORY_URL);
    }

    @Override
    public String toString() {
        return "AppRepository{" +
                "name='" + id + '\'' +
                ", url='" + url + '\'' +
                '}';
    }
}
