# Session executor recovery (#161)

The bounded session executor uses 10 workers and 20 queued tasks. Rejection must not lose queued lifecycle operations.

## Scheduling and ordering

- The scheduler allows at most one scheduled wakeup per session and an independent 250 ms retry worker. Rejection leaves already-queued work recoverable; no synchronous
  cross-session drain on the publisher.
- Settings and variable-provider retirement must be acknowledged before context shutdown. The existing PluginShutdownTimeout keeps the same pending action after timeout and
  consumes its result on retry.
- The service batches repeated install/download progress notifications using scalar event/group/artifact/version/state keys. Each contiguous batch queues one FutureAccess; repeated
  occurrences of a key replace its payload and move it to the end. Distinct states, versions and artifacts remain distinct. All other notifications and ordered cleanup/registration
  operations seal the batch and retain FIFO position. No arbitrary commands are discarded. Destruction removes the active batch; delivery checks the registered session.
- Retry attempts rotate sessions to the end of the pending set and stop the pass on executor rejection. The next pass begins with sessions that have not yet had a turn. The set lock is held only for short bookkeeping operations, never during Vaadin callbacks or executor submission.
- This bounds repeated progress notifications per contiguous batch by the number of distinct keys, not all Vaadin FutureAccess tasks or all possible unique artifact versions. Installed/uninstalled events and mandatory cleanup are intentionally not collapsed. Timeout still means STOP_FAILED with resources retained if cleanup has not completed; no force unload.

See [E2E tests](../e2e-tests/README.md) for the packaged session stress probe.
