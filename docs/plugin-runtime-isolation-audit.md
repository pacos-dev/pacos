# Plugin runtime isolation — initial audit and PoC (#147, #148, #149)

Status: preliminary static audit; production design not approved. Platform baseline 9319855e3e9b4902453ccb52446a36c756b409c7. The plugin POMs and source files below were inspected on the indicated branches on 2026-12-13; branch references are not immutable commit pins. No Maven build, effective dependency tree, runtime profiling or GC result is claimed here.

## Confirmed host boundaries

- PluginJar creates a standard parent-first URLClassLoader, using the platform loader as parent. Close releases archive resources, not GC roots.
- PluginRuntimeFactory creates AnnotationConfigApplicationContext, assigns plugin loader and exposes the entire core context as parent. It explicitly binds CredentialService, WorkbenchStateStore and TabSheetStateStore adapters when available. REST handler mapping is local but handler adapter can be inherited.
- PluginResource passes ApplicationContext to PluginListener and PluginDependencyShutdownPreparation consumers (including other plugins). Direct context exposure is a separate boundary from package/class identity. It requires a compatibility plan and neutral extension contracts, not merely removing setParent().
- PluginDataLoader owns window/settings/variable providers, request handlers and shutdown preparation. PluginLifecycle retains partially unloaded or failed-start contexts for retry intentionally. Do not remove those references until cleanup has succeeded.
- Plugin parent 3.7.0 supplies pacos-core/config/base/common/theme, Vaadin, Spring Data JPA/JDBC, Flyway, HSQLDB and other libraries as provided. Host-first loading means bundling another copy alone does not isolate a library.

## Initial ecosystem inventory

