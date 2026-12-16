package com.pptupdater.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.i18n.I18n;
import java.io.PrintWriter;
import java.io.StringWriter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Englische Hilfe und Meldungen mit {@code --lang en}; ohne Angabe bleibt alles deutsch. */
class LanguageTest {

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    @AfterEach
    void reset() {
        I18n.force(I18n.Language.GERMAN);
    }

    private int execute(String... args) {
        return Main.commandLine(new PrintWriter(out, true), new PrintWriter(err, true)).execute(args);
    }

    @Test
    void helpInEnglish() {
        int exit = execute("--lang", "en", "run", "--help");

        assertThat(exit).isEqualTo(ExitCodes.OK);
        assertThat(out.toString())
                .contains("Creates an updated presentation and a run report.")
                .contains("<file>")
                .contains("Example:")
                .doesNotContain("Präsentation")
                .doesNotContain("<datei>");
    }

    @Test
    void exitCodesInEnglish() {
        execute("--lang", "en", "--help");

        assertThat(out.toString()).contains("Exit codes:").contains("Output created, with warnings")
                .doesNotContain("Exit-Codes").doesNotContain("Präsentation");
    }

    @Test
    void messagesInEnglish() {
        int exit = execute("--lang", "en", "run", "-c", "gibt-es-nicht.json");

        assertThat(exit).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).startsWith("Invalid configuration (");
    }

    @Test
    void germanWithoutLanguageOption() {
        execute("--help");

        assertThat(out.toString()).contains("Aktualisiert PowerPoint-Präsentationen").contains("Exit-Codes:");
    }

    /** Das JAR der Kommandozeile enthält die Übersetzungen der Oberfläche nicht: Hilfetexte müssen hier stehen. */
    @Test
    void everyHelpTextHasATranslationWithoutTheUserInterface() {
        assertThat(HelpTranslation.texts()).allSatisfy(t -> assertThat(I18n.table()).containsKey(t));
    }
}
