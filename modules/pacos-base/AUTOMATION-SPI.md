# Engine-independent automation SPI

The public plugin SPI is located in `org.pacos.base.automation` in pacos-base. It is intentionally independent of the automation engine. The original `org.pacos.base.camunda` SPI remains unchanged and is not an alias or parent of the new SPI.

## Contract

- ExecutableBlock, BlockMetadata, BlockFormHandler and ResultVariable describe plugin-owned blocks and configuration. Use stable, globally unique blockType() values; preserve existing delegate-name values when migrating existing block implementations. beanClass() replaces the former spelling beanClas().
- BlockExecutionContext identifies the execution instance, activity execution and individual attempt. Retries must receive a fresh attempt ID. The context-independent execute overload is preserved as the default delegation target.
- BlockCancellationResult describes a cancellation request, never termination. Both execute and cancel must return before the engine releases the plugin lease or performs terminal cleanup.
- ProcessVariableManager accepts portable result values and registers external resources before creation for compensation on a failed or discarded attempt. An unsupported registration must fail before resource creation.
- AutomationExecutionListener releases resources by execution identity and compensates individually registered resources. Callbacks are idempotent and thread-safe; cleanup failures must be surfaced.
- PacosBoundaryError signals a business error by code independently of the scenario engine.

## Scope of this change

The new SPI is additive. There is no adapter, dual discovery, runtime registration, dependency or version change, persistence migration or plugin migration. Existing plugins still compile against and use the original SPI. No existing scenario IDs or block type values change. The native engine remains responsible for discovery, admission, leases, variable validation and publication, retry, cancellation, compensation and cleanup.

A separate migration must coordinate the native engine and extension plugins, preserve registered block type values, verify classloader identity and plugin pre-unload behavior, and run cross-plugin contract tests before retiring the old SPI. Do not register both SPI versions for the same block type without an explicit collision policy.
