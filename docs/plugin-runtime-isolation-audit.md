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

## Audit checkpoint — pinned source revisions, 2026-12-13

| Repository | Revision for this audit |
| --- | --- |
| [ApiNity](https://github.com/pacos-dev/apinity/tree/33f99c04b0447747ea239c31a33927128a430b95) | 33f99c04b0447747ea239c31a33927128a430b95 |
| [Database](https://github.com/pacos-dev/database/tree/0c3ed8d4e12ec39510ee956db8f6a25cdb531240) | 0c3ed8d4e12ec39510ee956db8f6a25cdb531240 |
| [Mock Server](https://github.com/pacos-dev/mock-server/tree/cf0c55ec73efd261d4c57c450e5b125d3aa886c0) | cf0c55ec73efd261d4c57c450e5b125d3aa886c0 |
| [Explorer](https://github.com/pacos-dev/plugin-explorer/tree/6cab960f83e92e01b5c5d11b5940bc25f8bf0e43) | 6cab960f83e92e01b5c5d11b5940bc25f8bf0e43 |
| [Glogg/JLog](https://github.com/pacos-dev/plugin-glogg/tree/b7bf1fe5202f30796574c14c978705063f257aee) | b7bf1fe5202f30796574c14c978705063f257aee |
| [Skeleton](https://github.com/pacos-dev/skeleton/tree/8bba55cf5d4b6cf9a333335874d75d3d8d8127bb) | 8bba55cf5d4b6cf9a333335874d75d3d8d8127bb |
| [Automata native engine](https://github.com/pacos-dev/automata/tree/5ce6d6c5978851379b49d8a7cc8f96ebd2398f0a) | 5ce6d6c5978851379b49d8a7cc8f96ebd2398f0a |
| [Proxy development](https://github.com/pacos-dev/plugin-proxy/tree/112e12fbbdcad226bbf98664f1054b4de27663fb) | 112e12fbbdcad226bbf98664f1054b4de27663fb |
| [Kafka provider](https://github.com/radekpakula/pacos-kafka-plugin/tree/38d9cac0ccc6ec4533704a5d079608200a7eb723) | 38d9cac0ccc6ec4533704a5d079608200a7eb723 |
| [Legacy plugin modules](https://github.com/pacos-dev/plugins/tree/016262df4ae9f22c760e0acd83a5c340bfc2b550) | 016262df4ae9f22c760e0acd83a5c340bfc2b550 |

Read the persistence configuration at the pinned revisions for ApiNity, Database, Mock Server, Explorer, Glogg, Skeleton, Automata and Proxy. All eight declare dedicated Hikari data sources, JPA repository scan, entity manager factory and transaction manager, and a dependency ordering on Flyway. Automata native engine and Kafka provider also explicitly pass the plugin loader to Flyway, as does Proxy. Nine current/reference/development plugins thus have the same exposure pattern. Actual GC retention is confirmed only for Proxy by the owner.

Isolation must preserve separate data source and transaction identity, migration failure policy and optimistic versions. Do not select JdbcTemplate as mandatory migration. Host-provided Spring Data Commons/JPA can be tested independently from Hibernate/Jakarta persistence/shared Spring ORM; whether that split is sufficient must be measured, not inferred.

### Cross-plugin contract blocker

[Automata PluginListener](https://github.com/pacos-dev/automata/blob/5ce6d6c5978851379b49d8a7cc8f96ebd2398f0a/src/main/java/org/pacos/plugin/automata/config/listener/PluginListener.java) uses an IdentityHashMap keyed by foreign ApplicationContext, obtains ExecutableBlock beans, and coordinates native admission, form closing and cleanup registration. It implements both existing [PluginListener](https://github.com/pacos-dev/pacos/blob/9319855e3e9b4902453ccb52446a36c756b409c7/modules/pacos-base/src/main/java/org/pacos/base/listener/PluginListener.java) and [PluginDependencyShutdownPreparation](https://github.com/pacos-dev/pacos/blob/9319855e3e9b4902453ccb52446a36c756b409c7/modules/pacos-base/src/main/java/org/pacos/base/listener/PluginDependencyShutdownPreparation.java), which explicitly expose foreign Spring contexts. Removing the parent relationship alone does not close this boundary.

Candidate evolution: platform-owned activation identity and typed extension registration handles with deterministic discovery/unregistration and synchronous, retryable pre-unload preparation. Keep ExecutableBlock behavior, block identifiers, dependency admission, form lifetime and cleanup intact. Do not expose a generic unrestricted bean lookup as the new contract; design only after consumers are inventoried. Existing SPI remains during compatibility stage.

### Library experiments

The test-only loader now delegates private class resources and service descriptors locally; resources outside selected prefixes retain default delegation. A generated fixture JAR contains SQL migration, Java migration, Spring Data type information/projection and a minimal JPA repository fixture. Tests use actual dependency jars already resolved on the core test classpath. Flyway keeps shared JDBC DataSource; Spring Data uses shared Spring core/ORM, JPA API and Hibernate in this first experiment. Independent Spring context with explicit DataSource registration exercises repository projection and stale optimistic update rejection. This is not a full PacOS plugin deployment.

Run functional experiments only:
```bash
mvn -pl modules/pacos-core -am test \
  -Dtest=PersistenceIsolationExperimentTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.persistenceIsolation=true
```

Add `-Dpacos.test.persistenceIsolation.gc=true -DreuseForks=false` for diagnostic four-cycle comparisons between host-shared and selectively private libraries. Inspect the reported counts. Baseline retention is measured, not asserted for all library versions; private retention fails the experiment, requiring fresh root analysis. The probes must be executed in an isolated test fork; do not make explicit GC part of production shutdown. The normal deterministic loader tests remain enabled.

Status: source implemented, Maven/actual dependency execution not performed. No empirical conclusion yet about Flyway, Spring Data Commons/JPA or Hibernate isolation. PR #150 remains draft and production behavior unchanged.

### Owner local experiment — 2026-12-13

The owner ran PersistenceIsolationExperimentTest with both opt-in properties and reuseForks=false. The supplied console excerpt shows successful SQL/Java migrations and repeated no-op migration, and Spring Data Commons model/projection activity. Hibernate initializes the persistence unit using SelectivePluginClassLoader. Two JPA refresh attempts fail with:

    org.springframework.data.jpa.repository.support.CrudMethodMetadata referenced from a method is not visible from class loader: 'app'

The excerpt ends before Surefire's final summary and the sharedRetained/privateRetained counts; no GC outcome can be claimed. The exact local commit was not included. Log classpath identifies Spring Data JPA/Commons 4.1.1, Spring AOP 7.0.11, Spring Core 7.0.9, Hibernate 7.4.5.Final and Flyway 13.8.1.

Source investigation:
- [JpaRepositoryFactory 4.1.1](https://github.com/spring-projects/spring-data-jpa/blob/4.1.1/spring-data-jpa/src/main/java/org/springframework/data/jpa/repository/support/JpaRepositoryFactory.java): constructor obtains CRUD method metadata proxy before setBeanClassLoader.
- [CrudMethodMetadataPostProcessor 4.1.1](https://github.com/spring-projects/spring-data-jpa/blob/4.1.1/spring-data-jpa/src/main/java/org/springframework/data/jpa/repository/support/CrudMethodMetadataPostProcessor.java): nullable loader passed into ProxyFactory.getProxy.
- [JdkDynamicAopProxy 7.0.11](https://github.com/spring-projects/spring-framework/blob/v7.0.11/spring-aop/src/main/java/org/springframework/aop/framework/JdkDynamicAopProxy.java): null loader selects the loader that owns Spring AOP.
- [RepositoryFactoryBeanSupport 4.1.1](https://github.com/spring-projects/spring-data-commons/blob/4.1.1/src/main/java/org/springframework/data/repository/core/support/RepositoryFactoryBeanSupport.java): createRepositoryFactory precedes factory.setBeanClassLoader.

This explains the observed identity mismatch; a TCCL adjustment alone cannot alter the explicit null-to-AOP-loader fallback. The original selective Spring Data JPA tests remain available as negative evidence. Do not patch upstream internals or introduce production reflective cache manipulation.

Next experiment: private Spring Framework context, beans/core/AOP/expression/transaction/JDBC/ORM and Spring Data Commons/JPA; local Spring resources; shared Hibernate, Jakarta Persistence, JDK DataSource and Runnable contracts. The context is created inside the private fixture, with no host Spring parent. This tests a broader boundary, not a proposal to duplicate Vaadin or a proof that the full PacOS contract can use private Spring types. No production changes. Execute independently:

```bash
mvn -pl modules/pacos-core -am test \
  '-Dtest=PersistenceIsolationExperimentTest#whenLoadPrivateSpringStackThenRepositoryProjectionAndOptimisticLockingWork+whenRepeatPrivateSpringStackCyclesThenClassLoadersBecomeCollectible' \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.persistenceIsolation=true \
  -Dpacos.test.persistenceIsolation.gc=true -DreuseForks=false
```

If functional initialization fails, inspect the first exception before changing isolation packages. If it succeeds but retains loaders, capture fresh GC roots. Separately extract complete previous Surefire report including per-test GC entries; do not infer them from migration logs. This experiment source is not executed in the agent environment.

### Owner local private Spring stack result — 2026-12-13

Surefire TXT/XML: 2 tests, 1 failure, 0 errors, 0 skipped, 35.06 s, JDK 21. Functional private Spring stack JPA test passed, including repository projection, read/write and optimistic locking. Four-cycle comparison completed all eight JPA contexts, but one of four private loaders remained after the bounded GC observation (assertion expected 0, actual 1). Three private loaders were collected. The XML does not include sharedRetained/privateRetained reporter entries; shared baseline count and retained cycle identity are unknown. No heap root was provided, so the remaining root is not attributed to Hibernate, JVM, Spring or other dependencies. Local source revision was not embedded in the report.

Next: capture strong GC root paths before expanding the isolation policy. The comparison test now names each JPA loader by activation/cycle, reports both counts and retained cycle indices in stdout and assertion failure, and optionally writes a live heap dump on failure. A private-only test can be run in a separate Maven invocation to detect interaction with the shared baseline. Use an explicit output directory outside the repository; heap files may contain sensitive data. Never commit or attach a full heap to GitHub. Do not clear caches or relax the zero-retained criterion.

```bash
mvn -pl modules/pacos-core -am test \
  '-Dtest=PersistenceIsolationExperimentTest#whenRepeatPrivateSpringStackCyclesThenClassLoadersBecomeCollectible' \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.persistenceIsolation=true \
  -Dpacos.test.persistenceIsolation.gc=true -DreuseForks=false \
  -Dpacos.test.persistenceIsolation.heapDirectory=/tmp/pacos-isolation-heap
```

In a separate invocation, use method `whenRepeatPrivateSpringStackAloneThenClassLoadersBecomeCollectible`. In MAT, locate SelectivePluginClassLoader instances by name (private-spring-1 through private-spring-4, or private-spring-alone-1 through private-spring-alone-4). Inspect Path to GC Roots excluding weak/soft/phantom references; also inspect soft reference paths separately if no strong path is shown. The live heap dump triggers additional collection, so a loader still present in the assertion could disappear by dump time. Report that case explicitly; do not conclude a permanent leak from a single bounded observation.

Production loader, dependency packaging and public SPI remain unchanged. No claim of full framework isolation or all-plugin compatibility.

### Local heap evidence and controlled soft-reference experiment — 2026-12-13

Executed on macOS, Microsoft OpenJDK 21.0.9, source revision `f90ba715`. The comparison and private-only JPA runs using the default JVM policy reproduced the same last-cycle retention. Local HPROF analysis (reverse object-reference traversal, including class-loader edges) identified these paths:

- Host-owned `org.springframework.data.core.ClassTypeInformation.resolvableTypeCache` and `TypeDiscoverer.CACHE` retain plugin entity classes and thereby all four shared-JPA activation classloaders.
- Host-owned Flyway `LogFactory.configuration -> ClassicConfiguration.classLoader` retains the last shared Flyway activation.
- In both the mixed JPA and private-only JPA heap dumps, the retained private fourth loader has a path from bootstrap `java.lang.runtime.ObjectMethods.OBJECT_EQ -> DirectMethodHandle.asTypeSoftCache -> SoftReference.referent -> DirectMethodHandle.type -> MethodType.ptypes[0] -> AbstractAutoProxyCreator$ComposedCacheKey.class -> plugin classloader`. No strong root path was found by the local parser for that private JPA loader. This is diagnostic evidence, not an exhaustive proof of all VM roots.

Controlled comparison (number of classloaders retained out of four):

| Experiment | Shared, default | Private, default | Shared, soft policy 0 | Private, soft policy 0 |
| --- | ---: | ---: | ---: | ---: |
| Spring Framework + Data JPA | 4/4 | 1/4 (cycle 4) | 4/4 | 0/4 |
| Private Spring stack alone | n/a | 1/4 (cycle 4) | n/a | 0/4 |
| Flyway SQL + Java migrations | 1/4 (cycle 4) | 0/4 | 1/4 (cycle 4) | 0/4 |
| Spring Data Commons type/projection | 4/4 | 4/4 | 4/4 | 0/4 |

Default-policy run: 4 tests, 3 diagnostic assertion failures, no execution errors, 96.02 s. Controlled soft-policy run: **4 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**, 5.812 s for the tests. The first attempted `-DargLine` override did not reach Surefire's JVM (jcmd confirmed default 1000). The corrected run inherited `JDK_JAVA_OPTIONS` in the test JVM, with the launcher explicitly logging the flag.

Reproduction from the repository root (diagnostic-only environment for this command):
```bash
JDK_JAVA_OPTIONS='-XX:SoftRefLRUPolicyMSPerMB=0' mvn -pl modules/pacos-core -am test \
  '-Dtest=PersistenceIsolationExperimentTest#whenRepeatPrivateSpringStackCyclesThenClassLoadersBecomeCollectible+whenRepeatPrivateSpringStackAloneThenClassLoadersBecomeCollectible+whenRepeatFlywayCyclesThenPrivateLoadersBecomeCollectible+whenRepeatSpringDataCyclesThenPrivateLoadersBecomeCollectible' \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.persistenceIsolation=true \
  -Dpacos.test.persistenceIsolation.gc=true -DreuseForks=false
```

Interpretation: private Spring Framework/Data JPA and private Flyway are viable candidates in the minimal fixtures, with shared Hibernate, Jakarta Persistence and JDBC types. Soft-reference reclamation is deliberately forced to distinguish ordinary cache lifetime from strong retention. It must not be required for production or substituted for the default-policy diagnostic. Default-policy classloader lifetime is still observable and must be documented. This is not a real packaged Proxy E2E, a complete plugin audit, or proof of platform-wide isolation.

Next design gate: test neutral PacOS service/extension contracts across independent Spring contexts, with Vaadin identity shared and existing lifecycle veto, then package the real Proxy artifact using an opt-in experimental runtime. Verify actual install/start/stop/uninstall and GC roots under both JVM policies, and compare memory/startup costs. Do not isolate Hibernate further absent evidence. No production changes or issue closure.

## Contract boundary experiment — 2026-12-13

Test-only `ContractIsolationExperimentTest`: two private Spring Framework contexts with no parent, a shared typed runtime probe, real PacOS `TabSheetStateStore` and namespace-bound `PluginTabSheetStateStore`, `SettingTab`/Vaadin components, `ExecutableBlock`, `ProcessVariableManager` and `PluginShutdownPreparation`. The neutral registration/lease fixture models dependent extension admission, veto, release, owner veto and retry. A successful provider stop does not close the consumer. The host-provided state adapter rejects foreign plugin IDs. Host and both runtimes share PacOS SPI and Vaadin class identity; their Spring ApplicationContext classes differ. This is a minimal fixture, not the existing PluginManager lifecycle or a replacement for its concurrency/shutdown coordinator.

Existing `PluginListener`, `PluginDependencyShutdownPreparation` and `WindowManager.showWindow(Class, ApplicationContext)` expose host Spring types and cannot directly consume the private contexts. The actual platform also needs a REST dispatch boundary (the current PluginDataLoader depends on host MVC mapping/adapter), window factories, session-safe invocation, scoped TCCL on callbacks, and inventory of service/extension contracts. The fixture does not test attached Vaadin views, two real UI sessions, REST, or a full automation diagram.

### Vaadin metadata retention and targeted eviction

First local experiment: functional test passed; four provider/consumer cycles with aggressive soft-reference reclamation retained four of eight classloaders (all providers). HPROF strong-root traversal confirmed host `ComponentUtil.componentMetaDataCache -> ReflectionCache.values -> ConcurrentHashMap.Node.key -> ProbeSettingTab$Page.class -> provider loader`. Mockito's recorded invocation location also retained some provider classes; replaced mocks with simple host-owned fakes to avoid test-only retention.

Inspected the actual Flow 25.3.9 source JAR: `com.vaadin.flow.internal.ReflectionCache.clearAll(Class<?>)` is available since Flow 25.0 and requests class-specific eviction. It is an **internal API**; version stability and other registered clear actions must be audited. The fixture invokes it only for the retiring page class after successful shutdown, and asserts that a control cache retains an unrelated shared class. No reflection or global eviction is used. It is not a production cleanup implementation; the production owner must identify all owned types and drain/detach every view before eviction, prevent new cache admission, and audit other registries (including development-mode component tag mappings).

After targeted eviction and removal of Mockito:
- Controlled soft-reference run: 2 tests passed, one opt-in baseline skipped; 0/8 retained; BUILD SUCCESS.
- Default JVM policy, separate four-cycle run: 1 test passed; 0/8 retained; BUILD SUCCESS.

Run the positive experiment on JDK 21:
```bash
mvn -pl modules/pacos-core -am test \
  -Dtest=ContractIsolationExperimentTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.contractIsolation=true \
  -Dpacos.test.persistenceIsolation.gc=true -DreuseForks=false
```

The deliberately failing no-eviction control is opt-in via `-Dpacos.test.contractIsolation.baseline=true` and the method filter `ContractIsolationExperimentTest#whenRepeatWithoutVaadinEvictionThenAllClassLoadersBecomeCollectible`. Use a separate JVM and an explicit private heap dump directory for diagnostics.

Next gate: design a test-only runtime adapter for actual Proxy artifact loading and existing PacOS contracts, inventory reachable host APIs and UI cache ownership, and prove full real-artifact lifecycle before production activation. No changes to production code or plugin artifacts in this commit.

Clean no-eviction control (without Mockito, with soft-reference policy 0): 1 diagnostic test failed as expected, retaining 4/8 loaders (provider cycles 1–4). A fresh HPROF traversal found the Vaadin component metadata path for every retained provider and no Mockito path. This isolates the cause from the test doubles. Targeted eviction is therefore experimentally effective for these component types under both JVM policies.

## Real Proxy artifact experiment — 2026-12-13

Built the unchanged Proxy source at `112e12fbbdcad226bbf98664f1054b4de27663fb` with Maven package on JDK 21.0.9 in a separate git-archive directory. SHA-256 of tested `proxy-0.1.0-SNAPSHOT.jar`: `af33a4515d6e0628d126ddba866ee7a3e7a8cd26809598bf162b890bff3b2668`. The local Proxy checkout had an unrelated POM edit; it was not used or changed.

The test-only `ProxyArtifactIsolationExperimentTest` loads the real shaded artifact and its isolated Spring/Flyway dependency JARs, creates a private web application context, scans the real Proxy configuration, and dispatches synthetic servlet requests through the private DispatcherServlet. Only shared Jakarta Servlet and PacOS WindowConfig/SettingTab types cross the tested boundary; no host Spring MVC objects are passed. The experiment uses a temporary HSQLDB file database, no existing PacOS working directory or credentials, and ephemeral loopback listeners. It does not run the real PluginManager or host API token filter.

Functional checks: Flyway V1–V4 and repeated reopen, repository queries, list/search (literal percent/underscore and a nonmatching decoy in the extended version), GET existing and missing IDs, POST start, real TCP forwarding in both directions, actual PluginShutdownPreparation draining listeners and closing active sockets, released listener port, window/settings registration metadata and persisted definition with STOPPED state after reopen. The initial isolated Spring/Flyway/REST run passed, but all four repeated activation loaders remained even with soft-reference policy 0.

Fresh HPROF strong-root evidence:
- Shared Jackson 2 `TypeFactory.instance -> _typeCache -> LRUMap/PrivateMaxEntriesMap` retains ProxyServerPage, ProxyServerDefinition, ProxyProtocol and RelayState classes across all four activations.
- Shared HSQLDB `HsqlException.noDataCondition -> Throwable.backtrace` retains a private Flyway JdbcUtils class from the first activation. This static Throwable stores frames from the initializing call stack.
- Attempted private HSQLDB with shared HikariCP: the first functional test passed but a subsequent activation used a host-loaded physical JDBC connection. The explicit ownership assertion rejected this false isolation.

Extended policy in the fixture: private Jackson 2 core/databind/dataformat/datatype, private HSQLDB and HikariCP, alongside the private Spring Framework/Data/Boot pieces and Flyway. Jackson annotations, Hibernate, Jakarta Persistence, Servlet, JDBC API, Vaadin and PacOS contracts remain shared. Dependency URLs are selected from the host test classpath, not yet resolved by a production plugin packaging policy. Private JDBC connection ownership is checked by unwrapping the actual connection. After context shutdown, deregister only JDBC drivers defined by the retiring loader; do not deregister the host driver. No global cache clearing, reflection-based cache mutation or modification of Proxy code.

Extended run before the explicit pre-registered host-driver control: with JDK_JAVA_OPTIONS=-XX:SoftRefLRUPolicyMSPerMB=0, 2 tests passed, including four complete activation cycles, 0/4 loaders retained, 9.169 s test time. This is diagnostic evidence, not a production JVM tuning requirement.

Reproduction from repository root with an actual previously built Proxy JAR (replace the variable with its path):
```bash
PROXY_JAR=/absolute/path/to/proxy-0.1.0-SNAPSHOT.jar
JDK_JAVA_OPTIONS='-XX:SoftRefLRUPolicyMSPerMB=0' mvn -pl modules/pacos-core -am test \
  -Dtest=ProxyArtifactIsolationExperimentTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  "-Dpacos.test.proxyIsolation.jar=$PROXY_JAR" \
  -Dpacos.test.persistenceIsolation.gc=true -DreuseForks=false
```

Extended isolation is the default for this opt-in experiment. Set `-Dpacos.test.proxyIsolation.extended=false` to reproduce the original narrower boundary. Use `-Dpacos.test.persistenceIsolation.heapDirectory=/tmp/pacos-isolation-heap` for failure dumps. Run without JDK_JAVA_OPTIONS to inspect normal soft-reference lifetimes.

Remaining: real PacOS PluginManager integration, existing host authorization and REST lifecycle routing, opening and detaching actual Proxy windows in two UI sessions, explicit service injection and cross-plugin extension handles, complete class ownership tracking/targeted Vaadin eviction, queued-command veto under real runtime and migration upgrade fixtures. The current test registers metadata but does not instantiate the real DesktopWindow or settings page. No production code, runtime policy, or plugin sources changed.

Final extended run with an explicitly pre-registered host JDBC driver: 2 tests passed, no failures/errors/skips, 9.026 s; BUILD SUCCESS; 0/4 private loaders retained with diagnostic soft-reference policy 0. The host driver remained registered after each shutdown; every physical Proxy connection belonged to its own loader. With the default JVM policy the functional test passed and the repeated test retained only cycle 4. A fresh live heap dump found no strong root path using the local parser; including soft references identified DirectMethodHandle.asTypeSoftCache -> SoftReference -> MethodType.ptypes[0] -> private Spring CGLIB WeakCacheKey.class, reachable from host JUnit method-handle metadata. This is not proof of a production JUnit-related root, but supports the distinction between soft and strong retention. No production JVM flag change is proposed.

## Multi-plugin artifact matrix — 2026-12-13

The owner made the development Mac available. Built committed plugin sources in independent temporary git-archive directories using Microsoft OpenJDK 21.0.9 and offline Maven package (tests skipped for the artifact build; Vaadin frontend preparation skipped). No working-copy changes were overwritten, no existing database or credentials used, no artifacts deployed. The Automata working checkout is on feature/pacos-components; for the native-engine candidate the experiment used the locally available origin/feature/native-automation-engine revision instead.

The opt-in `MultiPluginIsolationExperimentTest` reuses `PluginArtifactArchive`, creates a separate private MVC/Spring context for each of four activations, scans the actual plugin configuration package, overrides the database and working directory to a test-owned path, validates actual Flyway migrations, discovers JPA repositories and shared extension contracts, checks physical HSQLDB connection ownership, calls existing plugin-owned shutdown hooks and closes the context. JDBC deregistration is restricted to the retiring loader; a pre-registered host driver must survive every cycle. Host services are explicitly injected by type: namespace-bound tab/workbench adapters with empty test stores, real host ProcessVariable, empty credential lookup and fail-closed encryption stub. No host ApplicationContext parent. The harness does not exercise all those service methods.

Results below are with `JDK_JAVA_OPTIONS=-XX:SoftRefLRUPolicyMSPerMB=0` for diagnostic separation of strong and soft reachability. Counts are actual observed stable inventories across all four cycles, not a feature-completeness metric.

| Plugin | Source revision | Artifact SHA-256 | Migrations | Repositories | Windows / settings / blocks / MVC routes | Retained |
| --- | --- | --- | ---: | ---: | --- | --- |
| ApiNity 3.5 | 33f99c04b0447747ea239c31a33927128a430b95 | 149b4f4cd2a44c98ef3ded31c1095646d17204eaacd74a13af5f29e47ea0e464 | 8 | 13 | 1 / 1 / 1 / 0 | 0/4 (mapper + Swagger variant) |
| Database 3.2 | 0c3ed8d4e12ec39510ee956db8f6a25cdb531240 | 6ac822648365e3bd97c5dc13b0b4eeee2392d037c8869f2e9a55cf507271b4ed | 6 | 6 | 1 / 0 / 2 / 4 | 0/4 |
| Explorer 3.2 | 6cab960f83e92e01b5c5d11b5940bc25f8bf0e43 | 91d9db9cd30d357ffe43f533499a2ef90e606c970501e807d8392a589986124b | 4 | 3 | 1 / 2 / 0 / 0 | 0/4 |
| Glogg 3.1 | b7bf1fe5202f30796574c14c978705063f257aee | 6814857da6bf8df8bc4d625fa11b0a54905eda1f6fff4baeba4687c6aa0d2d30 | 1 | 2 | 1 / 0 / 0 / 0 | 0/4 |
| MockServer 3.2 | cf0c55ec73efd261d4c57c450e5b125d3aa886c0 | 477d435b2a114f6510adfc6c7bb86c34782653dff136aee9167ee2b3a9bec072 | 7 | 10 | 1 / 1 / 3 / 0 | 0/4 |
| Automata feature/native-automation-engine | 106f1cc36d221df5c2f9bdd451f66449b9925265 | 1e75f86e47dd0fd9099d9046bc039ce882355dee3be36cbe370df6938ccdd1dd | — | — | — | blocked during configuration scanning |
| Kafka provider 1.0.0 | e1af22ef5a6ad0e76324e34f917fe526341ffd6d | no artifact | — | — | — | build blocked |

Database's actual migration set includes Java migrations; the experiment validates the freshly migrated database and reopen, not all historical populated upgrade fixtures. MockServer executes its real pre-unload hook, but this test does not start a mock listener or send traffic. Explorer/Glogg create no actual open view. ApiNity and Database exercise startup, not external HTTP/database calls. Proxy retains its separate functional relay test. Default GC policy has not been measured in this multi-plugin matrix.

### New evidence and decisions

- ApiNity/Database/MockServer initial startup failed because VariableProcessor was absent. ApiNity also depends on SecretEncryptionService. Explicit host API injection resolves the observed missing bean; neither actual secret data nor broad host bean access is needed for startup.
- ApiNity initially hit a loader constraint violation at `io.swagger.v3.core.util.Yaml.mapper()`: private parser and Jackson 2 cannot call a shared Swagger method returning host Jackson 2 ObjectMapper. The actual shaded artifact contains Swagger parser/core/models, so private `io.swagger.` is the tested closure.
- With that closure all four ApiNity activations started, but 4/4 loaders were still retained with soft policy 0. Fresh HPROF strong paths for all four: shared `org.pacos.base.utils.ObjectMapperUtils.MAPPER -> tools.jackson.databind.json.JsonMapper._rootDeserializers -> SimpleType._class -> RequestTransferDocument.class -> loader`. This is a platform-level ownership issue; see #151.
- ApiNity diagnostic-only alternate policy loads its already-bundled ObjectMapperUtils privately plus private Jackson 3 core/databind/XML. It asserts both utility and mapper class identity. Four cycles pass with 0/4 retained (8.792 s; rerun 8.759 s). Disable with `-Dpacos.test.pluginIsolation.privateMapper=false` to reproduce the shared-utility retention. Do not treat duplicated base API classes as a production policy. Introduce activation-owned serialization and review shared BlockFormHandler.readModel and all other ObjectMapperUtils callers. Vaadin's shared Jackson 3-facing types require an explicit compatibility audit.
- Automata candidate compiles/packages but the resulting JAR contains Camunda-dependent classes and does not contain Camunda's ExecutionListener. Context scan fails on that missing class. Its POM still declares Camunda and lacks an active shade execution. Do not classify as a classloader retention failure or claim that this revision already removes Camunda. Separate packaging/engine verification is required; the local feature/pacos-components branch was not changed.
- Kafka provider's local committed feature branch fails Java compilation at KafkaSendMessageExecutionBlock.java:25 (illegal escape character / string template parse errors). No runtime result. The legacy kafka module belongs to a dirty parent checkout and was deliberately not rebuilt or changed.
- Packaged dependency inventory reveals redundant shared types: ApiNity shades PacOS base/common alongside Netty/Reactor/Swagger and Jackson 2; Explorer shades Vaadin dev/Copilot/Flow/Jackson 3; Glogg shades PacOS common and some Spring Boot classes; MockServer shades WireMock, XMLBeans, Jackson 2. Database and Automata candidate JARs consist almost entirely of plugin code. Parent-first shared contracts prevent duplicate identities in tested paths, but packaging and dependency closure must be explicit, not based on indiscriminate child-first loading. These counts come from actual class entries, not just POM declarations.

Reproduction (one artifact per isolated Maven invocation; set PLUGIN and PLUGIN_JAR):
```bash
JDK_JAVA_OPTIONS='-XX:SoftRefLRUPolicyMSPerMB=0' mvn -o -pl modules/pacos-core -am test \
  -Dtest=MultiPluginIsolationExperimentTest -Dsurefire.failIfNoSpecifiedTests=false \
  "-Dpacos.test.pluginIsolation.name=$PLUGIN" \
  "-Dpacos.test.pluginIsolation.jar=$PLUGIN_JAR" \
  -Dpacos.test.persistenceIsolation.heapDirectory=/tmp/pacos-isolation-heap \
  -DreuseForks=false
```

Regression after extracting the common archive helper: ApiNity and Proxy in separate Surefire forks, 3 tests, 0 failures/errors/skips, BUILD SUCCESS, each repeated test 0/4 retained. The test-only policy is not yet a production runtime. Remaining gates include real PluginManager integration, mixed concurrently active plugins, actual UI sessions, authorized REST and active workload/drain tests for each plugin, default JVM measurements, memory/startup/resource overhead, Automation and Kafka blockers. No plugin repository or production code changed.

## Concurrent artifact coexistence and resource observations — 2026-12-13

Owner scope decision: Proxy, ApiNity, Database, Explorer, Glogg and MockServer are the current rollout candidates. Kafka is inactive and out of scope. Automata implementation/testing is deferred until its engine stabilizes; preserve future extension contracts. Skeleton remains reference-only. Historical audit and failed build evidence are retained, but Kafka and Automata are not blockers. See #147, #148, #149 and #151.

`PluginCoexistenceExperimentTest` uses the six previously built, hash-pinned artifacts in one test JVM. It starts six independent contexts, with separate test database paths under a common temporary working directory. Stops and restarts each plugin individually, checks every surviving context's migration validation, JDBC ownership and stable extension/repository/route inventory after each transition. Host JDBC driver registration must survive. It checks collection of the six retired loaders while all six replacements remain active, then closes the replacements and checks all twelve retired loaders. The activation helper scopes TCCL for construction, inspection, shutdown and resource snapshots; closes the private runtime and archive; clears references after close. The experimental ApiNity private mapper policy remains necessary pending #151. This is not yet a real PluginManager installation or concurrent traffic/UI test.

- Initial diagnostic soft-policy-0 run: 6/6 first activations and 12/12 total reclaimed; BUILD SUCCESS; 18.39 s.
- Default JVM policy, with resource snapshots: all six starts/restarts and surviving-context checks passed, 6/6 first activations collected while replacements remained active. Final collection retained only cycle 12 (mockserver-artifact-2), so the strict assertion failed (44.29 s). Fresh HPROF traversal found no strong root for that loader; including soft references identified host JUnit method-handle metadata -> DirectMethodHandle.asTypeSoftCache -> SoftReference -> MethodType.ptypes[0] -> private Spring CGLIB WeakCacheKey.class. This does not establish a production root and is not an exhaustive proof.
- Final diagnostic soft-policy-0 run with snapshots: 6/6 and 12/12 collected, 1 test, 0 failures/errors/skips, BUILD SUCCESS, 14.12 s. No production JVM flags changed.

Final diagnostic run resource sample:

| Phase | JVM live platform threads (stack-trace snapshot) | JVM used heap bytes | JVM loaded classes |
| --- | ---: | ---: | ---: |
| Cold test baseline | 8 | 27287624 | 2780 |
| All six active, after GC request | 27 | 98106360 | 42064 |
| All stopped, before final collection | 9 | 144149616 | 41988 |
| After final collection | 8 | 30667760 | 14153 |

These are process-wide snapshots, not exact plugin memory accounting or a production baseline. The cold baseline also excludes first-use loading of shared framework/test classes. The final loaded-class count includes shared classes retained normally. GC request is diagnostic only and never a production shutdown condition.

| Plugin | Threads with activation TCCL | Hikari pools | Total physical pool connections | Borrowed / waiting |
| --- | ---: | ---: | ---: | --- |
| Proxy | 2 | 1 | 1 | 0 / 0 |
| ApiNity | 4 | 1 | 2 | 0 / 0 |
| Database | 3 | 1 | 5 | 0 / 0 |
| Explorer | 3 | 1 | 10 | 0 / 0 |
| Glogg | 3 | 1 | 10 | 0 / 0 |
| MockServer | 3 | 1 | 10 | 0 / 0 |

38 total idle physical connections at the sampled instant; consider per-plugin pool budgets/idle sizing after load testing (#149). Thread TCCL is a useful diagnostic hint, not an exhaustive resource ownership mechanism; no virtual-thread or task-level CPU attribution. Resource snapshots return strings/numbers, not private library objects. No production pool settings changed.

Reproduction: supply all six absolute artifact paths, each with `-Dpacos.test.pluginIsolation.<plugin>.jar=/path/to/artifact.jar`, and run:
```bash
JDK_JAVA_OPTIONS='-XX:SoftRefLRUPolicyMSPerMB=0' mvn -o -pl modules/pacos-core -am test \
  -Dtest=PluginCoexistenceExperimentTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.pluginIsolation.coexistence=true \
  -DreuseForks=false
```
Append the six artifact properties to the invocation; repeat without the JVM environment flag for the default-policy control. Optional private heap directory property as in previous experiments. No full heap files are committed. Next gate: actual plugin lifecycle integration, live relay/mock workload and attached UI/REST teardown; bounded resource ownership and packaging policy. No production changes.

## Production teardown cursor with private runtimes — 2026-12-13

`PluginUnloadIsolationExperimentTest` executes the existing production `PluginUnloadProgress` and `PluginShutdownTimeout` with actual isolated Proxy and Explorer artifacts. A test-only probe exposes the package-private cursor, and a test-only PluginDataLoader subclass delegates runtime close to the already tested activation helper. Neither a private Spring context nor a private MVC type is cast to a host Spring type. No production changes or replacement of private lifecycle fields.

Each of four Proxy activations uses its existing persistence configuration and real shutdown preparation hook. The fixture injects a dependency veto before the hook, then a failure in the unregister phase. The first attempt stops at preparation; the second completes preparation and stops at unregister; the third resumes unregister without reexecuting completed phases. An additional finish invocation is a no-op. Each phase sequence is verified, runtime persistence remains available after the injected failures, Explorer remains active and its migration/JDBC/repository/extension inventory remains unchanged. Real shutdown worker execution and restoration of its original TCCL are asserted for preparation and close.

Diagnostic soft-reference policy 0: all 4/4 Proxy loaders reclaimed while Explorer remained active; 5/5 total after Explorer stop. Initial test 5.915 s; final run including TCCL assertions 5.760 s. Combined regression with PluginLifecycleTest, PluginLifecycleExecutionTest, PluginManagerTest, PluginResourceTest, PluginRuntimeFactoryTest, PluginExtensionRegistryTest, PluginDataLoaderTest and PluginShutdownTimeoutTest: **107 tests, 0 failures/errors/skips, BUILD SUCCESS** (20.00 s wall time).

Reproduction with existing actual artifact paths:
```bash
JDK_JAVA_OPTIONS='-XX:SoftRefLRUPolicyMSPerMB=0' mvn -o -pl modules/pacos-core -am test \
  -Dtest=PluginUnloadIsolationExperimentTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.pluginIsolation.unloadCursor=true \
  "-Dpacos.test.pluginIsolation.proxy.jar=$PROXY_JAR" \
  "-Dpacos.test.pluginIsolation.explorer.jar=$EXPLORER_JAR" \
  -DreuseForks=false
```

This experiment tests the real monotonic teardown cursor, not the complete PluginLifecycle/PluginManager discovery or catalog transaction. The veto and extension unregister failure are simulated callbacks; it does not attach actual UI windows, exercise an active relay in this particular test, or register real REST routes in the host. Existing real Proxy relay experiment remains separate. Do not treat this as production integration.

### Legacy full PluginManager E2E baseline

On the same Mac, ran the existing standalone E2E module against the installed Maven engine 25.3.7, with the same Proxy artifact as the isolation experiments. The test uses an independent temporary application working directory and database, actual PluginInstallService, PluginManager and PluginService, and four successful install/start/stop/uninstall cycles. No browser scenario or real user session.

- Engine SHA-256: `7d4c80c4a7323a2aa547036c25338f5dd10c0a8618682a82d9a9fb8c7661ca66` (installed artifact, exact source revision not established).
- Proxy revision: `112e12fbbdcad226bbf98664f1054b4de27663fb`; JAR SHA-256 `af33a4515d6e0628d126ddba866ee7a3e7a8cd26809598bf162b890bff3b2668`.
- JDK 21.0.9+10-LTS, diagnostic soft-reference policy 0.
- All four complete uninstall cycles succeeded, including state/catalog and JAR removal checks.
- Strict GC assertion failed after the bounded wait: retained cycles [1, 2, 3, 4], 1 test / 1 failure / 0 errors, 34.90 s; Maven BUILD FAILURE. This is the expected negative control, not a regression of the new isolated cursor fixture. No new heap captured by this run; the earlier production heap evidence remains documented.

```bash
JDK_JAVA_OPTIONS='-XX:SoftRefLRUPolicyMSPerMB=0' mvn -o -f e2e-tests/pom.xml test \
  '-Dtest=InstallerContextE2ETest#whenProxyIsInstalledAndUninstalledFourTimesThenAllClassLoadersBecomeCollectible' \
  -Dpacos.e2e.skip=false "-Dpacos.e2e.proxyJar=$PROXY_JAR" \
  -Dpacos.e2e.proxyRevision=112e12fbbdcad226bbf98664f1054b4de27663fb
```

Supply the installed engine artifact identity as hostRevision. The installed engine is not an engine rebuilt from the feature branch.

Next integration boundary: retain the existing coordinator and teardown phases, introduce an explicit runtime abstraction for owned resources, extension discovery, window creation and neutral servlet dispatch. Preserve legacy behavior until the isolated runtime passes actual PluginManager E2E. Review all ApplicationContext-bearing SPIs; no broad fake context or reflection-based substitution of private production fields. JDBC pool optimization is separate #152; no pool configuration or plugin source changes in this step.

## Incremental production runtime boundary — 2026-12-13

First production refactoring on the experimental feature branch. Internal pacos-core `PluginRuntime` defines owned shutdown preparation and close, without a Spring type in the interface. `SpringPluginRuntime` retains the existing shared-Spring behavior: ordered local shutdown hooks, aggregated failures, context before archive close, retry after failed context/archive release. `PluginDataLoader` delegates resource release to this runtime rather than owning the teardown implementation. Failed registration cleanup in PluginLifecycle uses the same legacy implementation, retaining separate bounded timeout phases and existing retry state. No new plugin-facing SPI, no dependency/classloading policy changes, no activation of private Spring in production.

New SpringPluginRuntimeTest verifies rejecting archive close before context closure, context failure/retry ordering, and archive-only retry after successful context closure. Existing lifecycle/discovery tests remain unchanged. Local default-policy focused regression: 109 tests passed. Combined regression with actual isolated Proxy/Explorer unload-cursor fixture, diagnostic soft-reference policy 0: 110 tests, 0 failures/errors/skips, BUILD SUCCESS (18.41 s); all 4/4 Proxy loaders reclaimed while Explorer active and 5/5 total. The fixture still uses its test-only close adapter, not production isolated runtime selection.

The next incremental boundary is explicit extension discovery and invocation (including window creation and neutral servlet dispatch), followed by an opt-in private runtime factory. Existing ApplicationContext-dependent consumers must be migrated deliberately. No claims of fixed production classloader retention, full E2E, authorized REST or UI acceptance yet. No JDBC pool or plugin source changes; #152 remains separate.

## Typed extension discovery boundary — 2026-12-13

Internal pacos-core PluginRuntime now exports a PluginExtensions snapshot containing only shared WindowConfig, SettingTab, VariableProvider and Vaadin RequestHandler contracts. The snapshot defensively copies its sets and the registry owns its lifetime. SpringPluginRuntime performs legacy bean discovery and retains the existing fallback static-resource handler behavior. PluginDataLoader consumes the snapshot rather than discovering these four types from Spring itself. The core-only path exposes an empty request-handler set instead of an uninitialized set. Legacy PluginListener and Spring MVC mapping discovery remain explicitly separate until their consumers are migrated.

A context-independent PluginDataLoader constructor now accepts a PluginRuntime. Legacy context access fails explicitly on that path; it is not yet selected by PluginLifecycle or registered in PluginResource. No generic cross-classloader bean lookup or duplicated Spring context. Existing legacy discovery still uses the shared Spring context for listeners and MVC mappings.

The real Proxy/Explorer unload-cursor experiment now supplies a typed runtime adapter returning actual private-context extension instances through PluginExtensions. It no longer creates a dummy host Spring context or subclasses PluginDataLoader to replace close. The test verifies Proxy window and settings exports, ownership of the window configuration class, rejection of legacy context access, normal prepare/close delegation, existing retry behavior and TCCL restoration. Diagnostic run: 110 tests green, 4/4 Proxy loaders and 5/5 total reclaimed. Two additional unit tests verify context-independent discovery/delegation and snapshot immutability; focused default-policy regression after adding them: 111 tests, 0 failures/errors/skips, BUILD SUCCESS (13.99 s wall time).

Remaining boundary: PluginResource notifications and dependency veto still exchange ApplicationContext; WindowManager creation and host REST mapping still require legacy context/MVC. The context-free path must not be enabled in the production manager until those consumers are migrated and actual UI/REST teardown is verified. The private fixture only exports explicit request handlers, not the legacy static-resource fallback. No plugin-facing SPI or plugin sources changed, no change to default runtime selection. No production classloader fix claimed.

## Runtime-owned window creation — 2026-12-13

Internal PluginRuntime now resolves an exported WindowConfig by its exact class and creates a DesktopWindow within the owning runtime. SpringPluginRuntime preserves the legacy bean factory implementation. PluginDataLoader verifies ownership of the configuration class and rejects resolution and creation when shutdown admission is closed. PluginResource.findWindowOwner locates the active owner; WindowManagerImpl's normal showWindow(Class) path uses this boundary instead of looking up a Spring context. Existing window reuse, modal/warning construction and public ApplicationContext overload remain compatible. The explicit-context overload now also checks shutdown admission before reusing an existing window. No plugin-facing SPI or default runtime selection changed. The admission checks preserve the current shutdown model; they are not a new atomic execution lease or a replacement for Vaadin session locking.

The actual isolated Proxy artifact is exercised in PluginWindowIsolationExperimentTest. It uses two independent test Vaadin sessions/UI trees and real Proxy window components, with a stubbed host service and registry lookup, not a browser or live PluginManager. The runtime adapter scopes TCCL around configuration resolution and window construction. The test verifies independent windows, private class identity, actual UI attachment and parent removal, per-session registry cleanup, rejection after shutdown admission closes, and owner shutdown preparation. Test setup required a mock VaadinService with production deployment configuration and a real second UserSession holding proxy.view permission. The unprivileged second session originally correctly rejected access. Both authorized sessions then passed the functional test under default JVM policy (2.588 s). The test intentionally does not assert GC because the Vaadin/Mockito fixture itself retains references and does not model a real shared service lifetime.

Two new unit tests verify foreign-configuration rejection and stopping/cancelled admission without invoking the runtime when denied. Existing variable-help test now supplies the runtime owner rather than a static Spring context lookup. Final combined local regression (diagnostic soft-reference policy 0, separate Surefire forks): 144 tests, 0 failures/errors/skips, BUILD SUCCESS, 22.78 s wall time. This includes the actual two-session Proxy window test and the separate Proxy/Explorer unload-cursor experiment, with 4/4 Proxy and 5/5 total classloaders reclaimed in the latter (no actual attached windows in that GC measurement).

Run the window experiment with the previously pinned actual Proxy artifact:
```bash
mvn -o -pl modules/pacos-core -am test \
  -Dtest=PluginWindowIsolationExperimentTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.pluginIsolation.windows=true \
  "-Dpacos.test.pluginIsolation.proxy.jar=$PROXY_JAR" \
  -DreuseForks=false
```

Remaining: prove collection after attached UI lifetimes on a real shared VaadinService. Flow ComponentMetaData.getDependencyInfo registers a service-destroy callback; class-specific ReflectionCache eviction alone may not cover all service-level references. Audit these callbacks and other Vaadin registries before implementing cleanup; no new leak is asserted without heap evidence. Move REST dispatch and context-bearing plugin notifications/dependency veto behind explicit contracts. Full isolated PluginManager integration is still pending. No plugin source edits or pool tuning; #152 remains separate.

## Neutral HTTP dispatch boundary — 2026-12-13

Internal PluginHttpEndpoint exposes only a configured flag, documentation-path discovery and dispatch using shared Jakarta Servlet request/response types. PluginRuntime provides the endpoint for the activation. SpringPluginRuntime owns the legacy MVC discovery and RequestMapping implements the compatibility adapter; host PluginRequestFilter and SwaggerUIConfigReload no longer consume Spring MVC objects. The filter preserves the existing token check, documentation exception, original path handling, missing plugin/route fallback, missing API status and error handling. Swagger discovery uses the endpoint contract. No production private runtime selection or plugin-facing API change.

PluginDataLoader snapshots the configured flag and scopes synchronous HTTP dispatch/documentation lookup with an admission counter. Closing window/runtime admission also closes HTTP admission; an already-resolved endpoint refuses a new dispatch with 503. Existing registry lookup still hides stopping plugins and preserves the existing filter-chain fallback. An active synchronous call vetoes preparation and close; after completion or exception the count is released and normal retry can proceed. This is not a blocking drain or an asynchronous Servlet lifecycle implementation: work continuing after dispatch returns (async contexts, streaming callbacks, plugin-owned workers) requires explicit ownership before rollout. The existing documentation exemption is preserved, not re-audited here.

PluginHttpIsolationExperimentTest uses the real pinned Proxy artifact, a private MVC context and DispatcherServlet, the production host PluginRequestFilter and actual PluginDataLoader. The registry lookup and token service are test doubles. Checks: 401 absent/invalid token, 200 authorized listing (actual servers JSON), 404 missing record, 200 documentation without token, unhandled route invokes downstream filter, and 503 from an already-resolved endpoint after admission closes. Private dispatcher fixture performs route detection before delegation to preserve fallback; it is not a final production dispatcher implementation. Default-policy functional test passed (2.114 s). Two deterministic unit tests use latches and a dispatch exception to verify shutdown veto/retry and release on failure.

Final combined local regression with diagnostic soft-reference policy 0 and independent Surefire forks: 161 tests, zero failures/errors/skips, BUILD SUCCESS (31.80 s process wall time). Includes HTTP and Swagger regression, two-session real Proxy window test, and separate Proxy/Explorer unload-cursor experiment (4/4 Proxy and 5/5 total loaders collected). No GC claim for the HTTP/UI fixture with Mockito or live server.

Reproduction with existing pinned Proxy artifact:
```bash
mvn -o -pl modules/pacos-core -am test \
  -Dtest=PluginHttpIsolationExperimentTest,PluginDataLoaderTest,PluginRequestFilterTest,SwaggerUIConfigReloadTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.pluginIsolation.http=true \
  "-Dpacos.test.pluginIsolation.proxy.jar=$PROXY_JAR" \
  -DreuseForks=false
```

Remaining: replace ApplicationContext-bearing notifications and dependency preparation with compatible explicit contracts; audit Vaadin service-level retention after attached UI lifetimes; implement opt-in private runtime factory with explicit dependency and resource ownership; actual PluginManager E2E with token service, real server, installed artifacts and active workloads. No plugin source edits or pool tuning; #152 remains separate.

## Activation identity and neutral lifecycle notifications — 2026-12-13

The six active plugin source trees (Proxy, ApiNity, Database, Explorer, Glogg and MockServer) contain no implementations of the existing ApplicationContext-bearing PluginListener or PluginDependencyShutdownPreparation. The actual host consumer is PluginPermissionsListeners; Automata's future extension discovery and dependency preparation are intentionally deferred. No new public pacos-base SPI is introduced in this step.

Internal PluginActivation carries a UUID per activation and artifact coordinates only. Restarting the same artifact creates a distinct identity. PluginActivationListener receives this descriptor and an immutable set of PermissionDefinition records (strings only, implementing the shared Permission contract). PluginActivationShutdownPreparation uses the same identity for synchronous, retryable dependency vetoes. PluginRuntime provides the neutral discovery hooks, with legacy Spring discovery as its current production implementation. PluginPermissionDiscovery retains the previous scanner's classpath scope and optional-class handling, but copies permissions into host-owned records. The core permission listener now persists those definitions without receiving the target context; core permission bootstrap still scans its own context classloader.

PluginResource accepts an already constructed PluginDataLoader, so test runtimes can be registered without a Spring context. Notifications and dependency preparation no longer directly obtain target or consumer contexts in the registry. LegacyPluginNotifications explicitly adapts the existing public listener/dependency SPIs when both applicable contexts exist. Ordinary legacy notifications for context-free targets are skipped with a warning; legacy dependency hooks cannot prepare a context-free target and conservatively veto rather than silently ignoring a potential dependency. This is a compatibility gate, not a fully supported mixed-mode rollout. Existing legacy-only behavior, best-effort removal, all-consumer failure aggregation and retry remain. The public legacy context accessor remains for existing callers. The neutral contracts are internal and will require a deliberate public extension API design when Automata is ready.

Four new PluginResource unit tests cover distinct activation identities after restart, immutable permission snapshots, bidirectional notifications and best-effort removal, dependency veto/aggregation/retry and incompatible legacy dependency handling. Core permission listener unit test updated.

The actual Proxy/Explorer unload-cursor fixture now uses the real PluginResource for Proxy registration, dependency veto and removal. A host-owned test listener retains all four activation descriptors and discovered permission definitions (proxy.view, proxy.configuration, proxy.runtime) across GC; a host neutral dependency hook injects the veto. No mock of the registry is used in this experiment. Existing simulated unregister failure, real shutdown worker TCCL assertions and monotonic phase ordering remain. Explorer is an independently active survivor, not registered in that fixture. All four Proxy loaders collected while Explorer is active; five total after Explorer stop. The test verifies four distinct IDs and matching removal events. The fixture still does not perform actual installer/catalog transactions or attached-window GC.

Focused default-policy regression: 97 tests green before the fourth new registry unit test. Final combined local regression with diagnostic soft-reference policy 0 and independent Surefire forks: 166 tests, 0 failures/errors/skips, BUILD SUCCESS, 32.18 s process wall time; includes actual HTTP, two-session window and registry/unload experiments. No production private runtime selection or plugin repository changes. Remaining gates: shared Vaadin service lifetime/cache ownership; production dependency packaging and runtime factory; real installer/PluginManager E2E; explicit compatibility policy for legacy dependency consumers before mixed-mode activation. JDBC tuning remains separate #152.

## Vaadin service-level metadata retention — 2026-12-13

Re-read project architecture, lifecycle-and-ui, plugin-runtime, testing, Java clean code, engineering, change-impact and commit-review skills. The existing per-class ReflectionCache eviction experiment is insufficient for a long-lived service. Inspected the exact local Flow 25.3.9 source. ComponentMetaData.getDependencyInfo registers a service destroy listener that captures the metadata instance and the service. VaadinService.addServiceDestroyListener forwards a capturing callback to VaadinServiceEventBus and returns a Registration, which ComponentMetaData does not retain. ReflectionCache.clearAll(componentClass) removes cache entries but does not unregister that callback.

New opt-in PluginVaadinMetadataIsolationExperimentTest uses the actual previously pinned Proxy artifact and its PanelProxy class, and a real VaadinServletService/event bus constructed with a test deployment configuration (not a fully initialized servlet or browser). Two experiments:
- Without registering dependencies, targeted class eviction and runtime close allow collection while service remains alive (1/1). Registering actual component dependencies twice registers one callback. Targeted eviction and runtime close leave that callback registered and the old loader reachable; the loader is collected once the service is destroyed and released (1/1).
- A test-only service subclass captures the exact Registration during an explicitly scoped metadata lookup for the known class. Removing that registration plus targeted class eviction allows 4/4 retired Proxy loaders to collect while the same service remains strongly reachable. Host metadata identity and a separate service-destroy listener are preserved; listener count returns to baseline after each cycle, and the host listener runs once on service destruction. This is diagnostic evidence, not a production interception design.

Fresh live HPROF taken after the targeted eviction, runtime close and GC: VaadinServletService.eventBus -> VaadinServiceEventBus.listeners -> CopyOnWriteArrayList -> VaadinService callback -> ComponentMetaData callback -> ComponentMetaData.componentClass -> org.pacos.plugin.proxy.view.PanelProxy.class -> proxy-artifact-2 loader. Heap stays on the development Mac. This establishes a strong service-level path independent of the static cache. No reflection-based mutation of Vaadin internals, blanket cache clearing or service restart was used as a proposed solution.

Attempted extending the previous two-session window fixture with one real VaadinServletService. Its existing mocked UI/session did not automatically populate the exact PanelProxy metadata entry: explicit dependency lookup after detaching registered another callback (expected 1 listener, observed 2). Reverted that test-only change, retaining the existing passing functional window test. Full attached-UI automatic dependency registration and collection therefore remain an open integration gate; do not claim they were demonstrated.

Flow source also exposes potential development tag registry and UIInternals warning-cache class references. These are source-level candidates, not proven leak paths in this run. Audit all relevant ReflectionCache clear actions (the Runnable overload may perform non-class-specific work) and real component/event/resource holders. Do not select a production workaround until exact ownership and safe release are established. Prefer a supported framework ownership API or minimal upstream-compatible change; see #153. Only retire plugin-owned metadata/registrations after actual session teardown and admission close, preserving remaining plugins and host listeners, with retryable cleanup. No production code, runtime policy, plugin sources or dependencies changed.

Final local combined regression with diagnostic soft-reference policy 0 and independent Surefire forks: 168 tests, 0 failures/errors/skips, BUILD SUCCESS. New metadata experiments 2 tests, 6.785 s; existing window, HTTP and unload-cursor experiments passed, including 4/4 Proxy and 5/5 total loaders in the separate registry test. No production JVM tuning.

Reproduction:
```bash
JDK_JAVA_OPTIONS='-XX:SoftRefLRUPolicyMSPerMB=0' mvn -o -pl modules/pacos-core -am test \
  -Dtest=PluginVaadinMetadataIsolationExperimentTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.pluginIsolation.vaadinMetadata=true \
  "-Dpacos.test.pluginIsolation.proxy.jar=$PROXY_JAR" \
  -DreuseForks=false
```
Optionally set pacos.test.persistenceIsolation.heapDirectory to capture the intentionally retained baseline. The test-only capture is scoped to a single explicit dependency lookup and is not safe to generalize to concurrent UI requests. Next gates: framework metadata ownership, real attached UI lifetime, opt-in runtime factory and dependency packaging, actual PluginManager E2E.

## Minimal engine overlay for Vaadin metadata — 2026-12-13

User-selected temporary approach for #153: one upstream class shadowed in engine, no new Maven module, no ReflectionCache replacement and no reflective manipulation. Copied the Apache-2.0-licensed ComponentMetaData source from the local flow-server 25.3.9 sources artifact (original source SHA-256 72801590bb1f1644deea0df272fef07e181cb2bc25a6f97b695c9ae6c3978ef9; source: https://github.com/vaadin/flow/blob/25.3.9/flow-server/src/main/java/com/vaadin/flow/component/internal/ComponentMetaData.java). Copyright and license header preserved, modifications marked, original Apache license included in engine resources. The upstream dependency scanner only reads class annotations and recursively follows Uses, never using the service parameter. The overlay lazily caches one DependencyInfo per metadata instance under synchronization, preserving the public method signature and null rejection, but does not store a VaadinService or register a service-destroy callback. All other methods and nested types remain unchanged. javap package-visible API comparison (ignoring the new synchronized modifier) matches the upstream class and both nested types.

VaadinMetadataPatchTest has two always-on deterministic tests: verify the overlay comes from engine and the reviewed Flow implementation version is exactly 25.3.9; verify same metadata across two actual service objects, no metadata callback, explicit targeted invalidation, and preservation of an unrelated host listener. A Flow version update intentionally requires review of the patch. Two opt-in GC tests exercise four separate fixture classloaders and four separate classloaders of the actual Proxy PanelProxy class, retaining the service throughout; all eight reclaimed with targeted ReflectionCache eviction, under default JVM policy. These tests exercise component metadata lookup, not a fully activated plugin or real browser session.

Local engine/base focused regression (both GC tests enabled): 16 tests, zero failures/errors/skips, BUILD SUCCESS. Package with production profile and frontend generation explicitly skipped; Boot PropertiesLauncher probe verified ComponentMetaData loads from BOOT-INF/classes and ComponentUtil from nested flow-server-25.3.9.jar, then exercised metadata lookup without service listener registration. This checks packaged class loading, not a production frontend/server E2E. No installed Maven artifacts overwritten; no dependency version change.

Reproduction:
```bash
mvn -o -pl engine -am test \
  -Dtest=VaadinMetadataPatchTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.vaadinMetadata.gc=true \
  "-Dpacos.test.pluginIsolation.proxy.jar=$PROXY_JAR"
```

The existing strong ReflectionCache keys still require targeted class eviction; this change removes the confirmed additional service callback root only. Production owned-class tracking/eviction and real attached UI/PluginManager E2E remain open. No global cache clearing, no plugin source changes, no JVM production tuning. Re-evaluate on Flow 25.4 and remove overlay when upstream semantics permit. #153 remains open.

## Activation-owned class metadata eviction — 2026-12-13

Follow-up to the engine overlay (#153). PluginJar now creates an internal PluginClassLoader, keeping parent-first resolution and existing public return type. The loader records classes successfully defined through findClass, not classes delegated to its parent, and retains them only within the activation. At close it first closes its archive, then calls Flow's type-specific ReflectionCache.clearAll(Class) for each recorded class. Completed evictions are removed from the owned set; failure propagates through the existing retryable close phase, and a retry does not repeat completed entries or the successful archive close. No archive scan or loading otherwise unused classes. Class definition and close are serialized per loader; no change to application-level worker execution. Existing shutdown ordering (windows, preparation, extensions, discovery, context, archive) remains intact.

The exact previously packaged engine dependency JARs and the six pinned plugin artifacts were checked for bytecode references to addClearAllAction. Only ReflectionCache itself (also duplicated inside Explorer's shaded JAR) was found; no separate global-action caller was found in that inventory. This is a static bytecode check, not a guarantee for future dependencies or reflective registrations. Vaadin's Runnable clear-action overload can perform global work; re-review this boundary when Flow/add-ons change. Dynamic classes defined outside findClass, development tag registry, UI warning caches, other framework roots and work continuing after shutdown admission are not covered by this tracking mechanism.

Two new deterministic PluginClassLoaderTest cases verify two independent definitions of the same class, preservation of parent and surviving loader entries, injected class-specific eviction failure, retry and no repetition after successful close. Engine's actual Proxy metadata GC regression now stages the pinned JAR in a temporary WorkingDir, opens it via production PluginJar, verifies PluginClassLoader ownership, performs real PanelProxy dependency lookup, and closes via PluginJar.closeClassLoader. No manual metadata eviction in this Proxy test. All four loaders reclaimed with the same live Vaadin service, no service callbacks, default JVM policy. Six focused tests (including both existing engine GC tests) passed under default policy.

Final combined reactor regression, diagnostic soft-reference policy 0 and independent Surefire forks: 186 tests (8 base, 170 core, 8 engine), zero failures/errors/skips, BUILD SUCCESS, Maven 39.099 s. Core metadata negative controls intentionally still use unmodified Flow (the overlay resides in engine); separate engine tests prove the patched behavior. Existing unload cursor collected all 4/4 Proxy and 5/5 total loaders. No actual attached-browser lifetime or full installer/catalog integration demonstrated. No second overlay, dependency updates, plugin source changes or production GC tuning. #153 remains open pending full engine/PluginManager UI E2E and review on Flow upgrade.

Next: introduce explicit private dependency resolution policy and production runtime factory while keeping shared Vaadin/PacOS contracts parent-loaded. Do not treat metadata release alone as proof that all plugin classloaders are collectible.

## Production class and resource resolution policy — 2026-12-13

PluginClassLoadingPolicy and PluginClassLoader now provide two explicit modes. The existing two-argument constructor retains parent-first lookup and normal resource delegation; PluginJar and the legacy PluginManager factory still use it. The isolated policy requires a validated plugin package name. It resolves that plugin's package, Spring (including Data, Boot and MVC), AOP Alliance, Flyway, HSQLDB, HikariCP and the selected Jackson 2 implementation packages locally only. ApiNity additionally isolates Swagger packages, but its shared mapper retention (#151) remains unresolved. It never shadows the PacOS base mapper utility or Jackson 3. Shared PacOS base/common/core/config, Vaadin, variable-field, Hibernate, Jakarta, SLF4J and Jackson annotations/Jackson 3 namespaces resolve from the parent only. Other packages retain parent-first lookup. This is a dependency compatibility boundary, not a sandbox.

Resource lookup follows private package and service interface prefixes, Spring META-INF descriptors, plugin migration locations and module configuration. Class resources of explicit shared namespaces resolve only through the parent. Shared SPI descriptors such as java.sql.Driver retain normal merged discovery, so private providers remain visible. Missing private types/resources do not fall back to host libraries. Existing owned-class metadata eviction and retry semantics remain unchanged.

Six deterministic tests verify legacy precedence, local-only class/resource isolation, missing dependency failure, actual library type identities across two loaders, shared contract identity and rejection of a local duplicate when the parent contract is missing, plus invalid package validation. Initial actual-library test intentionally exposed a missing Jackson core URL when loading private databind; adding the required archive fixed the fixture, not the policy. Default-policy focused suite (including previous loader and selective PoC tests) passed 12 tests.

Existing artifact experiments can now select production PluginClassLoader via pacos.test.pluginIsolation.productionPolicy=true. The child-loaded fixture was relocated out of the platform namespace; a test-only parent filters that fixture package only, leaving production policy unchanged. No general override of shared namespaces is allowed. The old diagnostic loader remains available for baseline experiments and the intentionally non-production ApiNity private-mapper experiment.

Actual pinned Proxy and Explorer artifacts passed REST, two-session window and registry/unload-cursor experiments using the production policy and test-owned private dependency URLs. All 4/4 Proxy loaders and 5/5 total reclaimed with diagnostic soft-reference policy 0. Combined reactor regression: 196 tests (8 base, 180 core, 8 engine), zero failures/errors/skips, BUILD SUCCESS, Maven 44.871 s. Core metadata baseline still uses upstream Flow; engine tests use overlay. No new claim of live browser/installer E2E or private dependency packaging. This run covers only Proxy/Explorer with the new policy, not all six active plugins.

Reproduce the production policy artifact regression with existing pinned Proxy and Explorer artifacts:
```bash
JDK_JAVA_OPTIONS='-XX:SoftRefLRUPolicyMSPerMB=0' mvn -o -pl modules/pacos-core -am test \
  -Dtest=PluginClassLoadingPolicyTest,PluginClassLoaderTest,PluginUnloadIsolationExperimentTest,PluginHttpIsolationExperimentTest,PluginWindowIsolationExperimentTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.pluginIsolation.productionPolicy=true \
  -Dpacos.test.pluginIsolation.unloadCursor=true \
  -Dpacos.test.pluginIsolation.http=true \
  -Dpacos.test.pluginIsolation.windows=true \
  "-Dpacos.test.pluginIsolation.proxy.jar=$PROXY_JAR" \
  "-Dpacos.test.pluginIsolation.explorer.jar=$EXPLORER_JAR" \
  -DreuseForks=false
```

Next gate: make isolated dependency archives available to an explicitly selected production runtime factory, without relying on test/Maven CodeSource URLs (especially nested Boot JARs); neutral context bridge with explicit host service exports, driver ownership and TCCL. Keep legacy selection by default until the actual lifecycle and packaging tests pass. No plugin source edits, dependency version updates, JDBC tuning or production JVM flags.

## Self-contained plugin packages — 2026-12-13

User-selected direction: package private libraries with each plugin rather than sourcing them from the engine's nested dependencies. Shared platform contracts, Vaadin, Hibernate, Jakarta and Jackson 3 remain supplied by the host. The opt-in pacos-plugin-parent profile isolated-plugin-package copies selected provided-scope private dependency artifacts during prepare-package to META-INF/pacos/lib/, preserving individual JAR manifests, resources and service descriptors. The ordinary plugin JAR layout and existing packaging without the profile remain unchanged. The profile does not yet change the runtime selection or load bundled archives in production. Use clean package when switching modes to avoid stale target/classes contents. Review duplicate private classes and dependency scopes for each plugin before enabling the profile; the current pilot targets Proxy and is not a universal packaging validator.

Local experiment on a clean git archive of Proxy, leaving its actual checkout and dirty POM unchanged. Initial build with parent 3.7.0 selected the installed unmodified parent and warned that the profile did not exist; its 0.35 MiB JAR was correctly rejected by three bundled-archive tests. To test the actual new parent without overwriting the released parent, installed a temporary local 3.7.0-isolation-SNAPSHOT parent and used it only in the scratch Proxy POM. No remote deployment or release version change. The profile produced a 20.22 MiB Proxy JAR with 53 nested libraries (22.03 MiB before outer compression), including Spring 7.0.9/Boot 4.1.1/Data 4.1.1, Flyway 12.4.0, HSQLDB 2.7.3, Jackson 2.21.5 and HikariCP 7.0.2. These versions are from the plugin's Maven resolution, not the previously measured engine inventory. No top-level class entries for org/pacos/base, com/vaadin, jakarta or org/hibernate. Some small starter JARs remain; no minimization attempted.

Artifact SHA-256: 1af6d62a692d4f3f346c16e9fc634d7bf6a476c97553df023fa5a550b1cdc21f. Local copy retained under /tmp/pacos-packaging-proxy.1jx2Cs/bundled-artifact/proxy-0.1.0-SNAPSHOT.jar. Reproduction requires that the new parent is actually resolved (an already installed 3.7.0 parent does not contain this profile).

The test-only archive helper extracts nested JARs to its temporary directory, validates direct JAR entry names and rejects an empty bundle. With production PluginClassLoader policy and no extra private dependency URLs from Maven, three opt-in tests passed: REST/filter behavior, two-session window behavior and four complete private-context cycles (4 migrations, 2 repositories, 1 owned JDBC connection, 1 window, 1 setting, 6 routes each); 4/4 loaders reclaimed using diagnostic soft-reference policy 0. This is the existing private-context fixture, not production PluginManager or real browser E2E. Shared dependencies still come from the host. Local Maven was needed for building, not supplying private runtime URLs to these three tests.

```bash
mvn clean package -Pisolated-plugin-package
JDK_JAVA_OPTIONS='-XX:SoftRefLRUPolicyMSPerMB=0' mvn -o -pl modules/pacos-core -am test \
  -Dtest=MultiPluginIsolationExperimentTest,PluginHttpIsolationExperimentTest,PluginWindowIsolationExperimentTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.pluginIsolation.productionPolicy=true \
  -Dpacos.test.pluginIsolation.bundledDependencies=true \
  -Dpacos.test.pluginIsolation.name=proxy \
  "-Dpacos.test.pluginIsolation.jar=$PROXY_JAR" \
  "-Dpacos.test.pluginIsolation.proxy.jar=$PROXY_JAR" \
  -Dpacos.test.pluginIsolation.http=true \
  -Dpacos.test.pluginIsolation.windows=true \
  -DreuseForks=false
```

Compatibility control: clean package without profile still produces a 0.35 MiB JAR with zero nested private libraries; original test-supplied dependency mode and loader tests passed 11 tests, including 4/4 reclaimed loaders. Next: production owned archive extraction/cleanup and isolated runtime bridge, explicit selection and a full installer lifecycle test. No production environment touched.

## Production ownership of bundled libraries — 2026-12-13

The production classloader now opens the self-contained plugin archive via PluginClassLoader.openBundled. PluginPrivateLibraries owns a unique temporary directory for each activation. It reads only direct JAR entries below META-INF/pacos/lib/, rejects invalid names, duplicate output files, empty bundles and invalid nested archives. Initial extraction guardrails are 256 libraries and 256 MiB total extracted JAR bytes; the actual stream is bounded as well as the declared entry sizes. This is a package extraction limit, not a JVM resource limit or a security sandbox. Library URL order is deterministic. A failed extraction cleans partial files and attaches any cleanup failure to the original exception.

The loader closes the JAR handles and clears owned Vaadin metadata before deleting its extracted libraries. Completed archive and metadata release steps are not repeated on retry. An extraction-directory deletion failure can be retried on the same loader. The installed plugin archive and other activations' files are untouched. PluginJar.isolated provides explicit access to this mode; the existing constructor still uses the legacy loader and the production PluginManager still chooses the legacy constructor. No automatic selection until the isolated context bridge is ready. Temporary files left after an abrupt process termination still require a future startup recovery policy.

Removed the duplicate test-only extraction implementation. The artifact fixture now exercises the production openBundled path on each activation using the pinned 20.22 MiB Proxy bundle, with no Maven-supplied private runtime library URLs. Eleven focused tests passed, including REST, two-session window behavior and four complete private-context cycles; 4/4 loaders reclaimed using diagnostic soft-reference policy 0. Eight additional deterministic tests cover two independent activations, the explicit PluginJar isolated mode, legacy/no-bundle behavior, invalid entry paths, invalid nested JARs, library-count rejection, metadata eviction retry and temporary-file deletion retry. Default-policy focused regression: 88 tests green. Final reactor regression: 204 tests (8 base, 188 core, 8 engine), zero failures/errors/skips, BUILD SUCCESS, 38.450 s; diagnostic GC policy for controlled artifact experiments, unchanged production JVM settings. Existing thin Proxy/Explorer unload-cursor control still reclaims 4/4 Proxy and 5/5 total loaders.

Next gate: neutral isolated runtime bridge, explicit host service exports, scoped TCCL and owned JDBC driver release; integrate with the real PluginManager and test actual installation/removal. No plugin repository edits, dependency version changes or changes to deployed 3.7.0 environments.

## Private Spring runtime and explicit host contract exports — 2026-12-13

An explicitly callable IsolatedPluginRuntimeFactory now creates a private-Spring runtime from the bundled plugin archive. IsolatedSpringRuntime is platform-provided implementation code in the dedicated org.pacos.runtime.spring namespace, resolved locally with the plugin's own Spring dependencies. The factory supplies the platform artifact's code-source URL and verifies the bridge's defining loader and code source. The host retains only PluginRuntime and shared neutral contracts; no host ApplicationContext is passed to the private context and no parent is installed. The host wrapper owns the archive and scopes runtime operations, including MVC, window construction, extension discovery, neutral activation callbacks, preparation and close, to the private TCCL. Permission discovery is restricted to owned plugin-package classes in the installed archive. Legacy context-dependent notification consumers are rejected in this mode.

The initial explicit export inventory is CredentialService (plugin-bound facade), WorkbenchStateStore and TabSheetStateStore (plugin-bound namespace checks), VariableProcessor and SecretEncryptionService, when available. Exports are immutable and registered via shared interfaces. HostServiceExport uses interface proxies, not arbitrary host bean lookup, and switches back to the host TCCL for service calls before restoring the caller's TCCL. No new public plugin SPI. This is a dependency/lifecycle boundary within one JVM, not a security sandbox.

Initial runtime regression reached working Proxy MVC and extension discovery but identified an additional shared ServletContextScope attribute written by Spring. The private servlet configuration now isolates servlet attributes and init parameters, exposes selected read-only container operations and the private classloader, and rejects unsupported container mutations. The private dispatcher uses normal Spring initialization without reading a host root context or publishing its own context. Requests presented to the private dispatcher use its servlet context view. Application-scope callbacks, dispatcher, context, private JDBC drivers, local servlet attributes and archive resources are released in order. Host driver registration is preserved. Request/session scopes and asynchronous MVC require separate lifetime verification; the six active plugin source inventories did not show explicit SessionScope/ApplicationScope/HttpSession usages in the checked main sources. Direct Vaadin callbacks outside the wrapper also remain a separate execution-boundary concern.

Three new tests: immutable scoped host exports; four cycles of the real bundled Proxy via the production factory and PluginDataLoader (REST 200, extension and permission discovery, host root and servlet attributes unchanged, original TCCL restored, host JDBC driver preserved, 4/4 loaders reclaimed); a packaged contract probe compiled against the shared interface but initialized by private Spring, verifying no parent, no internal host bean/attribute, injected namespace-scoped TabSheetStateStore and host TCCL during service invocation. The probe's first archive lacked package directory entries, so its scan did not execute; fixed the fixture and verified actual invocation. The successful combined reactor regression is 207 tests (8 base, 191 core, 8 engine), zero failures/errors/skips, BUILD SUCCESS. Artifact GC experiments ran with diagnostic soft-reference policy 0; production settings unchanged.

Reproduce the factory tests with the existing bundled Proxy artifact:
```bash
JDK_JAVA_OPTIONS='-XX:SoftRefLRUPolicyMSPerMB=0' mvn -o -pl modules/pacos-core -am test \
  -Dtest=IsolatedPluginRuntimeFactoryTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  "-Dpacos.test.pluginIsolation.bundledProxy.jar=$PROXY_JAR" \
  -DreuseForks=false
```

This factory is not yet selected by PluginLifecycle or PluginManager. Startup failures currently perform best-effort cleanup inside the factory/bridge; retaining a partially initialized private runtime for retry if cleanup fails is an explicit next integration gate. The host service test uses a mock servlet container and a real host Spring context; actual engine/core artifact code-source lookup, real servlet deployment, real attached Vaadin windows and the full installer lifecycle still require testing. No plugin source edits, no release deployment and no changes to running 3.7.0 environments.

## Opt-in isolated runtime in PluginLifecycle — 2026-12-13

The production lifecycle now supports explicitly selecting isolated runtimes by the JVM property pacos.plugin.isolated-runtimes (comma-separated artifact names, e.g. -Dpacos.plugin.isolated-runtimes=proxy). Empty/unset preserves the existing runtime selection. A selected thin archive is rejected rather than silently falling back. This is a migration pilot setting, not a released default or a security control. The isolated factory uses the servlet environment of the host WebApplicationContext; the private runtime still receives only the activation-local servlet configuration and the explicit host contracts.

Factory construction/open and initialization are separate via InitializablePluginRuntime. Before opening the private classloader the lifecycle owns a retained archive cleanup cursor; before refreshing the private Spring context it replaces that cursor with the retained runtime. Only successful registry addition releases the startup cursor. If initialization or discovery fails, cleanup runs through the existing timeout mechanism and retains the exact runtime on failure. The STOP_FAILED state blocks another start; a later stop/uninstall consumes the retained teardown progress. The legacy shared-Spring path retains its existing preparation/context/archive cursor. No new public plugin SPI.

The actual bundled Proxy (20.22 MiB) was tested with real PluginManager, PluginLifecycle, PluginResource, PluginExtensionRegistry, SwaggerUIConfigReload, PluginService and a host GenericWebApplicationContext, using a mocked PacosPluginRepository and mock servlet container. Four cycles of staging the archive, adding the catalog entry, starting, resolving extensions, making an authorized REST request through the platform filter and uninstalling passed. Archive and in-memory catalog entry removed each time, discovery cleared, host remained active, all four private loaders reclaimed under diagnostic soft-reference policy 0. A separate packaged probe fails lazy window discovery and fails its first shutdown preparation. Startup ends in STOP_FAILED, archive remains, another start is rejected, and uninstall retries the same runtime and completes. Two integration tests green; factory and existing lifecycle/manager focused regression 63 tests green.

Reproduce:
```bash
JDK_JAVA_OPTIONS='-XX:SoftRefLRUPolicyMSPerMB=0' mvn -o -pl modules/pacos-core -am test \
  -Dtest=IsolatedPluginLifecycleExperimentTest,IsolatedPluginRuntimeFactoryTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  "-Dpacos.test.pluginIsolation.bundledProxy.jar=$PROXY_JAR" \
  -DreuseForks=false
```

Remaining: actual packaged engine code-source resolution, real server/installer and persisted catalog integration, attached Vaadin session lifecycle, multi-plugin bundled matrix, ApiNity mapper ownership, task/resource accounting. Tests do not yet exercise the asynchronous Spring proxy of PluginLifecycle or a real repository transaction. No release deployment, default selection change or plugin repository changes.

Final combined reactor regression: 209 tests (8 base, 193 core, 8 engine), zero failures/errors/skips, BUILD SUCCESS, 01:11 min. Diagnostic soft-reference policy used for GC experiments; production JVM unchanged.

## Actual packaged engine lifecycle — 2026-12-13

Built the engine and module JARs from b2adb15d using the production profile, reusing existing frontend artifacts (frontend generation skipped). The executable engine intentionally excludes PacOS core/base/common/config/theme JARs; the probe uses the starter's loader.path layout with the freshly built module JARs and one test-only entry point. The probe verifies the engine metadata overlay, reviewed Flow dependency and private Spring identity. Actual packaged artifacts: engine SHA-256 77367ed0b958035cd276997c6f768ba02d335be188ce9afb1290bd4cc58ce04e, core SHA-256 0a8be648ae9d4de1829827229b54c4ec674dd4419eab99f2e82fd8dfd83b51df, bundled Proxy SHA-256 1af6d62a692d4f3f346c16e9fc634d7bf6a476c97553df023fa5a550b1cdc21f.

Three separate Java 21 processes, each with a fresh working directory, 1 GiB maximum heap, prod profile and random loopback HTTP port. Real Tomcat, platform HSQLDB and installer, persisted token and plugin catalog, actual asynchronous Spring lifecycle and real HTTP requests (401 without token, 200 with token). Four complete stage/save/start/uninstall cycles in each run, archive and catalog deletion and discovery cleanup verified. No mocked repository, servlet or platform lifecycle. No live deployment, no production flags changed. The plugin is staged locally via the real save service, not downloaded through the UI.

Default soft-reference policy: both runs completed all four functional cycles, but only 3/4 loaders reclaimed within 30 seconds; second run identified cycle 4. Diagnostic soft-reference policy 0: all 4/4 reclaimed while platform still active, process exited successfully. A live heap from the second default run (114 MiB, local /tmp/pacos-packaged-engine.LusnXa/retained.hprof) shows one PluginClassLoader. Reverse graph excluding Reference.referent fields and including available class metadata found no strong path to GC roots (non-exhaustive parser). Including soft references found one path: java.lang.runtime.ObjectMethods.OBJECTS_EQUALS -> DirectMethodHandle.asTypeSoftCache -> SoftReference.referent -> DirectMethodHandle.type -> MethodType.ptypes[0] -> private org.springframework.data.jpa.repository.query.ParameterBinding$BindingIdentifier -> PluginClassLoader. This explains the observed soft retention, not proof of absence of every possible leak. No patch to JDK caches and no required production soft-reference flag. Logs /tmp/pacos-packaged-engine-probe.log, /tmp/pacos-packaged-engine-diagnostic.log, /tmp/pacos-packaged-engine-default-heap.log and /tmp/pacos-packaged-{strong,soft}-roots.log.

Added a test-only PackagedPluginLifecycleProbe and reproducible commands in e2e-tests/README.md. Next: actual attached Vaadin/browser lifecycle and bundled multi-plugin coexistence, including ApiNity mapper ownership. Full frontend rebuild, UI download and resource accounting remain outstanding. Keep all deployed 3.7.0 instances unchanged.

Final repeat using the documented probe invocation and a fourth fresh working directory: diagnostic 4/4 collected, PACKAGED PROXY LIFECYCLE SUCCESS. Test compilation passed.

## Real attached browser sessions — 2026-12-13

Extended the packaged engine probe with an opt-in filesystem handshake to a separate Playwright JVM. Two independent headless Chromium contexts remain open across all four cycles, using real Single-mode Vaadin sessions on a fresh loopback Tomcat instance. On each cycle the first session opens Proxy, verifies its workbench/grid, closes it manually, reopens it and the second session opens Proxy. The manager then uninstalls while both windows are attached. Both windows disappear, actual catalog/archive/REST discovery checks still pass. The first three cycles additionally verify the removed launcher is absent and Settings can be opened and closed in each session. The last cycle leaves Applications closed before GC; reopening it could hide a stale reference. The browser remains active until the engine's GC check completes. The first two attempts exposed browser fixture locator issues (icon-only workbench label, reopening an already open modal); corrected the test, not production behavior.

Final run: four complete functional cycles, 12 observed Proxy opens, 4 manual closes, 8 automatically removed windows, two real Vaadin sessions. Under diagnostic soft-reference policy 0 all four retired loaders remained after bounded GC (cycles [1,2,3,4]); packaged browser probe exits nonzero. No production code changes. Heap /tmp/pacos-packaged-engine.LusnXa/browser-exchange.SuhTat/retained.hprof (139 MiB). Logs /tmp/pacos-browser-engine3.log and /tmp/pacos-browser-client3.log. Same engine/core/bundled Proxy hashes as the preceding packaged engine experiment.

Strong reference graph (excluding Reference.referent, non-exhaustive parser) found the following independent retention paths:

1. Vaadin Flow 25.3.9 UIInternals.warnedAboutDeps -> ConcurrentHashMap key set -> private ProxyStatisticsOverview.class -> plugin loader. All four loaders have this path. Source shows a static strong Class key set used to suppress repeated production dependency warnings, even if a dependency is actually bundled.
2. With the warnedAboutDeps edge excluded only in the offline graph, Vaadin Flow JacksonUtils.objectMapper -> Jackson 3 TypeFactory._typeCache -> PanelProxy.class -> loader, and serializer cache paths. This is Vaadin's own shared mapper, separate from the PacOS ObjectMapperUtils issue #151.
3. With both static edges excluded only in the offline graph, one loader still has a strong path from ServiceListener.allSessions -> VaadinSession -> UI.StateTree -> MenuSystem click listener -> ApplicationsModal.applications -> HashSet -> PanelProxyConfig -> loader. This is the stale closed launcher menu. Other three loaders had no strong path found by this graph parser after excluding both static edges. The exclusions are graph analysis, not runtime mutations or proof that these are the only roots.

Root path logs /tmp/pacos-browser-strong-roots.log, /tmp/pacos-browser-other-roots.log and /tmp/pacos-browser-other-two-roots.log. Proposed next fixes: release ApplicationsModal's cached configurations and detached tile content on close; use weak class keys for UIInternals warning deduplication (minimal reviewed Flow overlay if necessary); evaluate activation-owned or non-retaining class-specific mapper caches for Vaadin's JacksonUtils without globally clearing the host mapper. Verify each change with the browser regression; no additional patches or production JVM flags introduced in this commit. No deployed environment changed. #151 and #153 remain open.

## Fix confirmed attached UI retention — 2026-12-13

ApplicationsModal now releases the configuration set and tile components on close/detach, rejects stale keyboard/search actions while closed and checks the open state inside queued reload callbacks. The engine includes two narrowly scoped Flow 25.3.9 overlays alongside ComponentMetaData: UIInternals uses a synchronized weak-key set for dependency warning deduplication (upstream source SHA-256 a6ac7e889d1fe45c5047a0b30e59e653b025ce97ecf7821965a03e8f29aa7925); JacksonCodec directly encodes Component and Node references as the existing @v-node format or null when detached (upstream SHA-256 60a6e02c6db6a0f5af12d8b954ebbf351cc6d61c6fdfefe4c4be7306e66ee190). No global mapper eviction, no JDK modifications. Both overlays preserve upstream package-visible/public signatures as checked by javap. Existing Apache license applies. Review all overlays on Flow upgrades. The codec fix covers direct DOM references, not arbitrary nested plugin DTOs.

Focused regression: 5 launcher tests and 5 enabled engine tests passed; 2 opt-in metadata GC tests skipped. Actual packaged production engine, two independent Chromium sessions, four install/open/close/reopen/uninstall cycles: all 4 loaders reclaimed using diagnostic soft-reference policy 0 (previously 0/4), browser and engine exit 0. Default JVM repeat: all four functional cycles complete, 3/4 loaders reclaimed within 30 seconds; live heap 126 MiB shows the remaining fourth loader is reachable through ObjectMethods.OBJECTS_EQUALS -> DirectMethodHandle.asTypeSoftCache -> SoftReference -> MethodType -> private Spring Data JPA ParameterBinding$BindingIdentifier. No strong path found by the non-exhaustive graph parser. Logs /tmp/pacos-browser-fixed-{engine,client}.log and /tmp/pacos-browser-default-fixed-{engine,client,strong,soft}.log. Two transient browser resource 404s occurred in the first successful run, not reproduced in the default-policy repeat with response URL logging. No production JVM flags changed. Frontend assets reused; no deployed environment touched.

## Archive ownership across plugin restarts

The six-plugin packaged browser experiment exposed a shared Boot/Tomcat archive closure after retiring ApiNity: URLClassLoader.getResourceAsStream registers the JarFile returned by a delegated resource URL among its own closeables. Closing the retiring loader could therefore close a host-owned cached NestedJarFile. PluginClassLoader now delegates parent-resource stream access to the parent, opens local resource streams without URL connection caching, and tracks open streams rather than adopting the underlying shared JarFile. Cleanup closes outstanding streams before the loader and retains failed cleanup for retry. Unit tests verify the parent archive remains usable after the child closes and that open local streams are released. Focused package regression: 26 tests passed, zero failures/errors/skips. The next packaged browser runs no longer produced the Zip file closed / HTTP 500 failures observed in the initial matrix. This is resource ownership, not a change to the package visibility policy.

## Six-plugin live browser matrix and Binder metadata ownership

All six active plugins were built from their pinned source revisions with the experimental isolated-plugin-package parent in temporary copies. ApiNity required a plugin-owned JsonMapper with a fresh TypeFactory (feature/isolated-runtime-migration, eafd4775, 29 focused tests green). Explorer needed its explicit resource handler to serve /frontend/css/explorer.css as text/css, while retaining the icon allowlist (feature/isolated-runtime-migration, 4f1ffa8, 3 focused tests green). The Database probe uses a canonical working directory on macOS, avoiding the /tmp symlink without relaxing Database's path security checks. The production plugin repositories' default branches and deployed versions are unchanged.

Expanded PackagedPluginLifecycleProbe with PackagedPluginMatrix and the real Playwright companion. Each target has a visible UI assertion: Proxy grid, ApiNity empty-project view or tree, Database explorer, Explorer directory path/grid (no standard title), Glogg file path, MockServer toolbar. Six coexisting runtimes, a restart of each while the other five stay active, then final removal of each; manual close and two attached windows for each target, survivor open/close checks, two GC checkpoints while both browser sessions are alive. Real persisted catalog, real HTTP filter, distinct private Spring identities, no mocks. The browser rejects page errors, HTTP 5xx and failed stylesheet requests; dynamic icon 4xx responses are logged, not treated as a successful asset response. The fresh Single-mode workspace does not cover every business workflow or Group mode.

Before the Binder fix, all six functional restart cycles completed, but retired loaders 2 and 4 (ApiNity and Explorer) remained after diagnostic GC. Live heap /tmp/pacos-packaged-engine.LusnXa/matrix-content.J31men/retained.hprof (242 MiB). Strong root graph: host LaunchedClassLoader -> com.vaadin.flow.data.binder.BeanPropertySet.INSTANCES -> ConcurrentHashMap -> InstanceKey.type -> RequestHistoryEntry or FileInfoRow -> respective retired plugin loader. Excluding only that static edge in offline graph analysis found no other strong root for the two retired loaders; six live replacements had expected thread/context roots. Logs /tmp/pacos-matrix-content-roots.log and /tmp/pacos-matrix-no-binder-roots.log.

The engine now overlays upstream Flow-data 25.3.9 BeanPropertySet (upstream source SHA-256 fde4dda0b869ba06dd46120c4d1e1636a7236fab926362b29e1f3ca1525ed36f). A ClassValue owns the existing concurrent cache per bean class. Existing InstanceKey, copying, property discovery, nested filters and serialization remain unchanged; no global eviction or weak-key/strong-value cycle. Public/package-visible signatures compared via javap. Three new deterministic tests cover patch identity, property lookup/copy and nested lookup. Focused package regression 15/15 green.

Final diagnostic run using the packaged engine with the Binder overlay and the six bundled archives: 12/12 target cycles complete, 46 observed plugin opens (including 10 survivor checks), 12 manual target closes, 24 target windows removed through actual uninstall, first 6/6 retired loaders collected while replacements remained active and final 12/12 collected while both sessions remained active. Both processes exit 0, runtime 66.44 s. No page errors, HTTP 5xx or stylesheet failures; transient dynamic icon 4xx responses logged. Logs /tmp/pacos-matrix-binder-engine.log and /tmp/pacos-matrix-binder-client.log. GC used diagnostic SoftRefLRUPolicyMSPerMB=0, not a production requirement. Default-policy six-plugin browser matrix not yet run. Snapshot heap 58,540,792 bytes baseline, 129,921,904 all active, 78,966,464 after collection; threads 30/49/96, classes 22,462/48,916/26,567. Baseline precedes browser sessions and thread-pool warmup, so these are not per-plugin resource measurements. All retired classloaders collected but overall resource accounting remains separate. Automata is intentionally last: its current Spring ApplicationContext-based block registration and cleanup must migrate to explicit cross-runtime contracts before joining this E2E matrix. Kafka remains excluded.


## Automata and seven-plugin browser matrix — 2026-12-14

The base automation SPI now exports activation-owned blocks and cleanup listeners through immutable AutomationExtensions snapshots, with AutomationPluginListener notifications keyed by activation UUID rather than Spring ApplicationContext. Both runtime types support discovery; the isolated runtime scopes consumer callbacks to its private classloader. The existing pre-unload veto and retry semantics are preserved. Automata retains the canonical owner identity for its native leases and drains callbacks/forms before releasing a registration. Block execution, decoding, cancellation and cleanup restore the caller TCCL. BlockFormHandler uses a model-class-owned Jackson mapper; Automata owns its persistence/editor mapper and avoids retaining foreign form DTOs in a static mapper. Legacy host mapper and context listeners remain compatible.

The Automata workspace initially exposed a premature shutdown of an unregistered window. The chooser now opens after registration, and the workbench preference namespace matches the exact artifact ID automata. Existing development preferences under the old capitalized key are not migrated. A subsequent browser run exposed queued monitoring calls against a detached dialog: system.js now guards missing dialog/overlay and stops constraining disconnected dialogs.

Java 21 regression: Automata 613/613 (including seven actual-plugin contract tests), platform focused regression 48/48 using diagnostic soft-reference policy 0 for the opt-in GC tests. Under default soft-reference policy two platform GC assertions retained one of four Proxy loaders each; no new heap analysis performed for these failures. Previous Proxy heap analysis identified JDK method-handle soft caches. Local Automata build used a distinct 3.7.0-isolation-SNAPSHOT base/parent, not a replacement of the released 3.7.0. The tracked parent remains 3.7.0-SNAPSHOT and requires publication of the compatible API before normal CI/release.

Seven bundled archives, real packaged engine, two independent Chromium sessions, fresh Single-mode installation: 14/14 complete cycles, 54 observed target/survivor window opens, 14 manual target closes, 28 target windows removed through uninstall. First checkpoint 7/7 collected while seven replacements are active; final 14/14 collected with both sessions alive. Both engine and browser report SUCCESS. No page errors, HTTP 5xx or frontend resource failures; dynamic icon 4xx responses remain logged. Automata archive SHA-256 508decdb8bc1763f7ec49b7dccf9b879e1bde317c3f3b99fcdcedd957854e1be. Logs /tmp/pacos-seven-monitor-engine.log and /tmp/pacos-seven-monitor-client.log. Diagnostic JVM policy only; no change to deployed JVM settings.

Process snapshots: heap 60,336,928 / 137,747,336 / 80,833,048 bytes, threads 30 / 51 / 98, classes 22,483 / 52,822 / 26,736 (baseline / all active / all retired). These are not per-plugin measurements: baseline precedes browser and thread-pool warmup. Resource accounting, default-policy seven-plugin matrix and an actual cross-isolated-runtime business scenario remain separate verification tasks. The browser test opens Automata's actual workbench, but does not execute a business scenario or edit every external block form. No release deployment, change to default isolation selection or Kafka migration.

## Platform JSON mapper ownership — 3.8

PacosJsonConfiguration provides the qualified pacosObjectMapper bean with an independent Jackson 3 TypeFactory. defaultCandidate=false keeps this mapper out of ordinary framework mapper selection. Credentials, workbench layout/view preference persistence and tab-state envelope validation receive the platform mapper explicitly. Only neutral data reaches it: Vault key/value fields are copied to a JDK map of strings, and nonstandard Number implementations are converted to BigDecimal before encoding. Existing standard number representations, encryption and persisted JSON formats are preserved. The isolated runtime export list does not include this mapper; the legacy parent-context mode is not a full isolation boundary.

ObjectMapperUtils.getMapper() remains for linkage compatibility, deprecated since 3.8.0 for removal in 4.0, returning a fresh mapper with its own TypeFactory on every call. Production platform code no longer calls it. The model-class-owned ClassValue path remains for the automation SPI and shared non-Spring UI; NativeCodeMirror copies scope data to shared Scope instances in a JDK list, preserving the existing scope JSON without caching foreign list or Scope subtypes. ClassValue callers must not pass foreign model implementations into a mapper owned by a longer-lived class. Existing window-owned workbench/tab mappers are unchanged. The deprecated compatibility factory no longer retains mappers globally; consumers should keep one mapper per plugin activation or model class to avoid unnecessary cache rebuilds. A caller that stores plugin models in a longer-lived mapper still owns that retention risk.

Glogg's legacy tab-state import now receives a qualified Spring singleton gloggObjectMapper from its owning window, with a separate TypeFactory and unchanged persistence format. Plugin commit d649fd2 on feature/isolated-runtime-migration; clean verify with coverage-create-reports passed 93 Glogg and 56 FileViewer tests, Glogg line coverage 84.81%, new configuration 100% line coverage. ApiNity and Automata already use context-owned mappers.

Platform focused regression: 178/178 tests, no failures or skips, including credential codecs, native editor, real persisted workbench/tab-state concurrency, mapper bean ownership/default candidate selection, isolated runtime export boundaries, HTTP isolation and supported private Spring persistence experiments. Diagnostic soft-reference policy used for opt-in collection checks. Three explicitly registered experiment test configurations no longer declare themselves as component-scan candidates; the previous broad integration test scan unintentionally imported their MVC/JPA/executor setup. The partial-private-Spring-Data-only JPA experiment fails with CrudMethodMetadata not visible from app classloader on both the unmodified RELEASE_3.8 baseline and this change; excluded only from the focused successful run, not disabled in source. The fully private Spring stack experiment passed. Logs /tmp/pacos-release38-mapper-final.log, /tmp/pacos-mapper-baseline2.log, /tmp/pacos-glogg-json-isolation-verify.log. No browser matrix rerun or deployment for this refactoring.


## Scoped HTTP authorization regression — #109

The earlier opt-in HTTP experiment is superseded by the bundled regression
enabled with -Dpacos.test.apiSecurity.bundles=/path/to/bundles (proxy.jar,
database.jar, automata.jar). Both runtime types enforce authorization on the
selected handler using activation-owned scalar permission keys. The final
focused run, including isolated factory and lifecycle collection checks,
passed 64/64 with no skips (diagnostic soft-reference policy 0).
See docs/issue-109-api-token-permissions-plan.md for scope, test evidence and
release compatibility. No browser matrix was rerun for this change.

## PacOS 3.8 engine-independent automation SPI — plugin migration

The ApiNity, Database, MockServer, Automata and Kafka source consumers now
implement org.pacos.base.automation rather than the retired camunda API.
Stable block identifiers, form model types and persisted configuration are
unchanged. MockServer cleanup and Automata dependency retirement use the
same new SPI. The legacy base types remain deprecated compatibility
classes, not a discovery fallback.

The actual-plugin-contracts profile in Automata uses the migrated local
plugin snapshots. Its real HTTP/JDBC/MockServer lifecycle tests now use
SpringPluginRuntime discovery. A separate opt-in core integration test
opens the four bundled ApiNity, Database, MockServer and Automata archives
through the production IsolatedPluginRuntimeFactory with fresh temporary
plugin databases. It asserts eight built-in/provider block types,
MockServer cleanup discovery, shared SPI identity, registration through
PluginResource, duplicate type protection, and retirement/replacement of
ApiNity while Automata remains active. All 23 focused core tests passed
(including the new bundled regression).

Reproduce after building the four migrated artifacts with
mvn -o -Pisolated-plugin-package -DskipTests -Dvaadin.skip=true clean package
in each plugin repository. Copy the produced JARs to one directory as
apinity.jar, database.jar, mockserver.jar and automata.jar, then run:

```sh
mvn -o -pl modules/pacos-core -am test \
  -Dtest=AutomationSpiArtifactIntegrationTest,SpringPluginRuntimeTest,PluginResourceTest \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dpacos.test.automationSpi.bundles=/path/to/bundles
```

This tests real private Spring contexts and lifecycle discovery, not the
complete browser session or a business scenario executed across four
isolated classloaders. The business-chain tests use real HTTP/JDBC/mock
resources in separate Spring contexts on the test classpath. Kafka is
verified by its own tests but not by the packaged isolation regression.
No production platform code, runtime policy or JVM setting was changed.

## Awaiting session-owned extension cleanup before runtime retirement — #153

On RELEASE_3.8, the remaining session cleanup ordering allowed variable providers to be removed asynchronously and Settings pages to be released only after PLUGIN_UNINSTALLED, when the plugin context might already be closed. The lifecycle worker now waits for session acknowledgements when removing providers and retiring the exact Settings contributions. Queued provider registration and removal retain FIFO order. Cleanup exceptions reach the existing retryable teardown cursor rather than being logged as successful completion; other providers and desktops are still attempted. A session destroyed before its cleanup is queued no longer strands the teardown acknowledgement. Settings removes only the retiring activation's tab objects, unregisters page state listeners, disposes and detaches the page, and rejects teardown while a Settings close decision is pending. A failed page disposal retains its page reference for retry. The host Settings window and surviving pages remain available.

Reviewed the local Flow 25.3.9 sources and JAR bytecode. The Runnable overload of ReflectionCache.addClearAllAction can execute non-type-specific work, but no additional caller was found in the reviewed local Flow JARs; the existing class-specific eviction is unchanged. ComponentUtil.registerComponentClass is called by DevModeStartupListener for its startup component scan; no dynamic plugin registration path was found. This is source-level evidence, not a proof of absence of every development-mode heap root. No new framework overlays, private-field manipulation, global cache eviction or JVM production flags.

Focused lifecycle/settings regression: 131/131 passed. Engine metadata/UI/Binder regression: 10/10 passed, including opt-in collection of four fixture and four actual Proxy component classloaders with a shared service under the default JVM policy. Full local engine reactor: 3329 tests, zero failures/errors, 30 skipped (including non-enabled experiments), BUILD SUCCESS. The live browser matrix with plugin-specific Settings pages open at retirement still needs to be rerun on this revision; this batch does not claim that result. No plugin repository changes or deployed environment changes.

## Release 3.8 compatibility checkpoint — #148

Platform source baseline 955929a1 plus the private request boundary fix in this change. Built the executable engine with the production profile and existing frontend assets (no frontend rebuild). Built all six in-scope plugin archives from git archive of the local HEAD in separate temporary directories, using the locally resolved 3.8.0-SNAPSHOT parent and BOM, Java 21, Maven offline, and `-Pisolated-plugin-package -DskipTests -Dvaadin.skip=true package dependency:tree`. Glogg includes the FileViewer reactor. All six builds and dependency trees succeeded; plugin unit tests were not run in these builds. No changes to the plugin repositories or local Maven installation. The compiler's cached pacos-base snapshot and tested reactor artifact have different hashes; this is a runtime compatibility check, not a byte-identical end-to-end rebuild of the dependency repository.

| Plugin | Source commit | Bundled archive SHA-256 |
| --- | --- | --- |
| Proxy | 9641435795d773d9a50b961119d255162278f0c5 | f6d8d29c5b1dee26f6f37471ebc8bed64ab5e6b04c3cf50de8483bb7d07f56fa |
| ApiNity | d44125f3354d5ed0f86717e9f0e51ebbbd7dea16 | 1f568b2ec5c50aa0e0bb2b401f2f3e3a7e6906fad69f0c8d31361d5d641550c3 |
| Database | 36640efdceef824fcbaf16d2da2fd8609d827669 | 5c10e4e2fe2d308bcff2409d617ed78b1e9c4491d4b8e66b2898705ea798f563 |
| Explorer | fb0ddb644a69e981d87a8cdc6158be7477931fed | b149065be6ad6d5c2e608e645176aca7fe99fc15ab2e97999477bc7e6a57569d |
| Glogg | 5a0db670db223575115d6e73e4f9695c7269638a | f9d812573ce7e8ad6e42b81cc0dd0c4890c95e9d31323669d3fc5f099793912f |
| MockServer | ccb9ca1dbad1477108d6e28313cf771ed9c7e279 | f39e0bf15de9a98560491686128bc4476ae3d2c3c930557e2f1a20ee87787513 |

Tested engine SHA-256 51a0f5c0b0f7530dcfb892690903e98023f3466945cd701c18227b81c65203cd; core 87c44a0b643b8149c13492897c90c6c9bed833877b3e79b656fdfbb7109aaa6a. Cached compilation base 3986cf3382b8c34d4800d7ec1323dbdba14c4ef7bbe6e3bb55ff6253f01ee8d2; tested base 49eba1ea5b6e2850436abf6109e71c18e3fa39cb0ecfe86f9113032501c3fc46. Parent POM d721ee6492c52b59ef07310c7ffa5f7a52125bac6deee1026fffc2256ec4efdb; BOM POM a2062aad6d50577cc63804f94b2f5caecb37cf465629282adcaecf1e572337c4.

### Packaged dependency inventory

Compared distinct class names from plugin outer archives and META-INF/pacos/lib nested JARs with the executable engine's BOOT-INF/classes and BOOT-INF/lib plus separately packaged platform modules. Ignored META-INF versioned classes and module-info; applied the actual policy's package prefixes (shared precedence, private, then parent-first fallback). Counts are name intersections, not proof of byte-identical classes, effective linkage or reachability. Host inventory 57,174 class names and 60 service descriptor names.

| Plugin | Nested JARs | Class names | Private overlap with host | Shared overlap | Shared names absent in host | Parent-first fallback overlap | Service names / overlap |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Proxy | 53 | 12,987 | 12,702 | 0 | 0 | 0 | 10 / 10 |
| ApiNity | 49 | 24,546 | 13,062 | 711 | 0 | 4,576 | 14 / 12 |
| Database | 53 | 13,114 | 12,702 | 0 | 0 | 0 | 10 / 10 |
| Explorer | 53 | 35,318 | 12,702 | 4,277 | 15,873 | 2,247 | 25 / 17 |
| Glogg | 53 | 13,083 | 12,801 | 103 | 0 | 0 | 11 / 11 |
| MockServer | 51 | 24,306 | 12,702 | 75 | 0 | 559 | 19 / 10 |

All six production source trees have explicit imports of org.pacos.config.property.WorkingDir; no other org.pacos.core/config explicit imports were found in src/main/java. This does not exclude reflective references, fully qualified calls or transitive API exposure. Existing isolated factory exports and automation contracts remain unchanged.

- Mandatory shared: base/common/theme/config APIs actually crossing the host boundary, Vaadin, Jakarta, SLF4J, Hibernate and Jackson 3 where their identity crosses the UI/ORM contract. Theme is presently resolved by parent-first fallback, not an explicit shared prefix; review before changing it.
- Deliberately private: Spring stack, Flyway, Hikari, HSQLDB and selected Jackson 2 packages; the packaged overlap is expected. ApiNity Swagger is private by policy. JDBC driver descriptors require separate ownership review because java.sql.Driver is shared.
- ApiNity: duplicated PacOS base/common and Jakarta/Jackson annotation classes; parent-first intersections include Apache Commons/Ant/HTTP and Reactor. Glogg duplicates common. MockServer fallback intersects Apache Commons/logging and jspecify. Do not blanket-switch these libraries child-first without checking API and service descriptor compatibility.
- Explorer: optional compile-scope vaadin-dev is included by shading; the built archive contains 15,871 com.vaadin.copilot classes absent in the production host plus two Jackson 3 databind names absent in host. Shared-only policy will not load them locally. Dev-server/Copilot, Flow, Jackson and associated service descriptor duplication are packaging debt even though the tested UI opens successfully. Remove dev tooling from the distributable archive in a separately reviewed plugin change, not by making Vaadin private.
- Remaining service descriptor overlaps include JDBC, logging configurators, Jackson modules, ServletContainerInitializer and (Explorer) Vaadin service initializers. Inventory alone cannot prove providers are safe or invoked; inspect actual provider entries and call sites before rollout.

### Confirmed private REST boundary regression

The first real packaged run started all six runtimes but failed when Proxy returned 403: the old probe had no grant under #109, and private Spring's DefaultRequestPath escaped through the delegated servlet request attributes. The host error DispatcherServlet then attempted to cast it to its own RequestPath (different classloader). PrivateServletRequest now snapshots non-Spring request attributes and keeps all mutations local, preserves the host's read-only ApiRequestAccess even when the host wrapper does not enumerate it, and supplies the private ServletContext. No changes to permission rules, HTTP routes, async policy, public SPI or shared-package selection. Regression covers host path-cache preservation, local mutation/removal, authorization attribute protection and actual isolated Proxy dispatch with a pre-existing host RequestPath. The packaged probe now explicitly persists and removes the read grant in its fresh test database, verifies 401/403/200/404 on real HTTP and does not change application grant policy.

Full engine reactor: 3331 tests, zero failures/errors, 32 skipped, BUILD SUCCESS. Extra opt-in REST/factory regression: 10/10 including actual Proxy/Database archives and the existing Automata API fixture, using diagnostic soft-reference policy for factory GC. The factory default-policy run completed the functional assertions but retained one of four loaders within 30 seconds; diagnostic run passed all four.

### Fresh packaged six-plugin browser matrix

Two real Chromium sessions, fresh Single-mode loopback host, six freshly built archives. Default JVM policy: all six first-round functional restart cycles completed, no recurrence of the HTTP RequestPath ClassCastException, no browser page errors/HTTP 5xx. First GC checkpoint failed: four of six reclaimed, ApiNity and Explorer retained (cycles 2, 4); second round not run. Live heap reverse-graph inspection (non-exhaustive) found no strong root for the two retired loaders, but found soft-reference paths via host threads' Jackson 2 BufferRecycler and JavaBeans ClassInfo/ThreadGroupContext caches (Explorer FileInfoRow). No global cache clearing, JDK patch or production GC setting change. Repeat with diagnostic -XX:SoftRefLRUPolicyMSPerMB=0: both processes SUCCESS, 12/12 functional cycles, first 6/6 and final 12/12 retired loaders reclaimed with both sessions alive. Transient dynamic icon 404 responses are still logged by the probe.

Local evidence directory /tmp/pacos-148-pinned.9yaxSw contains the six source revision files, build/dependency-tree logs and artifacts; fixed.KhZKIw contains default-policy logs, heap and root analysis, and diagnostic.* contains diagnostic run logs. Full test log /tmp/pacos-148-full.log; focused /tmp/pacos-148-rest-diagnostic.log. Heap stays local and is not committed.

Recommendation: keep isolation opt-in. The real REST regression is repaired; six-plugin packaged coexistence and diagnostic unload are verified for these pins. Default-policy retention, packaging/service closure, actual active plugin Settings page retirement, Group-mode/mixed legacy-isolated acceptance, resource budgets and four-cycle-per-plugin verification remain open. No default rollout or broad dependency/pool changes before review. Kafka and Automata artifact acceptance remain outside this phase per #148 scope; the pre-existing Automata API regression is not acceptance of its full runtime.

### Automatic runtime selection

Plugin activation now inspects the archive for non-directory entries under `META-INF/pacos/lib/`. Bundled archives use the isolated runtime automatically; thin archives retain
legacy compatibility. The existing `pacos.plugin.isolated-runtimes` property can still force isolation, including rejection of thin archives. Invalid bundles fail activation
without falling back. The selected runtime is logged for each activation.
