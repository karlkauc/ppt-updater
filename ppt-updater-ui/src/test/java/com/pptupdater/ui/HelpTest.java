package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HelpTest {

    @TempDir
    Path dir;

    @AfterEach
    void clear() {
        System.clearProperty("jpackage.app-path");
    }

    @Test
    void findsDocumentationInPackagedLinuxLayout() throws Exception {
        // jpackage (Linux): <app>/bin/<Starter>, Inhalte unter <app>/lib/docs
        Path app = dir.resolve("PPT Updater");
        Path docs = Files.createDirectories(app.resolve("lib/docs"));
        Files.writeString(docs.resolve("de.html"), "de");
        Files.writeString(docs.resolve("en.html"), "en");
        System.setProperty("jpackage.app-path", app.resolve("bin/PPT Updater").toString());

        assertThat(Help.documentation()).isPresent().get().satisfies(p -> assertThat(p.getParent()).isEqualTo(docs));
    }

    @Test
    void findsDocumentationNextToWindowsExecutable() throws Exception {
        Path app = dir.resolve("PPT Updater");
        Path docs = Files.createDirectories(app.resolve("docs"));
        Files.writeString(docs.resolve("de.html"), "de");
        Files.writeString(docs.resolve("en.html"), "en");
        System.setProperty("jpackage.app-path", app.resolve("PPT Updater.exe").toString());

        assertThat(Help.documentation()).isPresent().get().satisfies(p -> assertThat(p.getParent()).isEqualTo(docs));
    }

    @Test
    void developmentFallbackIsProjectDocs() {
        // Tests laufen im Modulordner; docs/ liegt eine Ebene höher
        assertThat(Help.documentation()).isPresent();
        assertThat(Help.itDocumentation()).isPresent().get()
                .satisfies(p -> assertThat(p.getFileName()).hasToString("it-de.html"));
    }
}
