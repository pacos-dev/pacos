# Editor tab persistence

TabSheetStateStore is an independent platform service, not part of WorkbenchStateStore. It stores a versioned JSON envelope per authenticated user, plugin, sheet and optional scope. It does not store document contents, drafts, credentials or domain objects.

## Opt in

Configure a fresh PacosEditorTabSheet before opening default documents, after domain services and authorization are available:

```java
CompletionStage<Boolean> restored = tabs.enablePersistence(
        store,
        new TabSheetStateKey("example-plugin", "editor"),
        1,
        String.class,
        (currentKey, document) -> Optional.of(pathOf(document)),
        (tabId, path) -> resolveReadableDocument(tabId, path));
```

The runtime supplies a plugin-bound TabSheetStateStore. A standalone application without the platform service can omit this configuration. The plugin decides the restoration metadata type and validates resource access when restoring. An empty capture excludes an ephemeral document. An empty resolver result skips an unavailable document. Tab IDs are independent of metadata; the resolver may use tabId to construct unique document keys for separate tabs displaying the same resource.

For larger workspaces, use the overload accepting a one-time bulk preparation callback and a capture callback receiving the current registry key. Resolve only authorized resources in the callback, release prefetched data after the returned stage completes, and return an empty resolver result only for genuinely unavailable resources. A failed preOpen or duplicate resolved key suspends persistence rather than overwriting the stored snapshot. The registry key is authoritative after Save As or rename.

Guest sessions never read or write persisted state, including layout and view preferences in Workbench. The editor binding and Workbench factory also skip store calls for guests. The editor binding rejects persistence from a workspace whose authenticated session owner changed. Keep temporary UI state in memory only.

The returned stage reports whether restoration completed. A missing snapshot is a successful empty restore. Do not initialize a default tab before restoration completes. Failed reads, unsupported versions and optimistic conflicts must not overwrite previously stored state.

The shared component captures on detach and before accepted workspace close clears the registry. Definitive dispose also checkpoints a stable live workspace. Minimize/reattach does not reconstruct the live tabs. Use checkpointState() for an explicit checkpoint. No per-keystroke database writes. An abrupt shutdown or an in-progress operation at detach may leave the last successfully checkpointed state.

## Reference integration

Variables uses UserVariableDocumentKey as metadata, resolves only collections available in the current user's navigation grid, and stores neither variable values nor editor buffers.

## Migration

Preserve existing domain-owned history and draft recovery. Import legacy presentation state only when the new state is absent, not when it is intentionally empty. Avoid dual writers. Do not delete legacy data until migration has been verified.
