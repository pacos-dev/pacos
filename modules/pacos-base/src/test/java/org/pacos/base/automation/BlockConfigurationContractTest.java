package org.pacos.base.automation;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

class BlockConfigurationContractTest {

    @Test
    void whenValidateConfigurationByDefaultThenReturnNoViolations() {
        BlockFormHandler<?> handler = mock(BlockFormHandler.class, CALLS_REAL_METHODS);
        assertEquals(List.of(), handler.validateConfiguration(null));
    }

    @Test
    void whenMetadataHasNoCustomIconThenReturnEmptyOptional() {
        BlockMetadata metadata = mock(BlockMetadata.class, CALLS_REAL_METHODS);
        assertEquals(Optional.empty(), metadata.icon());
    }

    @Test
    void whenCreateIconWithValidPathThenRetainPath() {
        String path = "M 1 2 L 3 4 Z";
        assertEquals(path, new BlockIcon(path).path());
        assertEquals(4096, new BlockIcon("M" + "1".repeat(4095)).path().length());
    }

    @Test
    void whenCreateIconWithInvalidPathThenRejectPath() {
        assertThrows(NullPointerException.class, () -> new BlockIcon(null));
        assertThrows(IllegalArgumentException.class, () -> new BlockIcon(" "));
        String path = "M" + "1".repeat(4096);
        assertThrows(IllegalArgumentException.class, () -> new BlockIcon(path));
        assertThrows(IllegalArgumentException.class, () -> new BlockIcon("<svg>"));
    }

    @Test
    void whenCreateErrorViolationThenRetainDiagnostic() {
        ConfigurationViolation violation = ConfigurationViolation.error("url", "Required");
        assertEquals("url", violation.field());
        assertEquals("Required", violation.message());
        assertEquals(ConfigurationViolation.Severity.ERROR, violation.severity());
        assertEquals(ConfigurationViolation.Severity.WARNING,
                new ConfigurationViolation("url", "Deprecated", ConfigurationViolation.Severity.WARNING).severity());
    }

    @Test
    void whenCreateViolationWithMissingAttributeThenRejectDiagnostic() {
        assertThrows(NullPointerException.class, () -> ConfigurationViolation.error(null, "Required"));
        assertThrows(NullPointerException.class, () -> ConfigurationViolation.error("url", null));
        assertThrows(NullPointerException.class, () -> new ConfigurationViolation("url", "Required", null));
    }
}
