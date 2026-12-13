package org.pacos.base.component.icon;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacosIconTest {

    @Test
    void whenUserSettingIconThenGetUrlReturnsCorrectPath() {
        assertEquals("img/icon/user_setting.png", PacosIcon.USER_SETTING.getUrl());
    }

    @Test
    void whenAlertIconThenGetUrlReturnsCorrectPath() {
        assertEquals("img/icon/alert.png", PacosIcon.ALERT.getUrl());
    }

    @Test
    void whenVariableIconThenGetUrlReturnsCorrectPath() {
        assertEquals("img/icon/variable.png", PacosIcon.VARIABLE.getUrl());
    }

    @Test
    void whenUploadIconThenGetUrlReturnsCorrectPath() {
        assertEquals("img/icon/upload.png", PacosIcon.UPLOAD.getUrl());
    }

    @Test
    void whenQuestionIconThenGetUrlReturnsCorrectPath() {
        assertEquals("img/icon/question.png", PacosIcon.QUESTION.getUrl());
    }

    @Test
    void whenWebIconThenGetUrlReturnsCorrectPath() {
        assertEquals("img/icon/web.png", PacosIcon.WEB.getUrl());
    }

    @Test
    void whenSettingsIconThenGetUrlReturnsCorrectPath() {
        assertEquals("img/icon/settings.png", PacosIcon.SETTINGS.getUrl());
    }

    @Test
    void whenPowerOffIconThenGetUrlReturnsCorrectPath() {
        assertEquals("img/icon/power_off.png", PacosIcon.POWER_OFF.getUrl());
    }

    @Test
    void whenLogoutIconThenGetUrlReturnsCorrectPath() {
        assertEquals("img/icon/logout.png", PacosIcon.LOGOUT.getUrl());
    }


    @Test
    void whenNoImageIconThenGetUrlReturnsCorrectPath() {
        assertEquals("img/icon/noimage.png", PacosIcon.NO_IMAGE.getUrl());
    }

    @ParameterizedTest
    @EnumSource(PacosIcon.class)
    void whenIconIsDeclaredThenImageFileExistsInThemeResources(PacosIcon icon) {
        Path themeResources = Path.of("..", "pacos-theme", "src", "main", "resources", "META-INF", "resources");
        Path imageFile = themeResources.resolve(icon.getUrl());

        assertTrue(Files.isRegularFile(imageFile), () -> "Missing image for " + icon + " at " + imageFile);
    }

}
