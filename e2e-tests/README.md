# PacOS end-to-end tests

This module boots the real Spring application context on a random HTTP port and uses an isolated temporary working directory and file-backed HSQLDB database.

## Scenarios

- Installer configuration and persistence through Spring-managed services.
- HTTP availability of the application.
- **Browser E2E (opt-in):** completes the Group installation wizard, signs in, opens App center, installs the skeleton plugin from the isolated Maven-layout repository, verifies that the plugin starts, launches its ToDo list application, uninstalls it through Plugin management, confirms that the application disappears from Applications, then logs out and checks the protected desktop route.
- Login/logout session lifecycle at service level.
- Plugin install → uninstall → reinstall consistency for catalog and persistence at service level.
- Plugin repository integration: the test repository serves Maven metadata, plugin catalog JSON, plugin version metadata, plugin details XML, icon and JAR using the same paths as the production repository. It does not contact the live PacOS repository. When `skeleton-3.1.jar` is present in `e2e-tests/src/test/resources/test-plugins/` or at `/mnt/data/skeleton-3.1.jar`, the mock serves that artifact; otherwise it generates a small self-contained plugin JAR for CI.

The browser scenario performs the UI installation instead of the service-level installer test, so the app starts from a clean, uninstalled database. The marketplace test uses the local mock repository and is independent of the live repository.

## Local run

```bash
mvn -o -f e2e-tests/pom.xml -Dpacos.e2e.skip=false -Dpacos.e2e.browser=true test
```

with chromium

```bash
mvn -o -f e2e-tests/pom.xml -Dpacos.e2e.skip=false -Dpacos.e2e.browser=true -Dpacos.e2e.headed=true -Dpacos.e2e.slowMo=300 test
```

## Standard Maven builds

E2E tests are **skipped by default**, so ordinary commands such as `mvn test`, `mvn verify`, and the root build do not execute them. This avoids E2E side effects and long-running browser/application startup during standard local builds. The test sources are still compiled during the normal build.

## Run E2E tests without a browser

From the repository root:

```bash
mvn -f e2e-tests/pom.xml test -Dpacos.e2e.skip=false
```

The standalone module uses the Engine artifact declared in its POM. This runs the service/context tests and skips the browser-only scenario unless `pacos.e2e.browser=true` is set.

## Run the full browser E2E locally

Install Playwright Chromium once:

```bash
mvn -f e2e-tests/pom.xml -Dexec.classpathScope=test -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install chromium" org.codehaus.mojo:exec-maven-plugin:3.5.0:java
```

Run the installer → login → logout browser flow in a visible browser with slowed actions:

```bash
mvn -f e2e-tests/pom.xml test \
  -Dpacos.e2e.skip=false \
  -Dpacos.e2e.browser=true \
  -Dpacos.e2e.headed=true \
  -Dpacos.e2e.slowMo=300
```

To run Chromium headlessly, omit `-Dpacos.e2e.headed=true` or set it to `false`. To change the action delay, adjust `pacos.e2e.slowMo` (milliseconds).

The installer flow waits up to 60 seconds for UI actions and 120 seconds for navigation and plugin lifecycle transitions. Override these limits with
`-Dpacos.e2e.uiTimeoutMillis=...` and `-Dpacos.e2e.pluginTimeoutMillis=...`. Progress logs show expected steps, observed routes, and browser or HTTP errors. Playwright reports
selector and assertion details on failure.

The main Jenkins build skips E2E. If Jenkins explicitly runs the standalone module, the `jenkins-nonblocking-e2e` Maven profile keeps test failures in `target/e2e-reports` without
failing Maven. Jenkins publishes those results separately without marking the build unstable. Local E2E runs still fail on test failures.

The test class is isolated because application startup uses JVM-wide system properties and file-backed persistence.

## Packaged engine: isolated Proxy lifecycle

