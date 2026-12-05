package org.pacos.base.window;

import java.util.List;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;
import org.pacos.base.event.UISystem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class WindowHeaderTest {

    @Test
    void whenCloseButtonReplacedThenKeepStandardOrder() {
        var header = new WindowHeader("Window", mock(DesktopWindow.class), mock(UISystem.class));
        var replacement = new Button();

        header.addCloseButton(replacement);

        assertEquals(List.of(replacement, header.getMinimizeBtn(), header.getExpandBtn()),
                header.getLeft().getChildren().toList());
    }

    @Test
    void whenControlsReplacedInDifferentOrderThenKeepStandardOrderAndCustomContent() {
        var header = new WindowHeader("Window", mock(DesktopWindow.class), mock(UISystem.class));
        var extra = new Span("Extra");
        header.addToLeftSide(extra);
        var expand = new Button();
        var minimize = new Button();
        var close = new Button();

        header.addExpandButton(expand);
        header.addCloseButton(close);
        header.addMinimizeButton(minimize);

        assertEquals(List.of(close, minimize, expand, extra), header.getLeft().getChildren().toList());
    }

    @Test
    void whenMinimizeRemovedThenKeepRemainingControlsInOrder() {
        var header = new WindowHeader("Window", mock(DesktopWindow.class), mock(UISystem.class));
        header.getLeft().remove(header.getMinimizeBtn());
        var close = new Button();

        header.addCloseButton(close);

        assertEquals(List.of(close, header.getExpandBtn()), header.getLeft().getChildren().toList());
    }
}
