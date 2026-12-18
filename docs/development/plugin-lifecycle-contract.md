# Plugin UI ownership and lifecycle

A workspace may survive browser refresh while its Vaadin UI is replaced.
A plugin must not assume that the UI present during construction remains its owner.

## UI access

- Resolve the current owner from DesktopWindow rather than retaining the original UI.
- Use executeOnOwnerUi for UI work that may execute immediately under the owner lock.
- Use scheduleOnOwnerUi when work must be deferred.
- Never perform blocking I/O under the session lock.
- Validate operation identity, cancellation and document generation before applying asynchronous results.
- Browser-specific operations (clipboard, download, client-side responses) must not be silently transferred to another browser context.

## Resource ownership

Cancel scheduled tasks, unregister subscriptions and release plugin-owned resources on workspace close.
Detach-scoped subscriptions must be removed on detach and recreated on attach.
Do not confuse temporary detach or minimization with permanent workspace disposal.
Do not manually clear Vaadin internal state trees or dirty-node collections.

## Architecture tests

Plugins should invoke UiOwnershipRules.verify from their architecture tests.
The rule checks UI-typed fields (including generic containers) and direct UI captures
in lambda and bound method-reference bytecode. Explicit field exceptions must identify
the exact declaring class and field and have a documented lifecycle justification.
A dynamic UI supplier can be safe but still match the generic-field rule.

The bytecode check distinguishes a captured UI from a functional-interface parameter.
It does not prove that an object graph is free of UI references, nor does a violation
alone prove a memory leak. Indirect captures, erased types and external dependencies
require review and runtime evidence.

## Regression requirements

Test owner replacement while work is pending, cancellation on close, stale result
rejection and repeated attach/detach. Include refresh of open and minimized windows.
For memory regressions compare reachable UI, workspace and plugin classloader counts
after heartbeat cleanup and garbage collection. Use strong GC-root paths to distinguish
retention from temporary reachability.
