package com.pptupdater.core.run;

import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.LoadedPresentation;
import java.nio.file.Path;
import java.util.Map;

/**
 * Request for a run.
 *
 * @param presentation loaded presentation configuration
 * @param dataSources  central data sources
 * @param parameters   parameter values as entered (e.g. {@code asOfDate=31.10.2026}); missing or empty
 *                     values are completed with the default values of the presentation ({@code defaults})
 * @param outputDir    target folder; {@code null} = folder of the configuration
 * @param preview      {@code true}: preview in the user interface – the output is not encrypted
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
