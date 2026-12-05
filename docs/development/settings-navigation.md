# Settings navigation API

Implement `SettingTab.getId()` with a stable, globally unique identifier (for example `my-plugin.settings.connection`). The default is the implementation class name. Do not rely on translated titles.

From a plugin running in the current UI:

```java
UISystem.getCurrent().openSettings("my-plugin.settings.connection");
UISystem.getCurrent().openSettings(SettingTabId.SYSTEM_UPDATE.getId());
```

The API publishes `ModuleEvent.OPEN_SETTINGS` with an `OpenSettingsRequest`. The desktop checks permissions, opens or restores Settings, clears the search filter and selects the requested visible page. Existing page content is reused. Missing or ambiguous identifiers are rejected. The event does not grant permission to execute operations.

The overload accepting a source window closes it after permission and target validation, before opening or restoring Settings to avoid strict modal blocking. The request belongs to the current UI.
