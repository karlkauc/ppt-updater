package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SystemFileOpenerTest {

    @TempDir
    Path dir;

    @Test
    void opensFoldersInExplorerAndFilesWithTheirProgramOnWindows() throws Exception {
        Path file = Files.createFile(dir.resolve("Bericht mit Leerzeichen & Co.pptx"));
        assertThat(SystemFileOpener.command("Windows 11", dir))
                .containsExactly("explorer.exe", dir.toAbsolutePath().toString());
        assertThat(SystemFileOpener.command("Windows 11", file))
                .containsExactly("rundll32.exe", "url.dll,FileProtocolHandler", file.toAbsolutePath().toString());
    }

    @Test
    void usesOpenOnMacAndXdgOpenOnLinux() {
        assertThat(SystemFileOpener.command("Mac OS X", dir)).first().isEqualTo("open");
        assertThat(SystemFileOpener.command("Linux", dir)).first().isEqualTo("xdg-open");
    }
}
