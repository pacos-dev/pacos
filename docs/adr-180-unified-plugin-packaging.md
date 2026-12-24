# ADR-180: Unified plugin packaging and class ownership

**Status:** Implemented for PacOS 3.9; release validation required.

**Issue:** [#180](https://github.com/pacos-dev/pacos/issues/180)

## Context

Plugins must support independent dependency versions and lifecycle management without duplicating platform libraries or breaking shared API type identity. Shaded archives and
plugin-specific classloading exceptions make dependency ownership and resource cleanup difficult to verify.

## Decision

Isolated V2 is the default packaging format from PacOS 3.9. Artifact ownership and class definition ownership are separate concerns.

| Category            | Artifact supplied by | Classes defined by | Examples                                                                                            |
|---------------------|----------------------|--------------------|-----------------------------------------------------------------------------------------------------|
| `PLATFORM_SHARED`   | Platform             | Platform           | PacOS contracts, Vaadin runtime, VariableField, Jakarta APIs, Hibernate, SLF4J, Jackson 3 contracts |
| `PLATFORM_ISOLATED` | Platform             | Plugin             | Spring Framework, Boot and Data, Flyway, HikariCP, HSQLDB and their catalogued dependencies         |
| `PLUGIN_PRIVATE`    | Plugin               | Plugin             | Plugin code and additional runtime libraries                                                        |

Each plugin has its own Spring context, private class definitions, resources and lifecycle. Platform-provided isolated JARs are reused as byte sources, not as shared class
definitions. `IsolatedSpringRuntime` remains privately defined from the platform code source.

## Packaging and dependency ownership

- `pacos-plugin-parent` invokes `pacos-plugin-packaging` against the resolved Maven dependency graph. Both platform categories are excluded from the plugin bundle, including
  transitive dependencies.
- A plugin is distributed as a single JAR containing its code, resources and original private dependency JARs under `META-INF/pacos/lib/`. Shading is not required.
- `META-INF/pacos/plugin-classpath.json` contains the format version and private library coordinates, paths and SHA-256 hashes. Runtime classifiers are supported; original JAR
  bytes, signatures, service descriptors and multi-release entries are preserved.
- Private dependencies use `compile` or `runtime` scope. Unknown explicit `provided` dependencies are rejected; catalogued development-only dependencies are excluded from
  packaging.
- The shared catalog and generated isolated GA/GAV catalogs reside in `pacos-config`. No additional runtime Maven module is introduced.
- The isolated catalog is generated from the resolved Maven graph using the source PacOS BOM. Spring Boot BOM owns managed versions; PacOS BOM supplements it. Exact version
  validation applies to platform-isolated artifacts; incompatible versions must not silently pass.
- Engine verification checks the generated catalog against `BOOT-INF/lib`. Runtime source resolution uses the trusted host distribution or IDE classpath; missing `pom.properties`
  alone is not an error.

## Classloading and lifecycle

- Class ownership is determined from artifact indexes, not plugin names or package-prefix exceptions. Shared contracts retain parent identity; isolated and private classes are
  defined by the plugin loader.
- Structural and ownership validation precede activation. Invalid descriptors, hashes, unsafe paths, duplicate effective classes and bundled shared classes are rejected.
  Multi-release archives are evaluated for Java 21.
- Resource lookup and service discovery respect ownership. TCCL is scoped to plugin execution and restored after use.
- Host-owned isolated JARs are extracted once when necessary and retained until all dependent plugin loaders are closed. Plugin-owned files and indexes belong to individual
  activations.
- Shutdown and failed activation must release contexts, registrations, JDBC drivers, streams, executors, temporary files and plugin references. Host caches must not retain retired
  plugin loaders through strong references.

## Compatibility and release gates

Legacy and Isolated V1 remain supported in 3.9, with removal planned for 4.0. An invalid or unsupported V2 descriptor must never fall back to an older format. Published 3.8
artifacts are not repackaged.

Release validation requires packaging fixtures, engine distribution checks, binary compatibility checks, database migration tests and real-plugin lifecycle regression, including
concurrent activation, reinstall and session expiry. GC analysis must distinguish strong retention from soft caches; diagnostic GC settings are not production defaults.

Dependency upgrades and ABI exceptions are governed by the [mandatory dependency upgrade procedure](dependency-upgrade.md).

## Consequences

Plugins ship fewer duplicate libraries while retaining private framework state and dependency isolation. The platform controls the versions of its runtime libraries and must verify
compatibility when upgrading them. Plugin authors remain responsible for releasing plugin-owned resources.
