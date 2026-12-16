package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Art einer Datenquelle. Alle Arten werden mit SQL abgefragt: Quellen ohne eigene Datenbank werden dazu in eine
 * H2-Datenbank im Speicher geladen.
 */
public enum SourceType {

    /** Relationale Datenbank über JDBC (Standard, wenn {@code type} fehlt). */
    @JsonProperty("jdbc")
    JDBC,

    /** Excel-Arbeitsmappe ({@code file}): je Blatt und je Excel-Tabelle eine Tabelle. */
    @JsonProperty("excel")
    EXCEL,

    /** CSV-Datei ({@code file}): eine Tabelle. */
    @JsonProperty("csv")
    CSV,

    /** HTTP-Schnittstelle mit JSON-Antworten ({@code rest}): je Endpunkt eine Tabelle. */
    @JsonProperty("rest")
    REST,

    /** Feste Werte direkt in der Konfiguration ({@code tables}). */
    @JsonProperty("inline")
    INLINE;

    /** Bezeichnung für Anwender in der gewählten Sprache. */
    public String label() {
        return switch (this) {
            case JDBC -> tr("Datenbank (JDBC)");
            case EXCEL -> tr("Excel-Datei");
            case CSV -> tr("CSV-Datei");
            case REST -> tr("REST-Schnittstelle");
            case INLINE -> tr("Feste Werte");
        };
    }

    /** {@code null} gilt als {@link #JDBC}. */
    public static SourceType orDefault(SourceType type) {
        return type == null ? JDBC : type;
    }
}
