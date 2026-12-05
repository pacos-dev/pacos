package org.pacos.core.component.variable.view.user;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.pacos.core.component.variable.dto.UserVariableDTO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserVariableClipboardCodecTest {

    private final UserVariableClipboardCodec codec = new UserVariableClipboardCodec();

    @Test
    void whenEncodeCurrentValueThenPreserveClipboardFormat() {
        var row = row("host", "initial", "localhost");

        assertEquals("\"host\":\"localhost\"", codec.encode(List.of(row)));
    }

    @Test
    void whenCurrentValueEmptyThenEncodeInitialValue() {
        var row = row("host", "initial", "");

        assertEquals("\"host\":\"initial\"", codec.encode(List.of(row)));
    }

    @Test
    void whenDecodeValidEntryThenInitializeBothValuesAndIdentity() {
        var row = codec.decode("\"host\":\"localhost\"").getFirst();

        assertEquals("host", row.getName());
        assertEquals("localhost", row.getInitialValue());
        assertEquals("localhost", row.getCurrentValue());
        assertTrue(row.isEnabled());
        assertNotNull(row.getUuid());
    }

    @Test
    void whenDecodeEmptyValueThenPreserveEmptyValue() {
        var row = codec.decode("\"host\":\"\"").getFirst();

        assertEquals("", row.getInitialValue());
        assertEquals("", row.getCurrentValue());
    }

    @Test
    void whenDecodeInvalidTextThenReturnEmptyList() {
        assertTrue(codec.decode("invalid").isEmpty());
        assertTrue(codec.decode("").isEmpty());
    }

    @Test
    void whenEncodeEmptyRowsThenReturnEmptyText() {
        assertEquals("", codec.encode(List.of()));
    }

    private UserVariableDTO row(String name, String initial, String current) {
        var row = new UserVariableDTO();
        row.setName(name);
        row.setInitialValue(initial);
        row.setCurrentValue(current);
        return row;
    }
}
