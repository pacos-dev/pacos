# Plugin pre-unload protocol (#131)

## Scope and guarantees

PacOS owns lifecycle coordination; plugin implementations own verification of
their external resources. PluginShutdownPreparation (pacos-base) is optional,
local to the plugin context, synchronous, retryable and idempotent. A separate
PluginDependencyShutdownPreparation lets a dependent plugin or core subsystem
veto the target unload while it still owns foreign extensions. Neither SPI
changes the best-effort PluginListener notification contract. Existing plugins
without hooks continue through ordinary shutdown; their @PreDestroy errors
cannot be made observable by this protocol.

The wait for each teardown phase is bounded by the JVM system property
`pacos.plugin.shutdown-timeout-ms` (30 seconds by default). Dependency and
owned-resource preparation form one timed phase, including bean discovery.
Managed window shutdown is the first timed phase. The shutdown worker waits
for actual session cleanup acknowledgements; Vaadin tasks are not cancelled
on coordinator timeout and may finish later.
The timeout does not interrupt or cancel the action. Its future is retained
by the runtime's teardown cursor; later stop/uninstall calls wait for that
same action and consume its actual result. Late success advances the cursor,
late failure is reported and permits another attempt. The runtime remains
`STOP_FAILED` until the coordinator observes successful teardown. At most
eight shutdown workers run concurrently; saturation fails closed instead of
queuing additional work. This bounds waiting per phase, not total shutdown
duration. A permanently stuck action requires operator intervention.

## State machine

- Retain the teardown cursor, close window/discovery admission and drain
  managed windows. Timeout or failure retains STOP_FAILED and never reopens
  admission. Retry waits for the same unfinished window cleanup, or retries
  a completed failure. Resource preparation begins only after window cleanup
  succeeds.
- Prepare dependent consumers, then target-owned resources. Any failure
  retains the context and catalog, keeps admission closed and sets STOP_FAILED.
  Retry preparation only after the previous attempt actually finishes with a
  failure. Window admission remains closed; already drained windows are not
  drained again. No rollback to ON.
- After preparation succeeds, track teardown progress: extension unregister,
  removal from public discovery, context close, classloader close, API
  documentation removal. A failure retains the teardown cursor and runtime
  reference; retry the failed phase without executing successful phases again.
  Request-handler registrations that were removed successfully are not retried.
  Timeout or waiter interruption does not discard the pending phase result.
- Only a fully successful runtime stop publishes OFF and PLUGIN_UNINSTALLED.
  Uninstall deletes the exact version's persisted catalog/archive under the
  same artifact operation, then removes its in-memory catalog entry.
- Full replacement operations execute on the lifecycle worker under an artifact
  reservation (groupId + artifactId), with synchronous scoped runtime methods.
  Do not enqueue and join another task on the same executor. Re-read installed
  versions under the reservation, retain old artifacts for rollback, and never
  restart an old runtime while replacement cleanup is incomplete.

A successfully refreshed but unregistered context has separate retained teardown
progress. Spring refresh failure itself is different: Spring may already destroy
beans and make the context inaccessible. Resource owners must avoid external
side effects before successful initialization or provide reliable fallback
cleanup in their own initialization error paths.

## Boundaries and verification

- The platform hooks are contracts, not a way to forcibly stop arbitrary
  threads or prove that a legacy plugin has released external resources.
  Implementations must close their own resource admission, drain and verify.
- New REST/settings discovery is hidden once window admission closes. Existing
  REST request dispatch is unchanged. VariableProvider removal remains queued
  under the Vaadin session lock, but now includes all retained UI owners,
  including invisible and detached desktops. It removes providers directly
  from their server-side managers, does not call UI.access or push a detached
  or invisible UI, and isolates provider failures. A UI owned by another
  session is not mutated under the wrong lock. The protocol is intended to retain resources that
  cannot be released, not to guarantee that every transient invocation succeeds
  during unload. It does not assert immediate garbage collection of all references.
- Automata can adopt the dependency SPI for delegated work; Mock Server must adopt
  the owned-resource SPI to verify external listener termination.
- Catalog/file service methods retain inactive-state guards. Production update
  and uninstall use the scoped worker. Upload/download staging and filesystem/DB
  atomicity are outside this issue's agreed scope.
- Platform context close is best-effort; it cannot veto JVM termination.
  Keep destruction callbacks as fallback.
- Real Mock Server HTTP/HTTPS start, failed stop, retry, uninstall, reinstall
  and port reuse remain mandatory cross-repository acceptance tests.
  Maven/CI results must be recorded before merging.

Tests cover local-only hook discovery, partial failures, retained contexts,
retry phase ordering, real TCP port ownership, name/version exclusion,
dependency veto, and lifecycle worker operation ordering. No test result is
implied by the presence of these tests.
