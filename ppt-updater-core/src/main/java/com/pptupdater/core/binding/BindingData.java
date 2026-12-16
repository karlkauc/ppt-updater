package com.pptupdater.core.binding;

import com.pptupdater.core.config.ColorConfig;
import com.pptupdater.core.data.QueryResult;
import java.util.Map;
import java.util.Optional;

/**
 * Daten für ein Binding.
 *
 * @param parameters Laufparameter (z. B. asOfDate als LocalDate)
 * @param result     Abfrageergebnis; {@code null}, wenn das Binding keine Abfrage hat
 * @param baseDir    Verzeichnis der Konfiguration, für relative Dateipfade (Bilder); kann {@code null} sein
 * @param colors     CI-Farben aus {@code colors.json} (leer, wenn keine definiert sind)
 */
public record BindingData(Map<String, Object> parameters, QueryResult result, java.nio.file.Path baseDir,
                          ColorConfig colors) {

    public BindingData {
        parameters = Map.copyOf(parameters);
        colors = colors == null ? ColorConfig.EMPTY : colors;
    }

    public BindingData(Map<String, Object> parameters, QueryResult result, java.nio.file.Path baseDir) {
        this(parameters, result, baseDir, ColorConfig.EMPTY);
    }

    public BindingData(Map<String, Object> parameters, QueryResult result) {
        this(parameters, result, null);
    }

    public Optional<QueryResult> optionalResult() {
        return Optional.ofNullable(result);
    }
}