| Plugin/repository | Source scope | Observed findings / candidate audit focus |
| --- | --- | --- |
| [ApiNity](https://github.com/pacos-dev/apinity) | main | Parent 3.7.0; Reactor Netty, Reactor, Swagger parser; ApinityFlywayConfiguration passes plugin loader to Flyway. HTTP resources and parser/cache closure. |
| [Database](https://github.com/pacos-dev/database) | main | Parent 3.7.0; database async/query components and FlywayDatabaseConfiguration passes plugin loader. Explicit Java migrations in LegacyDatabaseUpgrade: SQL-only extraction is NOT a general migration solution. JDBC driver loading, connection ownership, optimistic locks and migration compatibility. |
| [Mock Server](https://github.com/pacos-dev/mock-server) | main | Parent 3.7.0; WireMock standalone, XMLBeans, Jackson; MockServerFlywayConfiguration passes plugin loader. HTTP listeners, async config, script callbacks and automation extensions. |
| [Explorer](https://github.com/pacos-dev/plugin-explorer) | main | Parent 3.7.0; ExplorerFlywayConfiguration passes plugin loader; FileTaskExecutor and file operations. |
| [Glogg/JLog](https://github.com/pacos-dev/plugin-glogg) | main | glogg module parent 3.7.0 and file-viewer-core dependency; GloggFlywayConfiguration passes plugin loader. Audit fileviewer module, file readers and view lifecycle. |
| [Skeleton](https://github.com/pacos-dev/skeleton) | main | Reference plugin parent 3.7.0; FlywaySkeletonConfiguration explicitly passes its own loader for dynamic classpath. Candidate reference migration and compatibility fixture. |
| [Proxy](https://github.com/pacos-dev/plugin-proxy/tree/feature/proxy-poc) | feature/proxy-poc | Parent 3.7.0; observed Flyway/Spring Data GC roots per owner, command queue, socket and statistics lifecycle; actual built artifact required. |
| [Automata](https://github.com/pacos-dev/automata/tree/feature/native-automation-engine) | main and feature/native-automation-engine | Main POM still declares Camunda; native branch POM has H2 and ApiNity/Database/Mock Server contracts in test scope. Must audit real plugin extension discovery and running diagram dependency teardown on active branch. |
| [Kafka provider](https://github.com/radekpakula/pacos-kafka-plugin) | main | Standalone parent/BOM configuration; host-provided JPA/JDBC/Flyway/core, kafka-clients bundled candidate. Verify support/catalog and consumer/producer lifetimes. |
| [Legacy plugin modules](https://github.com/pacos-dev/plugins) | main | Parent 3.4.1; database, explorer, glogg, mockserver, apinity, automata, kafka, plugin-proxy modules. Inventory active vs superseded artifacts; legacy Kafka POM also includes spring-kafka/streams/actuator. |

Six directly read Flyway configuration classes (ApiNity, Database, Mock Server, Explorer, Glogg, Skeleton) explicitly provide a plugin classloader. This demonstrates exposure to the same pattern, **not** a confirmed leak in each plugin. ApiNity and Skeleton currently catch migration failures; preserve/assess failure policy separately. Database explicitly registers Java migrations, so migrating only SQL scripts to temporary host-owned locations would be incomplete there.

## Next mandatory audit deliverables

For every supported artifact and active feature branch, pin commit and artifact SHA-256; inspect complete source and effective dependency tree, packaged class/resource inventory, service descriptors, direct core imports and indirect bean lookups, API signatures, UI/REST registries, cross-plugin type references, static cache ownership, tasks/threads/TCCL, database and native/network resources. Run four successful unload cycles in a live host; record residual GC roots, compatibility of concurrent plugins, active views and failure/retry cases. Reconcile catalog with repo inventory. Do not interpret absence of code-search hits as absence of use. This document does not complete #148.

## PoC sequence

1. Reproduce in existing E2E module using actual Proxy JAR (commit 4bc6459). Run alone to get isolated working directory/database:
   ```bash
   mvn -f e2e-tests/pom.xml test -Dpacos.e2e.skip=false \
     -Dtest=InstallerContextE2ETest#whenProxyIsInstalledAndUninstalledFourTimesThenAllClassLoadersBecomeCollectible \
     -Dpacos.e2e.proxyJar=/absolute/path/to/proxy-0.1.0-SNAPSHOT.jar \
     -Dpacos.e2e.hostRevision=<host-commit> -Dpacos.e2e.proxyRevision=<proxy-commit>
   ```
   Use the engine/core artifacts built from the intended host revision, not an unrelated published engine with the same version. The current E2E POM pins engine 25.3.7. Record JVM flags and use a test-only installation; keep any heap dump private. Ordinary builds skip E2E; existing Jenkins nonblocking profile is not a release gate for this issue.
2. Test-only selective classloader fixture demonstrates separate class identity/static state and a shared JDK contract using a generated JAR. Not production wiring, not a Flyway/Spring Data or GC proof. Parent-first for unselected packages, local-only for chosen fixture prefix. Resource/service delegation, dependency closure and parallel loading are still open.
3. Build real minimal JPA and Flyway fixtures and verify actual class ownership and unload against a live host; only then evaluate production opt-in loader/packaging. Keep existing Proxy persistence during comparison. Classloader boundaries must include resource loading and service descriptors, not just class lookup. No global child-first switch, no reflective clearing of shared library caches.
4. Evaluate independent plugin Spring contexts with explicit host service bindings and typed events/extension handles in place of arbitrary parent lookups and raw context exchange. Vaadin and required Spring API types must retain identity; private persistence stack can be tested only after its transitive type boundaries are understood.

## Execution and resource ownership (separate #149)

Prefer an owned runtime scope per plugin activation (plugin ID + generation), not a single dedicated thread for all plugin work. Host-managed bounded executors/schedulers are an option for admitted background jobs, with named tasks, bounded queues, rejection, scoped TCCL/context restoration, cancellation/drain and explicit release. Vaadin callbacks still execute under the owning UI/session lock; REST handlers run on request threads. Integrate with existing shutdown veto and dependent plugin cleanup. Do not interrupt arbitrary threads or mark failed cleanup successful.

Collect host-owned neutral snapshots: admitted/active/queued/rejected work, latency and resource registrations, sockets/connections/executor ownership, failure counts. Platform-thread CPU can be measured where supported; virtual threads and shared pools complicate attribution. Allocation/JFR sampling and classloader retained-size diagnostics are estimates, not per-plugin live heap quotas. Explicit resource budgets can be enforced only for resources acquired through managed contracts. Shared JVM threads/classloaders do not provide hard CPU/RAM limits or a security sandbox; isolated worker processes/cgroups are a separate option for hard quotas or untrusted code and require an RPC/UI boundary.

Decision gates: successful production reproduction and comparable evidence; full plugin audit; no broken public contracts, data migrations or UI; four old loaders collected within a bounded diagnostic observation; exact artifact CI/quality evidence. No release or merge without owner review.
