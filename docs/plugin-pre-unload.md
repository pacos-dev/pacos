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

## State machine

- Close window/discovery admission and drain managed windows. A window-only
  failure before resource preparation may restore the previous state.
- Prepare dependent consumers, then target-owned resources. Any failure
  retains the context and catalog, keeps admission closed and sets STOP_FAILED.
  Retry all preparation hooks after a failed preparation; no rollback to ON.
- After preparation succeeds, track teardown progress: extension unregister,
  removal from public discovery, context close, classloader close, API
  documentation removal. A failure retains the teardown cursor and runtime
  reference; retry the failed phase without executing successful phases again.
  Request-handler registrations that were removed successfully are not retried.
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
- New REST/settings discovery is hidden once window admission closes. Already
  acquired framework objects and in-flight REST/variable/UI calls are not
  automatically drained by filtering discovery; consumers must coordinate
  their lifetimes. Automata must adopt the dependency SPI for delegated calls
  and foreign forms, and Mock Server must adopt the owned-resource SPI.
- Direct catalog/file service methods have inactive-state guards but do not
  constitute an artifact reservation on their own. Production update and
  uninstall use the scoped worker; audit remaining upload/download staging and
  direct catalog callers before claiming all archive mutations are serialized.
  Database and filesystem operations are not one atomic transaction.
- Platform context close is best-effort; it cannot veto JVM termination.
  Keep destruction callbacks as fallback.
- Real Mock Server HTTP/HTTPS start, failed stop, retry, uninstall, reinstall
  and port reuse remain mandatory cross-repository acceptance tests.
  Maven/CI results must be recorded before merging.

Tests cover local-only hook discovery, partial failures, retained contexts,
retry phase ordering, real TCP port ownership, name/version exclusion,
dependency veto, and lifecycle worker operation ordering. No test result is
implied by the presence of these tests.
