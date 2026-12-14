package org.pacos.core.component.plugin.manager.isolation;

import java.lang.ref.WeakReference;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClassLoaderRetentionDiagnosticsTest {

    @Test
    void whenCaptureRetainedCyclesThenReportIndicesAndTotals() {
        ClassLoader loader = getClass().getClassLoader();
        List<WeakReference<ClassLoader>> shared = List.of(new WeakReference<>(loader), new WeakReference<>(null));
        List<WeakReference<ClassLoader>> isolated = List.of(new WeakReference<>(null), new WeakReference<>(loader));

        var result = ClassLoaderRetentionDiagnostics.capture("example", shared, isolated);

        assertEquals(List.of(1), result.sharedCycles());
        assertEquals(List.of(2), result.privateCycles());
        assertEquals("example: sharedRetained=1/2 cycles=[1]; privateRetained=1/2 cycles=[2]", result.summary());
    }

    @Test
    void whenCapturePrivateOnlyCyclesThenReportNoSharedBaseline() {
        var result = ClassLoaderRetentionDiagnostics.capture("alone", List.of(), List.of(new WeakReference<>(null)));

        assertEquals("alone: sharedRetained=0/0 cycles=[]; privateRetained=0/1 cycles=[]", result.summary());
    }
}
