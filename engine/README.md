# engine
The engine module is a fat JAR that packages all essential libraries and resources required to run the application. It includes foundational frameworks such as Spring, Hibernate, and Vaadin, alongside production-ready, precompiled frontend code. The engine module serves as the core runtime environment, managing backend and frontend interactions and ensuring seamless execution within the PacOS system.
###### Call `mvn clean package` to build fatJar
### Key Components
#### - Spring and Hibernate: 
Provides the core functionality for dependency injection, transaction management, and ORM (Object-Relational Mapping), enabling efficient backend operations and database interactions.
#### - Vaadin Framework: 
Delivers a rich UI experience with precompiled frontend resources tailored for production, allowing fast and responsive user interfaces.
#### - Production-Optimized frontend: 
All frontend code is precompiled for production, ensuring optimal performance and reduced load times.
### Execution
The engine module is launched by the starter module, which handles initialization and configuration. The engine module, once started, runs as the primary application environment, supporting the following functions:

Hosting backend services and handling database operations through Spring and Hibernate.
Serving the frontend interface powered by Vaadin.
Managing system dependencies and executing the core application logic as directed by the PacOS system.
### Usage
To run the application:

Start the `starter` module, which will automatically initialize and launch the engine, 
or via IDE run `org.pacos.core.Application.main`
Ensure that the configuration and dependencies are set up as per the pacos-config guidelines.
### Deployment
The engine module is optimized for production environments, with all libraries and resources consolidated into a single JAR for streamlined deployment and simplified dependency management.

### Vaadin Flow overrides

The engine maintains targeted Flow class overrides to prevent retired plugin classloaders from being retained by the shared runtime.
See [Vaadin Flow classloader-retention patches](VAADIN-PATCHES.md) for the inventory, upstream differences and upgrade procedure.

### Shared JVM scheduler initialization

Before starting Spring, the engine initializes the Java 21 CompletableFuture delay scheduler in the host context. Its lazily created daemon thread can otherwise inherit an isolated
plugin's access control context and retain its classloader after uninstall. This initialization does not replace plugin-owned executor shutdown or cancellation of pending plugin
tasks. The regression test uses separate JVM processes to avoid interference from previously initialized schedulers.

### Netty JFR classloader retention

Before starting Spring, the engine sets `io.netty.jfr.enabled=false` unconditionally. Netty 4.2 allocator JFR listeners can remain registered in the JVM-wide recorder before JFR
initialization, retaining both the private Netty classloader and the calling plugin access control context after uninstall. This disables Netty JFR integration, not JVM-wide Flight
Recorder. The property must be set before Netty initializes; changing it later does not remove existing listeners. A JVM restart is required when upgrading an already affected
process.
