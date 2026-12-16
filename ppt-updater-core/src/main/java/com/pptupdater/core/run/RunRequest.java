package com.pptupdater.core.run;

import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.LoadedPresentation;
import java.nio.file.Path;
import java.util.Map;

/**
 * Auftrag für einen Lauf.
 *
 * @param presentation geladene Präsentationskonfiguration
 * @param dataSources  zentrale Datenquellen
 * @param parameters   Parameterwerte wie eingegeben (z. B. {@code asOfDate=31.10.2026}); fehlende oder leere
 *                     Werte werden durch die Vorschlagswerte der Präsentation ({@code defaults}) ergänzt
 * @param outputDir    Zielverzeichnis; {@code null} = Verzeichnis der Konfiguration
 * @param preview      {@code true}: Vorschau in der Oberfläche – die Ausgabe wird nicht verschlüsselt
 */
public record RunRequest(LoadedPresentation presentation, DataSourcesConfig dataSources,
                         Map<String, String> parameters, Path outputDir, boolean preview) {

    public RunRequest {
        var merged = new java.util.LinkedHashMap<String, String>();
        if (presentation != null) {
            presentation.config().defaults().forEach((name, value) -> {
                if (value != null && !value.isBlank()) {
                    merged.put(name, value);
                }
            });
        }
        parameters.forEach((name, value) -> {
            if (value != null && !value.isBlank()) {
                merged.put(name, value);
            }
        });
        parameters = Map.copyOf(merged);
    }

    public RunRequest(LoadedPresentation presentation, DataSourcesConfig dataSources,
                      Map<String, String> parameters, Path outputDir) {
        this(presentation, dataSources, parameters, outputDir, false);
    }
}
