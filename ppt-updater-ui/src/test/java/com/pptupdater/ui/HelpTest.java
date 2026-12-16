package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
        // jpackage (Linux): <app>/bin/<Starter>, contents under <app>/lib/docs
        Path app = dir.resolve("PPT Updater");
        Path docs = Files.createDirectories(app.resolve("lib/docs"));
        pages(docs);
        System.setProperty("jpackage.app-path", app.resolve("bin/PPT Updater").toString());

        assertThat(Help.documentation()).isPresent().get().satisfies(p -> assertThat(p.getParent().getParent()).isEqualTo(docs));
    }

    @Test
    void findsDocumentationNextToWindowsExecutable() throws Exception {
        Path app = dir.resolve("PPT Updater");
        Path docs = Files.createDirectories(app.resolve("docs"));
        pages(docs);
        System.setProperty("jpackage.app-path", app.resolve("PPT Updater.exe").toString());

        assertThat(Help.documentation()).isPresent().get().satisfies(p -> assertThat(p.getParent().getParent()).isEqualTo(docs));
    }

    @Test
    void developmentFallbackIsProjectDocs() {
        // tests run in the module folder; docs/ is one level up (tests run in German)
        assertThat(Help.documentation()).isPresent().get()
                .satisfies(p -> assertThat(p.getParent().getFileName()).hasToString("de"));
        assertThat(Help.itDocumentation()).isPresent().get()
                .satisfies(p -> assertThat(p.getFileName()).hasToString("it-handbook.html"));
    }

    /** F1 opens the section of the current page: it must exist in both languages. */
    @Test
    void anchorsOfTheUserInterfacePagesExist() throws Exception {
        Path docs = Help.candidates().stream().filter(d -> Files.isDirectory(d.resolve("en"))).findFirst()
                .orElseThrow();
        for (String lang : List.of("en", "de")) {
            Path page = docs.resolve(lang).resolve("user-interface.html");
            String html = Files.readString(page);
            for (MainView.Page p : MainView.Page.values()) {
                assertThat(html).as("%s: %s", page, p).contains("id=\"" + Help.anchor(p, page) + "\"");
            }
        }
    }

    private static void pages(Path docs) throws Exception {
        for (String lang : List.of("en", "de")) {
            Path dir = Files.createDirectories(docs.resolve(lang));
            for (String page : List.of("index.html", "it-handbook.html", "user-interface.html")) {
                Files.writeString(dir.resolve(page), lang);
            }
        }
    }
}
