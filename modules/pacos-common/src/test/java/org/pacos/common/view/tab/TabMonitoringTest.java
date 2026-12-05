package org.pacos.common.view.tab;

import com.vaadin.flow.component.html.Span;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabMonitoringTest {

    @Test
    void whenCreateTabMonitoringThenSetSpanAsLabel(){
        TabMonitoring monitoring = new TabMonitoring("test");

        assertTrue(monitoring.getChildren().findFirst().isPresent());
        assertEquals("test",((Span)monitoring.getChildren().findFirst().get()).getText());
    }

    @Test
    void whenUpdateLabelThenUpdateSpanContent(){
        TabMonitoring monitoring = new TabMonitoring("test");
        monitoring.updateLabel("test2");
        //then
        assertTrue(monitoring.getChildren().findFirst().isPresent());
        assertEquals("test2",((Span)monitoring.getChildren().findFirst().get()).getText());
    }

    @Test
    void whenMarkAsChangedThenSetStyleOnSpanLabel(){
        TabMonitoring monitoring = new TabMonitoring("test");
        monitoring.markChanges(true);
        //then
        assertTrue(monitoring.getChildren().findFirst().isPresent());
        assertTrue(monitoring.getChildren().findFirst().orElseThrow().hasClassName("changes"));
        assertTrue(monitoring.hasThemeName("warning"));
    }

    @Test
    void whenMarkAsNoChangedThenRemoveStyle(){
        TabMonitoring monitoring = new TabMonitoring("test");
        monitoring.markChanges(true);
        //then
        monitoring.markChanges(false);
        assertTrue(monitoring.getChildren().findFirst().isPresent());
        assertFalse(monitoring.getChildren().findFirst().orElseThrow().hasClassName("changes"));
        assertTrue(monitoring.getChildren().findFirst().orElseThrow().hasClassName("pacos-tab-label"));
        assertFalse(monitoring.hasThemeName("warning"));
    }

}