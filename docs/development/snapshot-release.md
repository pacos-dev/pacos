# Snapshot release

Publish all platform artifacts first, with the production build profile and
the local Maven settings containing credentials for the snapshot repository:

```bash
mvn clean deploy -Pproduction -DskipTests
```

Publish the module manifest only after the artifacts have been deployed:

```bash
mvn -pl pacos-config \
  org.apache.maven.plugins:maven-deploy-plugin:3.1.1:deploy-file@deploy-json
  
mvn -s ~/.m2/settings.xml deploy:deploy-file -DgroupId=org.pacos.info -DartifactId=module \
    -Dversion=3.9.0-SNAPSHOT -Dpackaging=json -Dfile=modules.json \
    -DrepositoryId=pacos-snapshots-repo -Durl=https://repo.pacos.dev/repository/pacos-maven-repo-snapshot
```
The manifest execution uses the Maven server ID `pacos-nexus`. The reactor
snapshot deployments use `pacos-snapshots-repo`. Jenkins supplies its
managed settings file; a local Maven invocation normally uses
`~/.m2/settings.xml`.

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
