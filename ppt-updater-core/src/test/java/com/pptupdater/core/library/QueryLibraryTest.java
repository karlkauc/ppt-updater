package com.pptupdater.core.library;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QueryLibraryTest {

    @TempDir
    Path dir;

    private void write(String file, String title) throws Exception {
        Path path = dir.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, "-- @title.de " + title + "\n-- @title.en " + title + "\nSELECT 1\n");
    }

    private QueryLibrary library() {
        return QueryLibrary.of(new LibrariesConfig(List.of(
                new LibraryConfig("lokal", "lokal", false, null),
                new LibraryConfig("firma", "firma", true, null))), dir);
    }

    @Test
    void findsShortAndQualifiedReferencesInListOrder() throws Exception {
        write("firma/fonds/kurse.sql", "Firma");
        write("lokal/fonds/kurse.sql", "Lokal");
        write("firma/fonds/name.sql", "Name");
        QueryLibrary library = library();

        var shortRef = library.find("fonds/kurse");
        assertThat(shortRef.query().title().de()).isEqualTo("Lokal");
        assertThat(shortRef.shadowed()).extracting(LibraryQuery::ref).containsExactly("firma:fonds/kurse");
        assertThat(library.find("firma:fonds/kurse").query().title().de()).isEqualTo("Firma");
        assertThat(library.find("fonds/name").query().ref()).isEqualTo("firma:fonds/name");
        assertThat(library.all()).extracting(LibraryQuery::ref)
                .containsExactly("lokal:fonds/kurse", "firma:fonds/kurse", "firma:fonds/name");
        assertThat(library.library("firma").orElseThrow().readOnly()).isTrue();
    }

    @Test
    void reportsMissingAndBrokenQueries() throws Exception {
        write("firma/ok.sql", "OK");
        Files.writeString(dir.resolve("firma/kaputt.sql"), "SELECT 1");
        QueryLibrary library = library();

        assertThat(library.find("nichtda").problems())
                .containsExactly("Abfrage 'nichtda' nicht in der Bibliothek gefunden");
        assertThat(library.find("x:ok").problems())
                .containsExactly("Bibliothek 'x' ist nicht definiert; vorhanden: [lokal, firma]");
        assertThat(library.find("../geheim").found()).isFalse();
        assertThat(library.find("kaputt").problems()).first().asString()
                .startsWith("Bibliotheks-Abfrage 'kaputt': '@title.de' fehlt");
        assertThat(library.all()).extracting(LibraryQuery::id).containsExactly("ok");
        assertThat(library.problems()).anyMatch(p -> p.startsWith("Bibliothek 'lokal': Ordner nicht gefunden"))
                .anyMatch(p -> p.startsWith("firma:kaputt: '@title.de' fehlt"));
    }

    @Test
    void defaultLibraryMayBeMissing() {
        QueryLibrary library = QueryLibrary.of(LibrariesConfig.DEFAULT, dir);
        assertThat(library.problems()).isEmpty();
        assertThat(library.all()).isEmpty();
    }

    @Test
    void expandsEnvironmentVariables() {
        Map<String, String> env = Map.of("USERPROFILE", "C:\\Users\\k", "HOME", "/home/k");
        assertThat(QueryLibrary.expand("%USERPROFILE%\\bib", env)).isEqualTo("C:\\Users\\k\\bib");
        assertThat(QueryLibrary.expand("${HOME}/bib/%UNBEKANNT%", env)).isEqualTo("/home/k/bib/%UNBEKANNT%");
    }

    @Test
    void invalidConfigIsReported() {
        var config = new LibrariesConfig(List.of(new LibraryConfig("a", "x", false, null),
                new LibraryConfig("a", null, false, null), new LibraryConfig("1x", "y", false, null)));
        assertThat(config.problems()).containsExactly(
                "Bibliothek 'a' ist doppelt definiert",
                "Bibliothek a: 'path' fehlt",
                "Bibliothek 1x: 'id' fehlt oder ist ungültig (Buchstaben, Ziffern, - und _)");
    }
}
