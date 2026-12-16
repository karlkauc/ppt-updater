package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Kind of a data source. All kinds are queried with SQL: sources without a database of their own are loaded into
 * an in-memory H2 database for this.
 */
public enum SourceType {

    /** Relational database via JDBC (default if {@code type} is missing). */
    @JsonProperty("jdbc")
    JDBC,

    /** Excel workbook ({@code file}): one table per sheet and per Excel table. */
    @JsonProperty("excel")
    EXCEL,

    /** CSV file ({@code file}): one table. */
    @JsonProperty("csv")
    CSV,

    /** HTTP interface with JSON responses ({@code rest}): one table per endpoint. */
    @JsonProperty("rest")
    REST,

    /** Fixed values directly in the configuration ({@code tables}). */
    @JsonProperty("inline")
    INLINE;

    /** Label for users in the chosen language. */
    public String label() {
        return switch (this) {
            case JDBC -> tr("Datenbank (JDBC)");
            case EXCEL -> tr("Excel-Datei");
            case CSV -> tr("CSV-Datei");
            case REST -> tr("REST-Schnittstelle");
            case INLINE -> tr("Feste Werte");
        };
    }

    /** {@code null} counts as {@link #JDBC}. */
    public static SourceType orDefault(SourceType type) {
        return type == null ? JDBC : type;
    }
}
