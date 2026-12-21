[![Quality Gate Status](https://sonarqube.pacos.dev/api/project_badges/measure?project=PacOS&metric=alert_status&token=sqb_b1a73e4872c91df8ee63703bc6f6fcd42a876575)](https://sonarqube.pacos.dev/dashboard?id=PacOS)
[![Lines of Code](https://sonarqube.pacos.dev/api/project_badges/measure?project=PacOS&metric=ncloc&token=sqb_b1a73e4872c91df8ee63703bc6f6fcd42a876575)](https://sonarqube.pacos.dev/dashboard?id=PacOS)
[![Security Rating](https://sonarqube.pacos.dev/api/project_badges/measure?project=PacOS&metric=software_quality_security_rating&token=sqb_b1a73e4872c91df8ee63703bc6f6fcd42a876575)](https://sonarqube.pacos.dev/dashboard?id=PacOS)
[![Security Issues](https://sonarqube.pacos.dev/api/project_badges/measure?project=PacOS&metric=software_quality_security_issues&token=sqb_b1a73e4872c91df8ee63703bc6f6fcd42a876575)](https://sonarqube.pacos.dev/dashboard?id=PacOS)

# PacOS

PacOS is a web platform for Java applications built with Spring Boot and Vaadin. It provides a window-based desktop for single-user and multi-user deployments, with a setup wizard
for the initial configuration.

[Website](https://pacos.dev) · [Documentation](https://pacos.dev/docs/user) · [Docker image](https://hub.docker.com/r/pacosdev/webos) · [Plugin skeleton](https://github.com/pacos-dev/skeleton)

## Features

- **Desktop UI** with separate windows for plugin applications.
- **Runtime plugin management** with an isolated context for each plugin. Plugins can be installed, updated, or removed without restarting PacOS.
- **App Center** for discovering and installing plugins from a Maven-compatible repository or uploading them manually.
- **Automatic update checks** for system modules and plugins.

## Architecture

![PacOS Architecture](module-diagram.jpg)

The starter resolves the engine and system modules from the configured repository at startup. The engine initializes the Spring Boot application and hosts the Vaadin desktop. The
core manages the lifecycle of plugin applications, which use the interfaces in `pacos-base` to integrate with the platform.

PacOS owns the common technology stack used by plugins: the Spring Framework, Spring Boot, Spring Data, Vaadin, Hibernate, Jakarta APIs, logging, and public PacOS contracts that are present in the platform distribution. A plugin extends the platform; it supplies its own code and additional libraries that PacOS does not supply. PacOS manages versions of both shared and isolated platform libraries. Each plugin has its own Spring application context and lifecycle; the plugin class loader defines its isolated Spring classes and any additional plugin libraries. The artifact boundary follows the built platform distribution, rather than a Maven BOM entry or a dependency scope alone. See [ADR 180](docs/adr-180-unified-plugin-packaging.md) for the packaging and migration plan.

| Module                | Responsibility                                                   |
|-----------------------|------------------------------------------------------------------|
| `starter`             | Resolves system modules and launches the engine                  |
| `engine`              | Initializes and runs the Spring Boot application                 |
| `pacos-core`          | Desktop, security, and plugin lifecycle management               |
| `pacos-base`          | Plugin API and SPI                                               |
| `pacos-common`        | Shared implementations for system modules and plugins            |
| `pacos-config`        | Shared configuration, repository access, and JDBC utilities      |
| `pacos-theme`         | Shared UI theme and styling                                      |
| `pacos-bom`           | Aligns shared dependency versions                                |
| `pacos-plugin-parent` | Defines the Maven baseline for plugins                           |
| `e2e-tests`           | Exercises installation, authentication, and the plugin lifecycle |

PacOS uses HSQLDB for the core database by default. Plugins can define their own database configuration.

## Run locally

### From source

1. Use Java 21 and import the root `pom.xml` as a Maven project.
2. Run `org.pacos.core.Application` from the [engine module](engine/README.md) in your IDE.
3. Open the configured local URL and complete the setup wizard on first launch.

### With Docker

Run the published image with a persistent data volume.

```bash
docker run --rm -p 8086:8086 -v pacos-data:/pacos pacosdev/webos:latest
```

Open [localhost:8086](http://localhost:8086). The named volume stores the PacOS home directory mounted at `/pacos`. See the [starter documentation](starter/README.md) for
deployment settings.

To store the files in a specific host directory, use a bind mount. Create the host directory before running the container.

```bash
docker run --rm -p 8086:8086 \
  --mount type=bind,source=/path/to/pacos-data,target=/pacos \
  pacosdev/webos:latest
```

## Build and test

Run Maven commands from the repository root. Build the production artifacts with the `production` profile.

```bash
mvn clean install -DworkingDir=/path/to/working/dir -Pproduction
```

Run verification with the coverage profile to generate reports.

```bash
mvn clean verify -DworkingDir=/path/to/working/dir -Pcoverage-create-reports
```

### E2E Tests

End-to-end tests are opt-in. The application-level scenarios boot Spring against an isolated HSQLDB database and exercise setup, authentication, and plugin lifecycle operations.
Use the production profile for these tests.

```bash
mvn -pl e2e-tests -am -Pproduction test -Dpacos.e2e.skip=false
```

The browser scenario uses Playwright to complete setup, sign in, and install, launch, and remove a plugin through the UI. Install Chromium using
the [E2E test guide](e2e-tests/README.md), then run:

```bash
mvn -pl e2e-tests -am -Pproduction test \
  -Dpacos.e2e.skip=false \
  -Dpacos.e2e.browser=true
```

Add `-Dpacos.e2e.headed=true` to watch the browser run. SonarQube excludes this module from source analysis and coverage metrics. See the [CI/CD guide](docs/ci-cd.md) for the
Jenkins and SonarQube setup.

## Build a plugin

Start with the [plugin skeleton](https://github.com/pacos-dev/skeleton). Choose the `org.pacos:pacos-plugin-parent` version published for the PacOS release where the plugin will
run. The parent aligns Spring Boot, Vaadin, and PacOS dependencies. The host supplies the common stack at runtime; a plugin artifact contains its own code and additional runtime
libraries. Existing Legacy and Isolated V1 packaging remains supported during the V2 migration. See the [plugin parent documentation](pacos-plugin-parent/README.md) for current dependency scopes and local builds.

The skeleton organizes code under `org.pacos.plugin.<module>`.

| Package    | Contents                                |
|------------|-----------------------------------------|
| `config`   | Spring beans and database configuration |
| `backend`  | Services and persistence code           |
| `security` | Permissions and security configuration  |
| `system`   | System events and listeners             |
| `view`     | Vaadin views                            |

PacOS scans the plugin's `config` package for Spring configuration. Put static assets such as JavaScript, CSS, and images under `META-INF/resources`.

Run this in the plugin project to build the shaded JAR.

```bash
mvn clean package
```

Upload the JAR through App Center or publish the plugin artifact and metadata to a Maven-compatible repository for installation through the catalog. Once installed, open the plugin
from the desktop to verify that its UI and services load.

The skeleton generates API documentation during Maven's integration-test phase. PacOS aggregates the generated documentation at `/swagger-ui/index.html`.

## Repositories and updates

Users with plugin installation permission can add, select, and remove Maven-compatible repositories in App Center. The selected repository applies to the whole instance and
supplies the catalog, plugin details, installation artifacts, and plugin update information. The core database migration seeds the initial repository.

The starter uses `module.list.repo.url` to resolve the engine and system modules before the core database is available. The update mechanism reads `modules.json` for system modules
and `plugin.json` for plugins. When a newer version is available, the marketplace can offer the update.

## License

See [LICENSE.md](LICENSE.md).