This opt-in probe runs the actual executable engine and separately packaged PacOS modules (the starter's `loader.path` layout), not the Spring test bootstrap. It initializes a fresh platform database on a random loopback port, persists a real API token and plugin catalog entries, verifies HTTP authorization and performs four install/uninstall cycles. It checks classloader reclamation while the platform is still running. No deployed environment is used.

From the repository root, with Java 21 and an actual bundled Proxy archive built using the `isolated-plugin-package` profile:

```bash
export PROXY_JAR=/absolute/path/to/bundled/proxy.jar
mvn -o -pl engine -am package -Pproduction -DskipTests -Dvaadin.skip=true -Dmdep.skip=true
mvn -o -pl engine -am test-compile -Dvaadin.skip=true -Dmdep.skip=true

work="$(mktemp -d)"
mkdir -p "$work/probe/org/pacos/core" "$work/runtime"
cp engine/target/test-classes/org/pacos/core/Packaged{PluginLifecycleProbe,PluginMatrix,SessionStressProbe}.class "$work/probe/org/pacos/core/"
cp engine/target/engine-25.4.0-SNAPSHOT.jar "$work/runtime/"
cp pacos-config/target/pacos-config-3.8.0-SNAPSHOT.jar \
  modules/pacos-core/target/pacos-core-3.8.0-SNAPSHOT.jar \
  modules/pacos-base/target/pacos-base-3.8.0-SNAPSHOT.jar \
  modules/pacos-common/target/pacos-common-3.8.0-SNAPSHOT.jar \
  modules/pacos-theme/target/pacos-theme-3.8.0-SNAPSHOT.jar "$work/runtime/"
(
  cd "$work"
  java -Xmx1g \
    -DworkingDir="$work/working" \
    -Dpacos.plugin.isolated-runtimes=proxy \
    -Dpacos.test.packaged.proxyJar="$PROXY_JAR" \
    -Dpacos.test.packaged.heap="$work/retained.hprof" \
    -Dloader.path="$work/probe,$work/runtime/pacos-core-3.8.0-SNAPSHOT.jar,$work/runtime/pacos-config-3.8.0-SNAPSHOT.jar,$work/runtime/pacos-base-3.8.0-SNAPSHOT.jar,$work/runtime/pacos-common-3.8.0-SNAPSHOT.jar,$work/runtime/pacos-theme-3.8.0-SNAPSHOT.jar" \
    -Dloader.main=org.pacos.core.PackagedPluginLifecycleProbe \
    -jar "$work/runtime/engine-25.4.0-SNAPSHOT.jar"
)
```

The commands reuse existing frontend build output; build the frontend normally first if the production bundle is missing. Use a fresh working directory on every run. The optional heap property writes a local live heap only on retention failure; it may contain test database or token information and should not be committed. A second diagnostic run with `-XX:SoftRefLRUPolicyMSPerMB=0` and a fresh working directory distinguishes reclaimable soft-cache retention from persistent retention. It does not change recommended production JVM settings. A browser session and UI-driven plugin download are not part of this probe.

### Real browser sessions during the packaged lifecycle

After preparing the fresh `work` directory and module artifacts as above (before launching the engine), run the opt-in browser companion in a separate JVM. Playwright Chromium must already be installed. The following uses the local Playwright 1.56.0 and Gson 2.13.2 artifacts used by the initial experiment.

```bash
browsercp="$(find "$HOME/.m2/repository/com/microsoft/playwright" -name '*-1.56.0.jar' | paste -sd: -):$HOME/.m2/repository/com/google/code/gson/gson/2.13.2/gson-2.13.2.jar"
mkdir -p "$work/browser-probe" "$work/exchange"
javac -cp "$browsercp" -d "$work/browser-probe" \
  e2e-tests/src/test/java/org/pacos/e2e/PackagedProxyBrowserProbe.java
(
  cd "$work"
  java -cp "$work/browser-probe:$browsercp" org.pacos.e2e.PackagedProxyBrowserProbe "$work/exchange" >browser.log 2>&1 &
  browserpid=$!
  trap 'kill "$browserpid" 2>/dev/null || true' EXIT
  java -Xmx1g -XX:SoftRefLRUPolicyMSPerMB=0 \
    -DworkingDir="$work/working" \
    -Dpacos.plugin.isolated-runtimes=proxy \
    -Dpacos.test.packaged.proxyJar="$PROXY_JAR" \
    -Dpacos.test.packaged.browser="$work/exchange" \
    -Dpacos.test.packaged.heap="$work/retained.hprof" \
    -Dloader.path="$work/probe,$work/runtime/pacos-core-3.8.0-SNAPSHOT.jar,$work/runtime/pacos-config-3.8.0-SNAPSHOT.jar,$work/runtime/pacos-base-3.8.0-SNAPSHOT.jar,$work/runtime/pacos-common-3.8.0-SNAPSHOT.jar,$work/runtime/pacos-theme-3.8.0-SNAPSHOT.jar" \
    -Dloader.main=org.pacos.core.PackagedPluginLifecycleProbe \
    -jar "$work/runtime/engine-25.4.0-SNAPSHOT.jar" >engine.log 2>&1 && wait "$browserpid"
)
```

The two browser contexts use real, independent Vaadin sessions in Single installation mode. Each cycle opens Proxy, closes it manually, reopens it and opens the second session's window before uninstalling. Both windows must disappear. During the first three cycles the browser also verifies the launcher is absent and Settings remains usable. In the fourth cycle it deliberately does not reopen Applications before the GC check, so a stale closed menu cannot be accidentally refreshed away. The engine fails if any retired loader remains; the browser is kept alive through the check. The initial browser regression is intentionally red for retained classloaders (see the runtime isolation audit), while the four functional cycles complete. This probe does not run as part of ordinary Maven tests.

### Six bundled plugins in the same live platform

The browser companion also supports a matrix of Proxy, ApiNity, Database, Explorer, Glogg and MockServer. Build all six archives using the isolated-plugin-package profile, including the ApiNity-owned mapper and Explorer stylesheet-handler fixes. Put exactly one bundled archive per plugin into a fresh directory, and set PROXY_JAR to the Proxy archive in that directory.

Use the same packaged-browser command above, with these changes:

```bash
export BUNDLES=/absolute/path/to/six/bundled/archives
# Add to the engine JVM invocation:
# -Dpacos.test.packaged.bundles="$BUNDLES"
# -Dpacos.plugin.isolated-runtimes=proxy,apinity,database,explorer,glogg,mockserver
```

All six start before the first browser session opens. The server verifies distinct private Spring classloaders and uses the real install, catalog and uninstall services. The browser checks the appropriate visible content for each plugin, including Explorer's address header and ApiNity's empty-project view. It opens, closes and reopens the target, opens it in the second session, then verifies removal. Where another plugin remains active it opens/closes a survivor as well, except at the collection checkpoints. Browser exceptions, HTTP 5xx and failed stylesheet requests fail the probe; dynamic icon 4xx responses are logged separately. All six are restarted once and finally removed, with collection checks for six and twelve retired loaders respectively. The browser stays alive during both GC checks. The test data is a fresh Single-mode workspace, not a full business-feature acceptance suite. Optionally add the migrated Automata bundled archive to the same directory. Use a platform build containing the new AutomationPluginListener API and an Automata build against that API. Set `-Dpacos.plugin.isolated-runtimes=proxy,apinity,database,explorer,glogg,mockserver,automata`. The matrix detects Automata and runs it last in each round. The browser creates a temporary workspace through the actual chooser, checks the workbench, and verifies both windows disappear on uninstall. Collection checkpoints are then 7 and 14 retired loaders. The scenario-execution and external custom-form workflows are not covered by this browser probe.


### Session executor saturation and plugin lifecycle (#161)

Use the same fresh packaged-engine/browser setup with the actual Proxy and Database archives. Compile both browser probe classes:

```bash
export DATABASE_JAR=/absolute/path/to/bundled/database.jar
javac -cp "$browsercp" -d "$work/browser-probe" \
  e2e-tests/src/test/java/org/pacos/e2e/PackagedProxyBrowserProbe.java \
  e2e-tests/src/test/java/org/pacos/e2e/PackagedSessionStressBrowserProbe.java
# In the browser JVM command, replace the main class with:
# org.pacos.e2e.PackagedSessionStressBrowserProbe
# In the engine JVM command, add:
# -Dpacos.test.packaged.sessionStressJar="$DATABASE_JAR"
# -Dpacos.plugin.isolated-runtimes=proxy,database
# Do not pass pacos.test.packaged.bundles.
```

The test stages both plugins, initializes 24 independent Chromium contexts and disconnects them (four with a Database window), then opens Database in eight other live contexts. Half the live clients minimize Database; all keep its launcher search open. The server deliberately fills all ten workers and twenty queue slots of the existing VaadinTaskExecutor using test-only latch tasks, confirms rejection, initiates lifecycle shutdown, and releases the blockers after one second in SHUTDOWN. Two stop/restart cycles and a final uninstall must succeed, including Hikari/context shutdown, catalog/archive removal on uninstall, disappearance and reappearance of the launcher tile without reopening the modal, and a working Proxy survivor. Both processes must report SUCCESS. No change to production executor sizes or JVM settings. Run again without the isolation-selection property to exercise legacy runtime mode. The test uses a fresh Single-mode environment and does not cover every desktop component or prove an absolute bound for all Vaadin access tasks.


## Browser acceptance against a deployed release candidate

The deployed browser scenarios exercise a running PacOS binary rather than starting
another Spring context. Run them only against dedicated, disposable Group and Personal
fixtures. The Personal fixture must have the default example collection and sample
variables. The Group fixture must have an existing test administrator. Do not use
production or a shared instance.

With Playwright Chromium installed and the synthetic Group credentials provided via
environment variables `PACOS_E2E_LOGIN` and `PACOS_E2E_PASSWORD`:

```bash
mvn -f e2e-tests/pom.xml test \
  -Dtest=DeployedGroupE2ETest,DeployedPersonalE2ETest \
  -Dpacos.e2e.skip=false \
  -Dpacos.e2e.browser=true \
  -Dpacos.e2e.deployed.group.url=http://localhost:18092 \
  -Dpacos.e2e.deployed.personal.url=http://localhost:18089
```

Set either URL independently to run only its corresponding test class. Both classes
are skipped by default when their URL is absent. The Group test performs 12 independent
login/window/logout cycles; Personal performs 20 independent desktop/launcher cycles
and checks variable creation, update, explicit save and deletion across browser
contexts. Override the cycle count with `-Dpacos.e2e.deployed.cycles=N`. The variable test
uses a unique synthetic name and removes its own row, without deleting sample entries.
No credentials, browser storage, reports or live fixture state belong in Git.

For the editor and Settings scenarios, use a dedicated disposable Personal
fixture containing Global, Example collection and Clone Example collection.
The tests close open editor tabs, temporarily change the maximum open tab
limit and restore the original limit.

```bash
mvn -f e2e-tests/pom.xml test \
  -Dtest=DeployedEditorE2ETest \
  -Dpacos.e2e.skip=false \
  -Dpacos.e2e.browser=true \
  -Dpacos.e2e.deployed.editor.url=http://localhost:18089
```

The installer regression requires a fresh, **uninstalled** disposable fixture.
It deliberately provisions the fixture with generated test credentials and
verifies login in a new browser context. Recreate the fixture's volume before
repeating this test; do not point it at an existing installation.

```bash
mvn -f e2e-tests/pom.xml test \
  -Dtest=DeployedInstallerE2ETest \
  -Dpacos.e2e.skip=false \
  -Dpacos.e2e.browser=true \
  -Dpacos.e2e.deployed.installer.url=http://localhost:18093
```

### Deployed platform lifecycle stress

Use a disposable Personal fixture with Database and Glogg running.
The scenario exercises the platform's plugin lifecycle and session
notification convergence, not plugin business operations. It stops
and restarts Database and checks that active clients see the change
while Glogg remains available.

```bash
mvn -f e2e-tests/pom.xml test \
  -Dtest=DeployedPluginStressE2ETest \
  -Dpacos.e2e.skip=false \
  -Dpacos.e2e.browser=true \
  -Dpacos.e2e.deployed.stress.url=http://localhost:18089
```

Defaults: 90 disconnected sessions and 8 active clients. Override via
`pacos.e2e.deployed.disconnected` and `pacos.e2e.deployed.active`.

### Concurrent Personal browser sessions

Run on a disposable installed Personal fixture with the welcome guide available.
Each worker owns its Playwright instance and browser; each cycle uses a new
browser context, opens and closes Settings, reloads the desktop and checks for
JavaScript errors. Defaults are two workers and 20 cycles per worker.
Increase workers only when adequate memory is available.

```bash
mvn -f e2e-tests/pom.xml test \
  -Dtest=DeployedPlatformConcurrencyE2ETest \
  -Dpacos.e2e.skip=false \
  -Dpacos.e2e.browser=true \
  -Dpacos.e2e.deployed.personal.url=http://localhost:18089 \
  -Dpacos.e2e.deployed.workers=2 \
  -Dpacos.e2e.deployed.cycles=20
```

### Deployed Credential Vault regression

Credential Vault CRUD uses a disposable Personal fixture. The test creates a
unique private Basic Auth credential, verifies metadata persistence and that
the password input is blank when editing, updates metadata and removes the
synthetic credential. It uses no real external credential.

```bash
mvn -f e2e-tests/pom.xml test \
  -Dtest=DeployedCredentialVaultE2ETest \
  -Dpacos.e2e.skip=false \
  -Dpacos.e2e.browser=true \
  -Dpacos.e2e.deployed.vault.url=http://localhost:18089
```

### Group Credential Vault access regression

Use a disposable installed Group fixture with an existing administrator and
a separate ordinary registered member without ROOT or credential management
permissions. The test creates a unique temporary role, assigns it to the member,
enables Settings and Credentials visibility for that role, and creates a synthetic
private credential. Independent member sessions verify denial, ACCESS, MANAGE,
revocation and shared visibility. The test removes its credential and role
assignment and deletes the temporary role. It reuses the supplied accounts.

Supply administrator credentials via the existing `PACOS_E2E_LOGIN` and
`PACOS_E2E_PASSWORD` environment variables, and member credentials via
`PACOS_E2E_MEMBER_LOGIN` and `PACOS_E2E_MEMBER_PASSWORD`. Never commit credentials
or run this test against production.

```bash
mvn -f e2e-tests/pom.xml test \
  -Dtest=DeployedCredentialVaultAccessE2ETest \
  -Dpacos.e2e.skip=false \
  -Dpacos.e2e.browser=true \
  -Dpacos.e2e.deployed.vault.group.url=http://localhost:18092
```

This checks the deployed UI authorization matrix, not direct service-level
authorization or credential use by plugins.

### Deployed plugin lifecycle

Use a disposable installed Personal fixture with the Glogg catalog entry
available but not installed. This scenario installs, disables, enables and
uninstalls Glogg, verifying the launcher and window state. Do not run it
against a shared or production instance.

```bash
mvn -f e2e-tests/pom.xml test \
  -Dtest=DeployedPluginLifecycleE2ETest \
  -Dpacos.e2e.skip=false \
  -Dpacos.e2e.browser=true \
  -Dpacos.e2e.deployed.plugin.url=http://localhost:18089
```
