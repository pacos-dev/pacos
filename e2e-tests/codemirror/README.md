# CodeMirror compatibility probe (#166)

This opt-in browser probe uses the actual shared `editor.js` and theme CSS, with the exact direct npm versions declared by the Java components. It resolves a clean npm graph in a disposable directory and rejects duplicated state/view packages. It does not change the project's Vaadin-generated package files or any deployed PacOS instance.

## Run

Requires Node/npm and Playwright's browser binaries (with their system dependencies):

```bash
npx playwright@1.56.0 install chromium firefox
bash e2e-tests/codemirror/run.sh
```

Select a browser using `PACOS_CM_BROWSERS=chromium` (or `firefox`, `webkit`). On Linux, missing WebKit libraries may require explicit system package installation; the probe does not install system packages.

The test covers multiple editor instances, document/shadow-root mounting, syntax styling, server value changes, keyboard acceptance of a static suggestion, variable completion after changing language, reparenting across roots, actual detach/destroy, restored selection, keyboard undo, dynamic completion, stale responses and static fallback. The fixture pins Lit, esbuild and Playwright independently of the platform production bundle. The tested npm graph is not a production Vaadin lockfile.

## Optional asynchronous completion API

Existing static completion and variable scopes remain unchanged. Plugins may register a component-scoped provider through `NativeCodeMirror.withCompletionProvider(CompletionProvider)`.

The provider receives the document, UTF-16 cursor offset and explicit invocation flag. It returns a CompletionStage containing the replacement range and shared CompleteBean items. The provider must return promptly and own its execution and cancellation policy. No SQL parsing or database access belongs in the platform editor.

Automatic requests are debounced by 200 ms. The server bounds document size to 262144 UTF-16 units, result count to 100 and response wait to two seconds. Invalid, failed or timed-out responses fall back to existing static suggestions. Superseded requests and detached editors reject late results. Removing the provider restores static-only completion.

## Remaining release acceptance

A clean Vaadin production build must establish its own resolved dependency graph, and deployed browser tests must exercise the actual Database, ApiNity and MockServer editors, dialogs, shortcuts, clipboard, light/dark theme, dirty-tab switching and plugin lifecycle. The isolated fixture deliberately does not claim to validate Vaadin's overlay behavior, server-side value synchronization or classloader lifecycle.

### Real Vaadin RPC and Push

Run from the repository root with a disposable working directory:

```sh
fixture_dir=$(mktemp -d)
mvn -pl e2e-tests -am -DworkingDir="$fixture_dir" \
  -Dtest=CompletionRpcE2ETest -Dpacos.e2e.skip=false \
  -Dpacos.e2e.completion=true -Dsurefire.failIfNoSpecifiedTests=false test
```

The test-only Spring Boot application uses a random port and Vaadin Push.
Chromium requests a completion through the actual Vaadin RPC bridge, receives
the delayed provider result, and accepts the suggestion in CodeMirror.
