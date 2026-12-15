package org.pacos.base.camunda;

/**
 * @deprecated Retained for source and binary linkage compatibility only; unsupported by PacOS runtime since 3.8.
 * Use {@link org.pacos.base.automation.ResultVariable}. Scheduled for removal in 4.0.
 */
// Retain the legacy binary/source contract until its scheduled removal in PacOS 4.0.
@SuppressWarnings({"java:S1133", "java:S5738"})
@Deprecated(since = "3.8.0", forRemoval = true)
public record ResultVariable(String name, String description) {

}
