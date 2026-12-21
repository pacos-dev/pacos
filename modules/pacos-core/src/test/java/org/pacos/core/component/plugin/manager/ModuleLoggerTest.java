package org.pacos.core.component.plugin.manager;

import ch.qos.logback.classic.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.config.property.PropertyName;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Shares JVM-wide system properties or other global test resources; keep isolated during parallel runs.")
class ModuleLoggerTest {

    private ModuleLogger moduleLogger;
    private Path logFilePath;

    @TempDir
    private Path rootDir;


    @BeforeEach
    void setUp() {
        System.setProperty(PropertyName.WORKING_DIR.getPropertyName(), rootDir.toString());
        String pluginName = "testPlugin";
        moduleLogger = new ModuleLogger(pluginName);
        logFilePath = rootDir.resolve(Path.of("module", pluginName, "log"));
        logFilePath.toFile().mkdirs();
        logFilePath = logFilePath.resolve("plugin_initialization.log");
    }

    @AfterEach
    void tearDown() {
        moduleLogger.stopLogger();
        try {
            Files.deleteIfExists(logFilePath);
        } catch (IOException e) {
            // Ignore
        }
    }

    @Test
    void whenModuleLoggerInitializedThenLogFileCreated() {
        assertTrue(Files.exists(logFilePath));
    }

    @Test
    void whenLogMessageThenFileContainsLog() throws IOException {
        Logger logger = moduleLogger.getLogger();
        logger.info("Test log entry");

        String logContent = Files.readString(logFilePath);
        assertTrue(logContent.contains("Test log entry"));
    }

    @Test
    void whenStopLoggerThenNoMoreLogging() throws IOException {
        moduleLogger.stopLogger();
        Logger logger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        logger.info("Should not be logged");

        String logContent = Files.readString(logFilePath);
        assertFalse(logContent.contains("Should not be logged"));
    }

    @Test
    void whenConcurrentPluginInitializesThenKeepLogsSeparate() throws Exception {
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            executor.submit(() -> {
                ModuleLogger other = new ModuleLogger("otherPlugin");
                try {
                    other.getLogger().error("other plugin failure");
                } finally {
                    other.stopLogger();
                }
            }).get();
        }
        moduleLogger.getLogger().error("own plugin failure");
        String own = Files.readString(logFilePath);
        String other = Files.readString(rootDir.resolve("module/otherPlugin/log/plugin_initialization.log"));
        assertTrue(own.contains("own plugin failure"));
        assertFalse(own.contains("other plugin failure"));
        assertTrue(other.contains("other plugin failure"));
        assertFalse(other.contains("own plugin failure"));
    }

    @Test
    void whenLogBelowInfoThenNotCaptured() throws IOException {
        Logger logger = moduleLogger.getLogger();
        logger.debug("Debug message");
        logger.trace("Trace message");

        String logContent = Files.readString(logFilePath);
        assertFalse(logContent.contains("Debug message"));
        assertFalse(logContent.contains("Trace message"));
    }

    @Test
    void whenLogAtInfoOrAboveThenCaptured() throws IOException {
        Logger logger = moduleLogger.getLogger();
        logger.info("Info message");
        logger.warn("Warning message");
        logger.error("Error message");

        String logContent = Files.readString(logFilePath);
        assertTrue(logContent.contains("Info message"));
        assertTrue(logContent.contains("Warning message"));
        assertTrue(logContent.contains("Error message"));
    }
}
