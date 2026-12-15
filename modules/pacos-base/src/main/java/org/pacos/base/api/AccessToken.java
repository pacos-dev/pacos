package org.pacos.base.api;

/**
 * Contains basis info about token
 *
 * @param name
 * @param token
 */
public record AccessToken(String name, String token) {

    @Override
    public String toString() {
        return "AccessToken[name=" + name + ", token=REDACTED]";
    }

}
