package org.pacos.common.view.tab.document;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.component.tab.document.SaveResult;
import org.pacos.base.utils.notification.NotificationUtils;

/** Presents one terminal notification for a batch, independent of domain post-save hooks. */
public final class EditorBatchNotification {

    private EditorBatchNotification() {
    }

    public static void show(BatchResult<?> batch) {
        summarize(batch).ifPresent(summary -> {
            switch (summary.severity()) {
                case SUCCESS -> NotificationUtils.success(summary.message());
                case WARNING -> NotificationUtils.info(summary.message());
                case ERROR -> NotificationUtils.error(summary.message());
            }
        });
    }

    static Optional<Summary> summarize(BatchResult<?> batch) {
        long saved = batch.entries().stream().filter(entry -> entry.result().committed()).count();
        List<String> problems = new ArrayList<>(batch.warnings());
        boolean warning = batch.status() == BatchResult.Status.COMMITTED_WITH_WARNING
                || batch.entries().stream().anyMatch(entry ->
                        entry.result().status() == SaveResult.Status.COMMITTED_WITH_WARNING);
        boolean failed = batch.status() == BatchResult.Status.FAILED || batch.status() == BatchResult.Status.STALE;
        batch.entries().stream().map(BatchResult.Entry::result)
                .filter(result -> !result.permitsClose() && result.status() != SaveResult.Status.CANCELLED)
                .map(EditorBatchNotification::problemMessage)
                .forEach(problems::add);
        String count = saved == 1 ? "Document saved" : saved + " documents saved";
        if (failed || warning || !problems.isEmpty()) {
            return Optional.of(problemSummary(saved, warning, count, problems));
        }
        if (saved > 0) {
            boolean completed = batch.status() == BatchResult.Status.COMPLETED;
            return Optional.of(new Summary(completed ? Severity.SUCCESS : Severity.WARNING,
                    completed ? count : count + "; remaining operation cancelled"));
        }
        return Optional.empty();
    }

    private static String problemMessage(SaveResult<?> result) {
        String message = result.message();
        return message == null || message.isBlank() ? result.status().name() : message;
    }

    private static Summary problemSummary(long saved, boolean warning, String count, List<String> problems) {
        String prefix = problemPrefix(saved, warning, count);
        String details = problems.stream().filter(message -> message != null && !message.isBlank())
                .distinct().collect(Collectors.joining("; "));
        return new Summary(saved > 0 || warning ? Severity.WARNING : Severity.ERROR,
                details.isEmpty() ? prefix : prefix + ": " + details);
    }

    private static String problemPrefix(long saved, boolean warning, String count) {
        if (saved > 0) {
            return count + "; operation incomplete or completed with warnings";
        }
        return warning ? "Operation completed with warnings" : "Operation could not be completed";
    }

    enum Severity { SUCCESS, WARNING, ERROR }

    record Summary(Severity severity, String message) {
    }
}
