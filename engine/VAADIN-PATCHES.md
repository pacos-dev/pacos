# Vaadin Flow classloader-retention patches

Reviewed baseline: **Vaadin Flow 25.4.1** (PacOS 3.9.0). The four classes below are maintained copies of upstream Flow sources, not plugin APIs.

## Why the engine overrides Flow

PacOS keeps the engine and Vaadin service alive while individual plugins are stopped, updated or uninstalled. A retired plugin classloader must become eligible for garbage
collection once its components and other resources are released. A host-owned static cache or service listener holding a plugin class (directly or through reflection metadata) can
prevent that even after the plugin is closed.

The engine supplies classes with the original fully qualified names under `src/main/java/com/vaadin/flow`. They are compiled into the engine application classes and take precedence
over the corresponding classes in the bundled Flow libraries. This is a classpath override, not Maven relocation or a separate Vaadin instance per plugin. Preserve upstream package
names, binary compatibility and Apache license headers.

## Override inventory

| Class (relative to `com.vaadin.flow`)                                                                           | Upstream artifact | Retention mechanism addressed                                                        |
|-----------------------------------------------------------------------------------------------------------------|-------------------|--------------------------------------------------------------------------------------|
| [component.internal.ComponentMetaData](src/main/java/com/vaadin/flow/component/internal/ComponentMetaData.java) | flow-server       | Service-destroy listeners retaining component metadata                               |
| [component.internal.UIInternals](src/main/java/com/vaadin/flow/component/internal/UIInternals.java)             | flow-server       | Static strong set of component classes warned about missing dependencies             |
| [data.binder.BeanPropertySet](src/main/java/com/vaadin/flow/data/binder/BeanPropertySet.java)                   | flow-data         | Static reflection/property metadata cache keyed by bean class                        |
| [internal.JacksonCodec](src/main/java/com/vaadin/flow/internal/JacksonCodec.java)                               | flow-server       | Shared Jackson serializer/type caching when encoding direct component/DOM references |

### ComponentMetaData — dependency metadata lifetime

Upstream `getDependencyInfo(VaadinService)` caches dependency metadata in a ConcurrentHashMap per service and registers a service-destroy callback capturing the metadata instance.
A long-lived service can consequently retain metadata and its component class after plugin retirement.

PacOS replaces the map with one lazily initialized DependencyInfo per metadata instance. The synchronized getter retains its original signature and requires a non-null service, but
dependency discovery no longer depends on the service and no service-destroy callback is registered. Annotation discovery (including recursive @Uses) remains intact. Metadata can
be reused across services and rebuilt after reflection-cache invalidation.

### UIInternals — dependency warning deduplication

Upstream `warnedAboutDeps` is a static ConcurrentHashMap-backed set of component classes. Every recorded class is strongly reachable from the host, potentially pinning a retired
plugin loader.

PacOS uses a synchronized set backed by WeakHashMap. Warning deduplication remains effective while the class is alive, without making the warning registry its owner. The rest of
the UI lifecycle, including pending JavaScript invocation ownership and detach cleanup, follows upstream Flow 25.4.1; those mechanisms are not additional PacOS retention patches.

### BeanPropertySet — Binder reflection cache

Upstream `INSTANCES` is a static ConcurrentMap keyed by InstanceKey, which includes the bean class. Cached property definitions also contain reflective metadata. Merely weakening
map keys would not necessarily help if values refer back to the class.

PacOS uses ClassValue<ConcurrentMap<InstanceKey<?>, BeanPropertySet<?>>>. Both get overloads select the cache associated with the bean class before looking up the property
configuration. Reflection results remain cached per class and configuration, while the cache lifetime follows the bean class rather than a global strong map. Independent copies,
nested property lookup, filtering, records and serialization behavior are preserved.

### JacksonCodec — direct DOM reference encoding

Upstream `encodeWithTypeInfo` routes ordinary objects through the Jackson tree conversion path. Passing a plugin-defined Component directly can cause the shared mapper to cache its
concrete type or serializer.

PacOS handles Component and DOM Node<?> before generic tree conversion. Components are converted to their element; attached nodes produce the existing protocol object with the
integer `@v-node` ID, and detached nodes produce JSON null. This avoids mapper introspection for direct DOM references without changing their client-side representation. Return
channels, JS functions/snippets, ordinary POJOs and nested object serialization retain their existing paths. This is not a general solution for all Jackson caches or arbitrary
plugin POJOs.

## Verification and maintenance

Existing regression tests under `src/test/java`:

- `org.pacos.core.VaadinMetadataPatchTest`: reviewed Flow version, engine class origin, cross-service reuse, absence of new service-destroy listeners, reflection-cache
  invalidation. Optional four-cycle GC probes keep the service alive: enable with `-Dpacos.test.vaadinMetadata.gc=true`; the real Proxy artifact probe uses
  `-Dpacos.test.pluginIsolation.proxy.jar=/absolute/path/to/proxy.jar`.
- `org.pacos.core.VaadinBeanPropertySetPatchTest`: engine class origin and Binder property semantics, including nested lookup, filtering and serialization.
- `org.pacos.core.VaadinUiRetentionPatchTest`: reviewed Flow version, engine origin for UIInternals and JacksonCodec, attached/detached DOM reference compatibility.
- `org.pacos.core.JacksonCodecTest`, `com.vaadin.flow.component.internal.UIInternalsTest` and `UIInternalsDependencyTest`: codec protocol and UI behavior regression coverage.

Run the engine tests using the repository Maven build with its required reactor dependencies. On every Flow upgrade:

1. Obtain the exact resolved flow-server and flow-data source JARs. Compare all four local files against the matching upstream sources; do not simply change the version assertion.
2. Check whether upstream has fixed each retention path. Remove an override only after equivalent behavior and classloader collection are verified; otherwise reapply the smallest
   necessary patch to the new upstream source.
3. Review public and package-private signatures, internal callers, client protocol and class loading precedence. Verify the packaged engine actually loads the intended
   implementations, not only the IDE/test classpath.
4. Run the regression tests and optional GC probes, then repeat plugin install/start/stop/update/uninstall with active UI sessions and inspect retained classloaders and GC roots.
   Distinguish strong retention from weak references and legitimate live session ownership.
5. Update this inventory and the reviewed-version assertions. Preserve upstream copyright and license notices.

These overrides eliminate specific host-to-plugin retention paths; they do not guarantee unloading while plugin threads, listeners, sessions, application caches or other strong
references remain alive. GC timing is nondeterministic.

## Provenance

The patches were introduced in the isolation work (`276b3f38`) and rebased onto Flow 25.4.0 in `1ac3ae3c`. Subsequent quality-gate changes include `cc672a42`, `316356a7` and
`5a6e2b67`. The inventory above was checked against the actual Flow 25.4.0 Maven source JARs and the PacOS main sources, rather than inferred from the presence of copied classes.
Formatting, Sonar suppressions and equivalent syntax refactoring are not separate retention mechanisms.

For 25.4.1, the four upstream source files were compared against 25.4.0. Only UIInternals changed; its view-transition flag and accessors were incorporated while preserving the
PacOS weak-reference patch.
