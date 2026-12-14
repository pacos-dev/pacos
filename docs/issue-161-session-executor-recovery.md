# Session executor recovery — #161

The release QA reproduced executor rejection at 10 workers / 20 queued tasks, including failed plugin shutdown with disconnected and active sessions. Local source changes on RELEASE_3.8 retain the same bounded executor and the existing unload cursor. No production settings, plugin API, plugin repository or deployed environment are changed.

## Implementation and ordering

- 1abf3b43 introduced at most one scheduled wakeup per session and an independent 250 ms retry worker. Rejection leaves already-queued work recoverable; no synchronous cross-session drain on the publisher.
- 955929a1 made Settings and variable-provider retirement acknowledged before context shutdown. The existing PluginShutdownTimeout keeps the same pending action after timeout and consumes its result on retry.
- This change batches repeated install/download progress notifications using scalar event/group/artifact/version/state keys. Each contiguous batch queues one FutureAccess; repeated occurrences of a key replace its payload and move it to the end. Distinct states, versions and artifacts remain distinct. All other notifications and ordered cleanup/registration operations seal the batch and retain FIFO position. No arbitrary commands are discarded. Destruction removes the active batch; delivery checks the registered session.
- Retry attempts rotate sessions to the end of the pending set and stop the pass on executor rejection. The next pass begins with sessions that have not yet had a turn. The set lock is held only for short bookkeeping operations, never during Vaadin callbacks or executor submission.
- This bounds repeated progress notifications per contiguous batch by the number of distinct keys, not all Vaadin FutureAccess tasks or all possible unique artifact versions. Installed/uninstalled events and mandatory cleanup are intentionally not collapsed. Timeout still means STOP_FAILED with resources retained if cleanup has not completed; no force unload.

## Regression evidence — 2026-12-14

Focused ServiceListenerTest / PluginShutdownTimeoutTest: 42/42, including 5,000 progress publications reduced to one queued task, five distinct state/version/event keys delivered, FIFO barriers, fair rotation under repeated rejection, and timeout/retry of the original actual session cleanup. Earlier regression with 40 real-lock sessions remains green. Full engine reactor: 3,335 tests, 0 failures/errors, 32 skipped, BUILD SUCCESS. Production-profile package succeeded with reused frontend assets. Log /tmp/pacos-161-fair-full.log; focused /tmp/pacos-161-fair-focused.log.

Real browser probe added under e2e-tests and engine test sources (see e2e-tests/README.md). Fresh local Single-mode installation, Java 21, real packaged engine on loopback, actual pinned Database and Proxy JARs from the #148 build (Database SHA-256 5c10e4e2fe2d308bcff2409d617ed78b1e9c4491d4b8e66b2898705ea798f563, Proxy f6d8d29c5b1dee26f6f37471ebc8bed64ab5e6b04c3cf50de8483bb7d07f56fa). Engine SHA-256 da3baecb71930ab66d080840dcf1e3351dc0ebd5f4e510d6f33047cf8ed6501e; core f096eb1dffd9aa14f9c70429a42a330026085ad7a9111d4ed0bcd80a26861d0c.

Each run disconnects 24 Chromium contexts (four with a Database window), opens Database in eight other contexts, minimizes four windows and leaves each launcher search open. The actual configured executor is saturated with test-only latch tasks (10 workers, 20 queued, rejection confirmed). The test releases the saturation after one second in SHUTDOWN. Two stop/restart cycles and a final uninstall verify catalog/archive state, actual window discovery removal, live launcher convergence without reopening, and Proxy survivor operation. All 32 sessions are destroyed at test-host shutdown. The initial test harness failed during its second saturation attempt because idle warm executor workers had not yet dequeued their tasks; the harness now retries until active count and queue capacity actually confirm saturation. This was not a platform failure.

Final exact-build results:

| Runtime | Stop/restart | Uninstall | Live launcher convergence | Session init/destroy log entries |
| --- | --- | --- | --- | --- |
| Isolated (Proxy + Database) | 2/2 | 1/1 | 8/8 per cycle | 32/32 |
| Legacy (default selection) | 2/2 | 1/1 | 8/8 per cycle | 32/32 |

Both runs reported PACKAGED SESSION STRESS SUCCESS and BROWSER SESSION STRESS SUCCESS, and logged all three Database Hikari pool shutdowns. No browser page errors, HTTP 5xx, failed scheduling errors or STOP_FAILED in either final run. Logs /tmp/pacos-161-final.F6ekhI/{isolated,legacy}/{engine,browser}.log. Counts are log entries, not a census of session reachability. No classloader GC assertion is part of this probe.

Outstanding: run the same acceptance on the dedicated VM with the published fixed snapshot, including the accumulated-session fixture and 50–100 contexts in batches within VM capacity. Verify dock, App Center, Plugin Management and plugin-specific Settings on live survivors, mixed runtime modes, session destruction during pending cleanup and longer held session locks. The local browser probe covers launcher and window behavior, not all views or an absolute queue bound. No Sonar gate or deployment was run. Keep #161 open until release QA is complete.
