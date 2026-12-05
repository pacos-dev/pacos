package org.pacos.common.view.tab.document;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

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
        boolean warning = batch.status() == BatchResult.Status.COMMITTED_WITH_WARNING;
        boolean failed = batch.status() == BatchResult.Status.FAILED || batch.status() == BatchResult.Status.STALE;
        for (var entry : batch.entries()) {
            var result = entry.result();
            if (result.status() == SaveResult.Status.COMMITTED_WITH_WARNING) {
                warning = true;
            }
            if (!result.permitsClose() && result.status() != SaveResult.Status.CANCELLED) {
                String message = result.message();
                problems.add(message == null || message.isBlank() ? result.status().name() : message);
            }
        }
        String count = saved == 1 ? "Document saved" : saved + " documents saved";
        if (failed || warning || !problems.isEmpty()) {
            String prefix = saved > 0 ? count + "; operation incomplete or completed with warnings"
                    : warning ? "Operation completed with warnings" : "Operation could not be completed";
            String details = problems.stream().filter(message -> message != null && !message.isBlank())
                    .distinct().collect(Collectors.joining("; "));
            return Optional.of(new Summary(saved > 0 || warning ? Severity.WARNING : Severity.ERROR,
                    details.isEmpty() ? prefix : prefix + ": " + details));
        }
        if (saved > 0) {
            return Optional.of(new Summary(batch.status() == BatchResult.Status.COMPLETED
                    ? Severity.SUCCESS : Severity.WARNING,
                    batch.status() == BatchResult.Status.COMPLETED ? count : count + "; remaining operation cancelled"));
        }
        return Optional.empty();
    }

    enum Severity { SUCCESS, WARNING, ERROR }

    record Summary(Severity severity, String message) {
    }
}
