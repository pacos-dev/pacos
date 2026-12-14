# Snapshot release

Publish all platform artifacts first, with the production build profile and
the local Maven settings containing credentials for the snapshot repository:

```bash
mvn clean deploy -Pproduction
```

Publish the module manifest only after the artifacts have been deployed:

```bash
mvn -pl pacos-config \
  org.apache.maven.plugins:maven-deploy-plugin:3.1.1:deploy-file@deploy-json
```

The manifest execution uses the Maven server ID `pacos-nexus`. The reactor
snapshot deployments use `pacos-snapshots-repo`. Jenkins supplies its
managed settings file; a local Maven invocation normally uses
`~/.m2/settings.xml`.

Install the published build with a separate working directory:

```bash
java -DworkingDir=/opt/pacos-snapshot \
  -Dmodule.list.repo.url=https://repo.pacos.dev/repository/pacos-maven-repo-snapshot \
  -Dversion=3.8.0-SNAPSHOT \
  -jar pacos-starter.jar
```

Use a snapshot-capable starter. The manifest must match the requested base
version and reference the published module coordinates. See
[starter installation instructions](../../starter/README.md) for version
selection, caching and recovery behavior.

## Verification of #107

On 2026-12-14, a fresh test installation used the published Nexus manifest
`3.8.0-20261214.142551-1` and downloaded the six real module JARs (engine
`25.3.7-20261214.141956-1`, other modules
`3.8.0-20261214.141956-1`). The starter launched the production engine,
the installer returned HTTP 200, and a headless Chromium session completed
Group provisioning and logged in to the desktop.

A separate fresh installation with no repository or version override
selected the production release manifest 3.7.0, downloaded the release
artifacts, completed the existing upgrade bridge and launched the engine.
Group provisioning and login also completed in Chromium.

Both runs used independent working directories and loopback ports. Neither
run modified a deployed PacOS instance. The published manifest and JARs
were used without local repository overlays.

Restarting the completed SNAPSHOT installation preserved the six exact JARs
(all SHA-256 hashes matched); the login endpoint returned HTTP 200 without
downloading a new build.

Final offline reactor regression: 3,341 tests passed, zero failures or
errors, 32 skipped. The automated snapshot tests additionally cover new
build selection, cache refresh, exact-version restoration and failure paths.
