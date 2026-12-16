package com.pptupdater.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Ausgaben müssen auf jedem System gleich normalisiert werden, sonst ist die Doku dort „veraltet“. */
class NormalizeTest {

    private static final List<String> WORK = List.of("C:\\Users\\RUNNER~1\\AppData\\Local\\Temp\\ppt-updater-docs1",
            "C:\\Users\\runneradmin\\AppData\\Local\\Temp\\ppt-updater-docs1");
    private static final String EXAMPLES = "D:\\a\\PPTUpdater\\PPTUpdater\\examples";

    private static String normalize(String text) {
        return DocsGenerator.normalize(text, WORK, EXAMPLES, "\\");
    }

    @Test
    void windowsPathsInTextOutput() {
        assertThat(normalize("Ausgabe:   C:\\Users\\RUNNER~1\\AppData\\Local\\Temp\\ppt-updater-docs1\\Monat.pptx\r\n"
                + "Konfiguration gültig: C:\\Users\\runneradmin\\AppData\\Local\\Temp\\ppt-updater-docs1\\m.json\r\n"))
                .isEqualTo("Ausgabe:   Monat.pptx\nKonfiguration gültig: m.json");
    }

    @Test
    void windowsPathsInJsonOutput() {
        assertThat(normalize("\"output\" : \"C:\\\\Users\\\\RUNNER~1\\\\AppData\\\\Local\\\\Temp\\\\ppt-updater-docs1"
                + "\\\\Monat.pptx\",\n\"template\" : \"D:\\\\a\\\\PPTUpdater\\\\PPTUpdater\\\\examples\\\\T.pptx\""))
                .isEqualTo("\"output\" : \"Monat.pptx\",\n\"template\" : \"examples/T.pptx\"");
    }

    @Test
    void unixPathsAreUnchangedBehaviour() {
        assertThat(DocsGenerator.normalize("Ausgabe: /tmp/w/x.pptx (123 ms)", List.of("/tmp/w"), "/r/examples", "/"))
                .isEqualTo("Ausgabe: x.pptx (850 ms)");
    }
}
