package com.pptupdater.core.config;

import java.util.List;

/** Konfiguration ist nicht lesbar oder ungültig. Enthält alle gefundenen Probleme. */
public class ConfigException extends Exception {

    private static final long serialVersionUID = 1L;

    private final String source;
    private final List<String> problems;

    public ConfigException(String source, List<String> problems) {
        super(source + ": " + String.join("; ", problems));
        this.source = source;
        this.problems = List.copyOf(problems);
    }

    public ConfigException(String source, String problem, Throwable cause) {
        super(source + ": " + problem, cause);
        this.source = source;
        this.problems = List.of(problem);
    }

    /** Betroffene Datei. */
    public String source() {
        return source;
    }

    public List<String> problems() {
        return problems;
    }
}
