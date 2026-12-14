# Engine-independent automation SPI

The public plugin SPI is located in `org.pacos.base.automation` in pacos-base. It is intentionally independent of the automation engine. The original `org.pacos.base.camunda` SPI is retained with its original signatures, deprecated since 3.8.0 and scheduled for removal in 4.0. It is not an alias or parent of the new SPI. PacOS 3.8 discovers only the new SPI in both runtime modes; old automation implementations are not registered or invoked.

## Contract

- ExecutableBlock, BlockMetadata, BlockFormHandler and ResultVariable describe plugin-owned blocks and configuration. Use stable, globally unique blockType() values; preserve existing delegate-name values when migrating existing block implementations. beanClass() replaces the former spelling beanClas().
- BlockExecutionContext identifies the execution instance, activity execution and individual attempt. Retries must receive a fresh attempt ID. The context-independent execute overload is preserved as the default delegation target.
- BlockCancellationResult describes a cancellation request, never termination. Both execute and cancel must return before the engine releases the plugin lease or performs terminal cleanup.
- ProcessVariableManager accepts portable result values and registers external resources before creation for compensation on a failed or discarded attempt. An unsupported registration must fail before resource creation.
- AutomationExecutionListener releases resources by execution identity and compensates individually registered resources. Callbacks are idempotent and thread-safe; cleanup failures must be surfaced.
- PacosBoundaryError signals a business error by code independently of the scenario engine.

## Activation lifecycle

- AutomationExtensions is an immutable snapshot of the executable blocks and cleanup callbacks owned by one plugin activation.
- AutomationPluginListener receives initialization, dependency shutdown preparation and removal notifications keyed by activation UUID, without exposing Spring contexts.
- Dependency shutdown preparation may veto unload until execution leases, callbacks and forms are drained. Repeated preparation/removal must be safe.
- BlockFormHandler decodes configuration with a mapper owned by the model class, not the global host mapper.

## Migration for 3.8

The old Camunda package is retained for source and binary linkage compatibility only. There is no adapter or dual registration. Migrate imports to org.pacos.base.automation, rename camundaDelegateName() to blockType() without changing returned identifiers, and beanClas() to beanClass(). Migrate automation lifecycle listeners and extension snapshots to the new package as well. Existing scenario identifiers and JSON schemas do not need to change.

Plugins must be rebuilt against the 3.8 API to expose blocks or receive automation lifecycle/cleanup callbacks. The old package is scheduled for deletion in 4.0. The native engine remains responsible for discovery, admission, leases, variable validation and publication, retry, cancellation, compensation and cleanup.
