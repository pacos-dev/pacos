package org.pacos.core.npmcomponents;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

import com.vaadin.flow.component.dependency.NpmPackage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NativeCodeMirrorTest {

    @Test
    void whenConstructorThenClassIsInitialized() {
        assertDoesNotThrow(NativeCodeMirror::new);
    }

    @Test
    void whenResolveFrontendDependenciesThenMatchPinnedPluginEditorPackages() {
        Map<String, String> engine = versions(NativeCodeMirror.class);
        Map<String, String> api = versions(org.pacos.base.component.editor.NativeCodeMirror.class);

        assertEquals(api, engine);
        assertTrue(engine.values().stream().allMatch(version -> version.matches("\\d+\\.\\d+\\.\\d+")));
    }

    private static Map<String, String> versions(Class<?> type) {
        return Arrays.stream(type.getAnnotationsByType(NpmPackage.class))
                .collect(Collectors.toMap(NpmPackage::value, NpmPackage::version));
    }
}
