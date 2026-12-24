# PacOS Plugin Packaging

Maven plugin implementing Isolated V2 plugin packaging (ADR-180). The `package-isolated` goal runs during `prepare-package` through `pacos-plugin-parent`.

It packages private dependencies as original JARs, excludes platform-provided artifacts and generates `META-INF/pacos/plugin-classpath.json` with dependency coordinates and SHA-256
checksums. The module is a build-time tool, not a platform runtime dependency.

## Verification

Run from the repository root:

```bash
mvn -pl pacos-plugin-packaging,pacos-plugin-parent -am install -DskipTests
python3 pacos-plugin-packaging/packaging-fixtures/verify.py
```

The fixtures verify dependency selection, archive integrity, deterministic descriptors, incremental builds and service/multi-release JAR preservation. They are local test projects
and are not published to Nexus.

See [ADR-180](../docs/adr-180-unified-plugin-packaging.md).
