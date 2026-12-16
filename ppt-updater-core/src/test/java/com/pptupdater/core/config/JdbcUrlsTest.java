package com.pptupdater.core.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JdbcUrlsTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:postgresql://db:5432/fonds?ssl=true",
            "jdbc:oracle:thin:@//db:1521/FONDS",
            "jdbc:h2:mem:test;DB_CLOSE_DELAY=-1",
            "jdbc:h2:mem:demo;INIT=RUNSCRIPT FROM 'examples/beispiel-datenbank.sql'",
            "jdbc:h2:mem:demo;INIT=RUNSCRIPT FROM 'C:\\Programme\\PPT Updater\\demo.sql'"})
    void acceptsUsualUrls(String url) {
        assertThat(JdbcUrls.check(url)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:postgresql://db/fonds?user=a&password=geheim",
            "jdbc:sqlserver://db;databaseName=x;Password=geheim",
            "jdbc:mysql://db/x?pwd=geheim",
            "jdbc:oracle:thin:leser/geheim@//db:1521/FONDS"})
    void rejectsPasswordsInUrl(String url) {
        assertThat(JdbcUrls.check(url)).contains(JdbcUrls.passwordInUrl());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:h2:mem:x;INIT=CREATE ALIAS EXEC AS 'void e(String c) {}'",
            "jdbc:h2:mem:x;INIT=RUNSCRIPT FROM 'http://example.org/boese.sql'",
            "jdbc:h2:mem:x;INIT=RUNSCRIPT FROM 'classpath:boese.sql'",
            "jdbc:h2:mem:x;INIT=RUNSCRIPT FROM 'a.sql'\\;CREATE ALIAS X AS 'void x() {}'"})
    void rejectsDangerousH2Init(String url) {
        assertThat(JdbcUrls.check(url)).contains(JdbcUrls.h2InitNotAllowed());
    }

    @Test
    void masksPasswordsInMessages() {
        assertThat(JdbcUrls.maskPasswords("Fehler bei jdbc:x://db?user=a&password=geheim&ssl=1"))
                .isEqualTo("Fehler bei jdbc:x://db?user=a&password=***&ssl=1");
        assertThat(JdbcUrls.maskPasswords("ohne Passwort")).isEqualTo("ohne Passwort");
    }

    @Test
    void resolvesRelativeH2PathsAgainstConfigurationFolder() {
        java.nio.file.Path base = java.nio.file.Path.of("/daten/arbeitsverzeichnis");
        String abs = base.toAbsolutePath().normalize().toString().replace('\\', '/');
        assertThat(JdbcUrls.resolveRelativeH2("jdbc:h2:file:./datenbank/fonds;ACCESS_MODE_DATA=r", base))
                .isEqualTo("jdbc:h2:file:" + abs + "/datenbank/fonds;ACCESS_MODE_DATA=r");
        assertThat(JdbcUrls.resolveRelativeH2("jdbc:h2:../gemeinsam/markt", base))
                .isEqualTo("jdbc:h2:" + base.toAbsolutePath().normalize().getParent().toString().replace('\\', '/')
                        + "/gemeinsam/markt");
        assertThat(JdbcUrls.resolveRelativeH2("jdbc:h2:mem:demo;INIT=RUNSCRIPT FROM './daten.sql'", base))
                .isEqualTo("jdbc:h2:mem:demo;INIT=RUNSCRIPT FROM '" + abs + "/daten.sql'");
        // unverändert: absolute Pfade, Pfade ohne ./ (relativ zum Arbeitsordner wie bisher), andere Datenbanken
        for (String same : java.util.List.of("jdbc:h2:file:C:/Daten/fonds", "jdbc:h2:mem:x",
                "jdbc:h2:mem:x;INIT=RUNSCRIPT FROM 'examples/beispiel-datenbank.sql'",
                "jdbc:postgresql://host/db?currentSchema=./x")) {
            assertThat(JdbcUrls.resolveRelativeH2(same, base)).isEqualTo(same);
        }
        assertThat(JdbcUrls.resolveRelativeH2("jdbc:h2:file:./x", null)).isEqualTo("jdbc:h2:file:./x");
    }
}
