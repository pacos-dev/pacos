# Snapshot release

Publish all platform artifacts first, with the production build profile and
the local Maven settings containing credentials for the snapshot repository:

```bash
mvn clean deploy -Pproduction -DskipTests
```

Publish the module manifest only after the artifacts have been deployed:

```bash
sh scripts/deploy-manifest.sh
```

The script selects the repository and server ID from the module's
distribution management based on its version. Jenkins supplies its managed
settings file; local Maven uses `~/.m2/settings.xml`.

Install the published build with a separate working directory:

```bash
java -DworkingDir=/opt/pacos-snapshot \
  -Dmodule.list.repo.url=https://repo.pacos.dev/repository/pacos-maven-repo-snapshot \
  -Dversion=3.9.0-SNAPSHOT \
  -jar pacos-starter.jar
```

Use a snapshot-capable starter. The manifest must match the requested base
version and reference the published module coordinates. See
[starter installation instructions](../../starter/README.md) for version
selection, caching and recovery behavior.
