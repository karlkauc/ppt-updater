package com.pptupdater.cli;

import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.LoadedPresentation;
import java.nio.file.Path;
import picocli.CommandLine.Option;

/** Gemeinsame Optionen: Präsentation und Datenquellen. */
final class ConfigOptions {

    @Option(names = {"-c", "--config"}, required = true, paramLabel = "<datei>",
            description = "Präsentationskonfiguration (JSON)")
    Path config;

    @Option(names = {"-d", "--datasources"}, paramLabel = "<datei>",
            description = "Datenquellen (JSON); Standard: datasources.json neben der Konfiguration")
    Path datasources;

    @Option(names = {"-v", "--verbose"}, description = "Ausführliche Log-Ausgabe")
    boolean verbose;

    @Option(names = "--log-file", paramLabel = "<datei>",
            description = "Log in diese Datei schreiben statt auf die Konsole (z. B. für geplante Läufe)")
    Path logFile;

    final ConfigLoader loader = new ConfigLoader();

    LoadedPresentation presentation() throws ConfigException {
        return loader.loadPresentation(config);
    }

    DataSourcesConfig dataSources() throws ConfigException {
        Path file = datasources != null ? datasources
                : config.toAbsolutePath().getParent().resolve("datasources.json");
        return loader.loadDataSources(file);
    }
}
