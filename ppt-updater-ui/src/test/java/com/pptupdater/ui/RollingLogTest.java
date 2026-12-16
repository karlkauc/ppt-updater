package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RollingLogTest {

    @TempDir
    Path dir;

    @Test
    void appendsAcrossStartsAndRollsWhileRunning() throws Exception {
        Path file = dir.resolve("logs/app.log");
        try (var log = new RollingLog(file, 100)) {
            log.write("erste Sitzung\n".getBytes(StandardCharsets.UTF_8));
            log.flush();
        }
        try (var log = new RollingLog(file, 100)) {
            log.write("zweite Sitzung\n".getBytes(StandardCharsets.UTF_8));
            log.flush();
            assertThat(Files.readString(file)).isEqualTo("erste Sitzung\nzweite Sitzung\n");

            log.write("x".repeat(120).getBytes(StandardCharsets.UTF_8));
            log.flush();
            log.write("nach dem Wechsel\n".getBytes(StandardCharsets.UTF_8));
            log.flush();
        }
        assertThat(Files.readString(dir.resolve("logs/app.log.1"))).startsWith("erste Sitzung").endsWith("xxx");
        assertThat(Files.readString(file)).isEqualTo("nach dem Wechsel\n");
    }
}
