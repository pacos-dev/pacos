package org.pacos.core.component.credential.service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.pacos.core.component.credential.security.VaultCryptography;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CredentialValueCodecTest {

    private final ObjectMapper mapper = mock(ObjectMapper.class);
    private final VaultCryptography cryptography = mock(VaultCryptography.class);
    private final CredentialValueCodec codec = new CredentialValueCodec(cryptography, mapper);

    @Test
    void whenEncodeForeignMapThenSerializeOnlyNeutralMap() {
        var foreign = new LinkedHashMap<String, String>() {};
        foreign.put("read", "true");
        when(mapper.writeValueAsBytes(any())).thenReturn(new byte[0]);
        when(cryptography.encrypt(any(), any())).thenReturn(new byte[]{1});

        assertArrayEquals(new byte[]{1}, codec.encrypt(UUID.randomUUID(), "scopes", CredentialFieldType.KEY_VALUE, foreign));
        verify(mapper).writeValueAsBytes(argThat(value ->
                value.getClass() == LinkedHashMap.class && Map.of("read", "true").equals(value)));
    }

    @Test
    void whenEncodeNonStandardNumberThenSerializeNeutralDecimal() {
        when(mapper.writeValueAsBytes(any())).thenReturn(new byte[0]);
        when(cryptography.encrypt(any(), any())).thenReturn(new byte[]{1});

        assertArrayEquals(new byte[]{1}, codec.encrypt(UUID.randomUUID(), "number",
                CredentialFieldType.NUMBER, new AtomicInteger(42)));
        verify(mapper).writeValueAsBytes(new BigDecimal("42"));
    }

    @Test
    void whenEncodeStandardNumbersThenPreserveTheirRepresentation() {
        when(mapper.writeValueAsBytes(any())).thenReturn(new byte[0]);
        when(cryptography.encrypt(any(), any())).thenReturn(new byte[]{1});
        List<Number> numbers = List.of((byte) 1, (short) 2, 3, 4L, 5F, 6D,
                new BigDecimal("7.50"), new BigInteger("8"));

        for (Number number : numbers) {
            codec.encrypt(UUID.randomUUID(), "number", CredentialFieldType.NUMBER, number);
            verify(mapper).writeValueAsBytes(number);
        }
    }
}
