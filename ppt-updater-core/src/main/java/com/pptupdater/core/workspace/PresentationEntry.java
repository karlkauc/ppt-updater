package com.pptupdater.core.workspace;

import com.pptupdater.core.config.LoadedPresentation;
import java.nio.file.Path;

/**
 * Eine Präsentation im Arbeitsverzeichnis. Ist die Datei fehlerhaft, ist {@code presentation}
 * {@code null} und {@code error} beschreibt das Problem; die Liste zeigt sie trotzdem an.
 *
 * @param id           Dateiname ohne {@code .json}
 * @param file         Konfigurationsdatei
 * @param presentation geladene Konfiguration oder {@code null}
 * @param error        Fehlermeldung oder {@code null}
 */
public record PresentationEntry(String id, Path file, LoadedPresentation presentation, String error) {

    public boolean isValid() {
        return presentation != null;
    }

    /** Anzeigename: Name aus der Konfiguration, sonst die ID. */
    public String displayName() {
        return presentation != null && presentation.config().name() != null
                && !presentation.config().name().isBlank() ? presentation.config().name() : id;
    }
}
