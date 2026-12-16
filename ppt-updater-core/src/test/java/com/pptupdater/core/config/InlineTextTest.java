package com.pptupdater.core.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class InlineTextTest {

    @Test
    void parsesTablesAndValues() {
        InlineText.Parsed p = InlineText.parse(String.join("\n", "[ziele]", "fonds;ziel;aktiv", "A;5,0;true",
                "\"007\";4.25;", "", "[texte]", "text", "\"a;b \"\"c\"\"\""));
        assertThat(p.problems()).isEmpty();
        assertThat(p.tables()).containsOnlyKeys("ziele", "texte");
        InlineTable ziele = p.tables().get("ziele");
        assertThat(ziele.columns()).containsExactly("fonds", "ziel", "aktiv");
        assertThat(ziele.rows().get(0)).containsExactly("A", new BigDecimal("5.0"), true);
        assertThat(ziele.rows().get(1)).containsExactly("007", new BigDecimal("4.25"), null);
        assertThat(p.tables().get("texte").rows()).containsExactly(List.of("a;b \"c\""));
    }

    @Test
    void reportsProblemsButKeepsReadableParts() {
        InlineText.Parsed p = InlineText.parse("a;b\n[t]\nx;y\n1\n[t]\n[]\n[leer]");
        assertThat(p.problems()).containsExactly(
                "Zeile 1: zuerst einen Tabellennamen in eckigen Klammern angeben, z. B. [ziele]",
                "Zeile 4: 1 Werte, erwartet 2",
                "Tabelle 't': Zeile mit den Spaltennamen fehlt",
                "Tabelle 't' ist doppelt vorhanden",
                "Zeile 6: Tabellenname fehlt",
                "Tabelle 'leer': Zeile mit den Spaltennamen fehlt");
        assertThat(p.tables()).containsKeys("t", "leer");
    }

    @Test
    void formatRoundTrips() {
        Map<String, InlineTable> tables = new LinkedHashMap<>();
        tables.put("ziele", new InlineTable(List.of("fonds", "ziel"), List.of(
                List.of("A", 5), Arrays.asList("12", 4.25), Arrays.asList("x;y", null), List.of(" a", true))));
        String text = InlineText.format(tables, true);
        assertThat(text).isEqualTo("""
                [ziele]
                fonds;ziel
                A;5
                "12";4,25
                "x;y";
                " a";true
                """);
        InlineText.Parsed back = InlineText.parse(text);
        assertThat(back.problems()).isEmpty();
        assertThat(back.tables().get("ziele").rows().get(1)).containsExactly("12", new BigDecimal("4.25"));
        assertThat(InlineText.format(back.tables(), false)).contains("\"12\";4.25");
    }
}
