package dev.hoyin1600p.vhaccelerator.logging;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.xml.XmlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AsyncLogWrapperTest {
    @TempDir Path tempDir;

    @BeforeEach
    @AfterEach
    void reset() {
        System.clearProperty(AsyncLogWrapper.OPT_IN_PROPERTY);
        AsyncLogWrapper.flushNow();
    }

    @Test
    void isOffByDefault() {
        assertFalse(AsyncLogWrapper.enabled());
        assertFalse(AsyncLogWrapper.install());
    }

    @Test
    void flushNowIsSafeWhenNothingIsInstalled() {
        assertDoesNotThrow(() -> {
            AsyncLogWrapper.flushNow();
            AsyncLogWrapper.flushNow();
        });
    }

    @Test
    void wrapsFileAppenderAndFlushNowRestoresIt() throws IOException {
        Path log = tempDir.resolve("async.log");
        String xml = """
                <Configuration>
                  <Appenders>
                    <File name="File" fileName="%s"><PatternLayout pattern="%%msg%%n"/></File>
                  </Appenders>
                  <Loggers>
                    <Root level="all"><AppenderRef ref="File" level="info"/></Root>
                  </Loggers>
                </Configuration>
                """.formatted(log.toString().replace("&", "&amp;"));
        LoggerContext context = new LoggerContext("vha-async-log-test");
        try {
            context.start(new XmlConfiguration(context,
                    new ConfigurationSource(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)))));
            Configuration configuration = context.getConfiguration();
            LoggerConfig root = configuration.getRootLogger();

            assertEquals(1, AsyncLogWrapper.install(configuration));
            assertTrue(root.getAppenders().containsKey(AsyncLogWrapper.ASYNC_PREFIX + "File"));
            assertFalse(root.getAppenders().containsKey("File"));
            context.getLogger("sample").debug("below-ref-level");
            context.getLogger("sample").info("queued-line");

            AsyncLogWrapper.flushNow();
            assertTrue(root.getAppenders().containsKey("File"));
            assertFalse(root.getAppenders().containsKey(AsyncLogWrapper.ASYNC_PREFIX + "File"));
            context.getLogger("sample").info("line-after-flush");

            String written = Files.readString(log);
            assertTrue(written.contains("queued-line"));
            assertTrue(written.contains("line-after-flush"));
            assertFalse(written.contains("below-ref-level"));
        } finally {
            AsyncLogWrapper.flushNow();
            context.stop();
        }
    }
}
