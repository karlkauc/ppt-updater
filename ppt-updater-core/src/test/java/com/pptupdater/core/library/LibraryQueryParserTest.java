package com.pptupdater.core.library;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ParameterType;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class LibraryQueryParserTest {

    static final String KURSE = """
            -- @title.de   Tägliche Kurse eines Fonds
            -- @title.en   Daily prices of a fund
            -- @desc.de    NAV je Handelstag bis zum Stichtag,
            --             aufsteigend sortiert.
            -- @desc.en    NAV per trading day, ascending.
            -- @source     fondsdaten
            -- @tags       wertentwicklung, kurse
            -- @param  fonds     string             ISIN des Fonds | ISIN of the fund
            -- @param  bis       date = monatsende(-1)  Letzter Tag | Last day
            -- @param  name      string = "A B"
            -- @column nav_date  date   Kursdatum | Price date
            -- @column nav       number NAV

            -- normaler Kommentar
            SELECT nav_date, nav FROM fund_performance
             WHERE fund_id = :fonds AND nav_date <= :bis AND :name IS NOT NULL
            """;

    @Test
    void readsHeaderAndSql() throws Exception {
        LibraryQuery q = LibraryQueryParser.parse("firma", "wertentwicklung/kurse", Path.of("kurse.sql"), KURSE);
        assertThat(q.ref()).isEqualTo("firma:wertentwicklung/kurse");
        assertThat(q.title()).isEqualTo(new LocalizedText("Tägliche Kurse eines Fonds", "Daily prices of a fund"));
        assertThat(q.description().de()).isEqualTo("NAV je Handelstag bis zum Stichtag, aufsteigend sortiert.");
        assertThat(q.source()).isEqualTo("fondsdaten");
        assertThat(q.tags()).containsExactly("wertentwicklung", "kurse");
        assertThat(q.parameters()).containsExactly(
                new LibraryParameter("fonds", ParameterType.STRING, null,
                        new LocalizedText("ISIN des Fonds", "ISIN of the fund")),
                new LibraryParameter("bis", ParameterType.DATE, "monatsende(-1)",
                        new LocalizedText("Letzter Tag", "Last day")),
                new LibraryParameter("name", ParameterType.STRING, "A B", LocalizedText.EMPTY));
        assertThat(q.columns()).extracting(LibraryColumn::name).containsExactly("nav_date", "nav");
        assertThat(q.sql()).startsWith("-- normaler Kommentar\nSELECT nav_date").endsWith(":name IS NOT NULL");
    }

    @Test
    void formatRoundTrips() throws Exception {
        LibraryQuery q = LibraryQueryParser.parse("firma", "kurse", Path.of("kurse.sql"), KURSE);
        String text = LibraryQueryParser.format(q);
        LibraryQuery again = LibraryQueryParser.parse("firma", "kurse", Path.of("kurse.sql"), text);
        assertThat(again).isEqualTo(q);
        assertThat(LibraryQueryParser.format(again)).isEqualTo(text);
        assertThat(text).contains("-- @param  bis       date = monatsende(-1)  Letzter Tag | Last day");
    }

    @Test
    void longDescriptionsAreWrapped() throws Exception {
        String longText = "Wort ".repeat(60).strip();
        LibraryQuery q = new LibraryQuery("b", "x", Path.of("x.sql"), new LocalizedText("T", "T"),
                new LocalizedText(longText, "en"), null, null, null, null, "SELECT 1");
        String text = LibraryQueryParser.format(q);
        assertThat(text.lines()).allMatch(l -> l.length() <= 110);
        assertThat(LibraryQueryParser.parse("b", "x", Path.of("x.sql"), text).description().de()).isEqualTo(longText);
    }

    @Test
    void reportsAllProblemsWithLineNumbers() {
        String text = """
                -- @title.de Nur deutsch
                -- @param a datum
                -- @param b number = abc
                -- @foo bar
                SELECT :c FROM t WHERE x = :b
                """;
        assertThatThrownBy(() -> LibraryQueryParser.parse("b", "x", Path.of("x.sql"), text))
                .isInstanceOf(ConfigException.class)
                .satisfies(e -> assertThat(((ConfigException) e).problems()).containsExactly(
                        "Zeile 2: unbekannter Typ 'datum'; erlaubt: date, string, number",
                        "Zeile 3: Standardwert von 'b': " + problem(() -> ParameterType.NUMBER.parse("abc")),
                        "Zeile 4: unbekannter Schlüssel '@foo'; erlaubt: @title.de, @title.en, @desc.de, @desc.en,"
                                + " @source, @tags, @param, @column",
                        "'@title.en' fehlt (Titel auf Englisch)",
                        "Die Abfrage verwendet :c, aber es gibt kein '@param c'"));
    }

    @Test
    void rejectsWritingSqlAndUnusedParameters() {
        String text = """
                -- @title.de A
                -- @title.en A
                -- @param x string
                DELETE FROM t
                """;
        assertThatThrownBy(() -> LibraryQueryParser.parse("b", "x", Path.of("x.sql"), text))
                .satisfies(e -> assertThat(((ConfigException) e).problems())
                        .contains("'@param x' wird in der Abfrage nicht verwendet")
                        .hasSize(2));
    }

    @Test
    void warnsAboutMissingTranslations() throws Exception {
        LibraryQuery q = LibraryQueryParser.parse("b", "x", Path.of("x.sql"), """
                -- @title.de A
                -- @title.en A
                -- @desc.de Nur deutsch
                -- @param x string nur deutsch
                SELECT :x
                """);
        assertThat(LibraryQueryParser.warnings(q)).containsExactly(
                "Beschreibung nur in einer Sprache ('@desc.de', '@desc.en')",
                "Parameter 'x': Beschreibung fehlt auf Deutsch oder Englisch");
    }

    private static String problem(Runnable r) {
        try {
            r.run();
            return "";
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }
}
