package org.pacos.core.npmcomponents;

import com.vaadin.flow.component.dependency.NpmPackage;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.pacos.core.ConfigView;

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
        var config = versions(ConfigView.class);
        engine.forEach((name, version) -> assertEquals(version, config.get(name), name));
        assertTrue(engine.values().stream().allMatch(version -> version.matches("\\d+\\.\\d+\\.\\d+")));
    }

    private static Map<String, String> versions(Class<?> type) {
        return Arrays.stream(type.getAnnotationsByType(NpmPackage.class))
                .collect(Collectors.toMap(NpmPackage::value, NpmPackage::version));
    }
}
