# Browser clipboard contract (#145)

The UI-owned `ClipboardManager` is exposed through
`UISystem.getCurrent().getClipboardManager()`. Invoke the operation directly
from the user action under the owning Vaadin UI lock. Do not block on its
future and do not dispatch the initial browser request from a worker thread.

```java
UI ui = UI.getCurrent();
UISystem.getCurrent().getClipboardManager().writeClipboard(text)
        .whenComplete((ignored, failure) -> ui.access(() -> {
            // Report the confirmed result to the user.
        }));
```

For standard success/error notifications, reusable components and plugins
can use `ClipboardActions.copy(text, successMessage)` from pacos-common.
The helper uses the shared manager and only reports success after
confirmation. Use the raw future when the consumer needs additional
component-lifecycle or domain checks.

- `writeClipboard(String)` completes normally only on confirmed browser
  success. Denial, unavailable Clipboard API, transport errors, timeout and
  loss of the UI complete the future exceptionally.
- Read retains its original `CompletableFuture<String>` contract and
  2,000 UTF-16 code-unit inbound limit, checked in both browser and server.
  Writes do not use that inbound limit, so consumers may copy long JSON or
  other literal text.
- Each request has an independent Vaadin promise callback. A five-second
  timeout or manager detach releases pending operations. Late replies cannot
  change an already settled future. A timeout does not undo a browser write
  that was already executed.
- Clipboard content and browser error details are not logged by the manager.
  Permission checks and domain decisions about what data may be copied remain
  the responsibility of the calling feature.
- No fallback bypasses browser permission, secure-context or user-gesture
  requirements.

## Consumers

PacOS editable grids, legacy parameter/variable copy events and Variable
Playground now use the shared manager. The grid retains focus, revision and
detach checks when pasting. Existing parameter/variable paste consumers
continue to use `readClipboard()`.

ApiNity request JSON export currently uses a separate JavaScript write on its
PacOS 3.7 dependency. Migrate it to this contract when moving that plugin to
3.8, keeping its configuration authorization and secret-disclosure warning.
Proxy listener endpoint copy (plugin-proxy#10) is the original motivating
use case; the platform contract is now available without any Proxy-specific
logic. No plugin repository is modified by this issue.

## Verification

Unit tests exercise response correlation, success, browser rejection,
transport failure, timeout, UI detach, inbound bounds and notification timing.
The opt-in `ClipboardBrowserE2ETest` runs the actual bridge scripts in
Chromium with a secure test origin, including a denying Permissions-Policy.
It tests the browser promises independently of the Vaadin RPC transport.

Run from the root (with Playwright Chromium installed):

```bash
mvn -o -pl e2e-tests -am test -Dpacos.e2e.skip=false \
  -Dpacos.e2e.browser=true -Dtest=ClipboardBrowserE2ETest \
  -Dsurefire.failIfNoSpecifiedTests=false
```
