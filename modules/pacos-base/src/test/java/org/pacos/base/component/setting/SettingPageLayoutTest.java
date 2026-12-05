package org.pacos.base.component.setting;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.pacos.base.window.shortcut.ShortcutType;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SettingPageLayoutTest {

    @Test
    void whenDefaultPageThenCleanAndCloseAllowed() {
        var page = page(false);
        var states = new ArrayList<Boolean>();

        page.addUnsavedChangesListener(states::add);

        assertFalse(page.hasUnsavedChanges());
        assertTrue(page.requestPageClose().toCompletableFuture().join());
        assertEquals(List.of(false), states);
    }

    @Test
    void whenDirtyPageHasNoResolutionPolicyThenRejectClose() {
        var page = page(true);
        var states = new ArrayList<Boolean>();

        page.addUnsavedChangesListener(states::add);

        assertTrue(page.hasUnsavedChanges());
        assertFalse(page.requestPageClose().toCompletableFuture().join());
        assertEquals(List.of(true), states);
    }

    private SettingPageLayout page(boolean dirty) {
        return new SettingPageLayout() {
            @Override
            public boolean hasUnsavedChanges() {
                return dirty || super.hasUnsavedChanges();
            }

            @Override
            public void onShortCutDetected(ShortcutType shortcutType) {
            }
        };
    }
}
