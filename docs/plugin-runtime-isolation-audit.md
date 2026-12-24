# Plugin runtime isolation

The current packaging and class ownership decision is [ADR-180](adr-180-unified-plugin-packaging.md). This document records runtime boundaries and retention constraints.

- `PluginRuntime` owns shutdown and resource release. Typed extension discovery exposes shared contracts, not private Spring contexts. `PluginDataLoader` coordinates
  activation-owned resources and admission.
- Window creation and synchronous HTTP dispatch execute in the owning runtime. Shutdown closes admission and waits for active operations and session-owned extension cleanup before
  retiring the context and classloader. See [pre-unload protocol](plugin-pre-unload.md).
- Activation identities distinguish restarts of the same artifact. Host permission metadata is copied into neutral records. Automation uses the shared `org.pacos.base.automation`
  SPI rather than the retired Camunda API.
- Private Spring contexts avoid shared Spring Data and Flyway cache retention. Partial isolation of Spring Data JPA with shared Spring AOP has failed with `CrudMethodMetadata`
  visibility errors; the supported boundary is the full catalogued private Spring stack.
- Platform JSON serialization uses a qualified mapper with an independent TypeFactory and neutral data. Plugin model mappers belong to the activation or model class. Deprecated
  `ObjectMapperUtils.getMapper()` returns a fresh mapper, not a global singleton.
- Vaadin metadata and UI retention patches are documented in [engine/VAADIN-PATCHES.md](../engine/VAADIN-PATCHES.md). JVM infrastructure initialization and Netty JFR safeguards are
  documented in [engine/README.md](../engine/README.md).
- Heap analysis distinguishes strong GC roots from soft caches. Delayed collection under default JVM policy is not by itself proof of a leak. `-XX:SoftRefLRUPolicyMSPerMB=0` is
  diagnostic only; production GC policy is unchanged.

For release verification, see [dependency upgrade procedure](dependency-upgrade.md) and [E2E tests](../e2e-tests/README.md).
