## About
The pacos-starter.jar file is a runnable Java application responsible for initializing the Coupler system. 
Once launched, the latest version of the Coupler will be downloaded and run.

After starting the engine, open the browser page with the host address and configured port. 
Locally it will be "http://localhost:8086" for the default configuration

The first launch will trigger the installation mode, where you can configure the basic application settings.
## Requirements
PacOS requires Java 21.

## Optional parameters JAVA_OPTS

| property               | Defalt value                                                                    | Description                                                                                       |
|------------------------|---------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------|
| -DworkingDir           | win -{userHome}/.pacos<br/>OS - /opt/.pacos<br/>Linux - /usr/local/.pacos | The installation directory where all resources <br/>including library, logs and db will be placed |
| -DserverPort           | 8086                                                                            | The port on which the Coupler will be launched                                                    |
| -Dmodule.list.repo.url | https://repo.pacos.dev/repository/pacos-maven-repo                         | The repository address from which PacOS modules will be downloaded                                      |
| -Dplugin.list.repo.url | https://repo.pacos.dev/repository/pacos-maven-repo                         | The repository address from which Coupler plugins will be downloaded                              |
| -Dversion              | ---                                                                             | Optional platform version for initial installation; a SNAPSHOT base version is resolved using Maven metadata                                      |

## Run command on standalone version

`{JAVA_HOME}/java -jat pacos-starter.jar`

## Example configuration with property
`{JAVA_HOME}/java -jar pacos-starter.jar -DworkingDir=/opt/pacos -DserverPort=8080`
## Install a development snapshot

The default module repository continues to select the latest stable release.
Point the starter at the dedicated snapshot-only repository to install the
newest development build without a version argument:

```bash
java -DworkingDir=/opt/pacos-snapshot \
  -Dmodule.list.repo.url=https://repo.pacos.dev/repository/pacos-maven-repo-snapshot \
  -jar pacos-starter.jar
```

Add `-Dversion=3.8.0` before `-jar` to select that base version.
The starter resolves the Maven timestamp and build number automatically.
A repository containing both releases and snapshots selects its release by
default; use an explicit SNAPSHOT version to select a development build.
The configured repository must supply the entire module manifest, including
the engine and referenced JARs. No fallback repository is used.

The exact resolved system build and JAR coordinates are persisted. Restart
uses those coordinates, not the latest snapshot. Missing JARs are restored
using their pinned versions; if the repository has removed the build, restore
fails rather than silently replacing it. The existing update mechanism checks
for newer builds; an explicitly requested SNAPSHOT base stays on that line,
while repository-only selection follows the latest snapshot base. Automatic
major-version updates remain disabled. Snapshot selection and installation
are logged; snapshots are not recommended for production.

## Docker

### Build process
- Create prod version: mvn install -Pproduction -DskipTests
- Edit core/Dockerfile about version
- Build docker image: `docker build -t pacos .`
- Run docker:
  `docker run --mount type=bind,source=C:/pacos,target=/pacos -ti -p 8090:8086 pacos  JAVA_OPTS="-Dproperty=xxx"`
- Run podman:
  `podman run pacos/webos -p 8092:8086 JAVA-OPTS="-Dmodule.list.repo.url=http://127.0.0.1:8081/repository/pacos-maven-repo"`
- You can launch app on localhost:8090

###  Prepare multiplatform docker image
- Install docker-buildix that allows build image for amd64
  `brew install docker-buildx
  mkdir -p ~/.docker/cli-plugins
  ln -sfn "$(brew --prefix)/opt/docker-buildx/bin/docker-buildx" \
  ~/.docker/cli-plugins/docker-buildx`
- Run colima in arch64
  `colima start --arch aarch64`
- Pull image
- `docker pull mcr.microsoft.com/openjdk/jdk:21-ubuntu`
- Login to docker
- `docker login`
- `docker context use colima`
- Build image for amd64
  `docker buildx build \
  --platform linux/amd64,linux/arm64 \
  --pull \
  -t docker.io/pacosdev/webos:latest \
  --push .`
### Push to remote hub

- `docker login` or `podman login docker.io`
- `docker tag pacos pacosdev/webos:<tag>`
- `docker push pacosdev/webos:<tag>`
  