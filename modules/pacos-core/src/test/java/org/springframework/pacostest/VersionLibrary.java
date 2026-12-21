package org.springframework.pacostest;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public final class VersionLibrary {
    private static int calls;
    private final boolean initializedWithPrivateTccl =
            Thread.currentThread().getContextClassLoader() == getClass().getClassLoader();

    public String invoke() throws Exception {
        calls++;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("private-version.txt")) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8) + ":" + calls + ":"
                    + initializedWithPrivateTccl;
        }
    }
}
