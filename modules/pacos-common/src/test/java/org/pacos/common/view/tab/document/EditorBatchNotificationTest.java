package org.pacos.common.view.tab.document;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.component.tab.document.SaveResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorBatchNotificationTest {

    @Test
    void whenMultipleDocumentsSavedThenReportOneSummary() {
        var result = new BatchResult<>(BatchResult.Status.COMPLETED, List.of(
                new BatchResult.Entry<>("a", SaveResult.<String>saved()),
                new BatchResult.Entry<>("b", SaveResult.<String>saved())));

        var summary = EditorBatchNotification.summarize(result).orElseThrow();

        assertEquals(EditorBatchNotification.Severity.SUCCESS, summary.severity());
        assertEquals("2 documents saved", summary.message());
    }

    @Test
    void whenAllDocumentsSkippedThenDoNotNotify() {
        var result = new BatchResult<>(BatchResult.Status.COMPLETED, List.of(
                new BatchResult.Entry<>("a", new SaveResult<String>(SaveResult.Status.SKIPPED, null, null))));

        assertTrue(EditorBatchNotification.summarize(result).isEmpty());
    }

    @Test
    void whenBatchPartiallySavedThenReportCommittedCountAndFailure() {
        var result = new BatchResult<>(BatchResult.Status.FAILED, List.of(
                new BatchResult.Entry<>("a", SaveResult.<String>saved()),
                new BatchResult.Entry<>("b", SaveResult.<String>failed("Validation failed"))));

        var summary = EditorBatchNotification.summarize(result).orElseThrow();

        assertEquals(EditorBatchNotification.Severity.WARNING, summary.severity());
        assertTrue(summary.message().startsWith("Document saved"));
        assertTrue(summary.message().contains("Validation failed"));
    }

    @Test
    void whenBatchCancelledWithoutSavesThenDoNotNotify() {
        assertTrue(EditorBatchNotification.summarize(
                new BatchResult<String>(BatchResult.Status.CANCELLED, List.of())).isEmpty());
    }

    @Test
    void whenSaveFailsWithoutMessageThenReportFailureStatus() {
        var result = new BatchResult<>(BatchResult.Status.FAILED, List.of(
                new BatchResult.Entry<>("a", SaveResult.<String>failed(null))));

        var summary = EditorBatchNotification.summarize(result).orElseThrow();

        assertEquals(EditorBatchNotification.Severity.ERROR, summary.severity());
        assertEquals("Operation could not be completed: FAILED", summary.message());
    }

    @Test
    void whenCloseCommitsWithWarningThenReportReconciliationMessage() {
        var result = new BatchResult<String>(BatchResult.Status.COMMITTED_WITH_WARNING,
                List.of(), List.of("Reconciliation required", "Reconciliation required"));

        var summary = EditorBatchNotification.summarize(result).orElseThrow();

        assertEquals(EditorBatchNotification.Severity.WARNING, summary.severity());
        assertEquals("Operation completed with warnings: Reconciliation required", summary.message());
    }

    @Test
    void whenSingleSaveCompletesThenReportSingularSuccess() {
        var result = new BatchResult<>(BatchResult.Status.COMPLETED, List.of(
                new BatchResult.Entry<>("a", SaveResult.<String>saved())));

        var summary = EditorBatchNotification.summarize(result).orElseThrow();

        assertEquals(EditorBatchNotification.Severity.SUCCESS, summary.severity());
        assertEquals("Document saved", summary.message());
    }

    @Test
    void whenSaveCommittedBeforeCancellationThenReportPartialCompletion() {
        var result = new BatchResult<>(BatchResult.Status.CANCELLED, List.of(
                new BatchResult.Entry<>("a", SaveResult.<String>saved()),
                new BatchResult.Entry<>("b", new SaveResult<String>(SaveResult.Status.CANCELLED, null, null))));

        var summary = EditorBatchNotification.summarize(result).orElseThrow();

        assertEquals(EditorBatchNotification.Severity.WARNING, summary.severity());
        assertEquals("Document saved; remaining operation cancelled", summary.message());
    }
}
