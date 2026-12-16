package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Verknüpft ein benanntes Shape der Vorlage mit einer Abfrage.
 *
 * @param shape      Name des Shapes im Auswahlbereich von PowerPoint
 * @param type       text, table oder chart
 * @param source     ID der Datenquelle; bei reinen Parameter-Texten leer
 * @param query      SQL-Abfrage mit Parametern als {@code :name}
 * @param mapping    nur für Charts: Kategorie- und Reihenspalten
 * @param columns    nur für Tabellen: Spalten in Reihenfolge, optional mit Format ({@code "nav:#,##0.0"});
 *                   leer = alle Spalten des Ergebnisses
 * @param headerRows nur für Tabellen: Anzahl der Kopfzeilen der Vorlage, die erhalten bleiben (Standard 1)
 * @param manual     manuell gepflegt: das Shape wird nie überschrieben
 * @param rules      nur für Tabellen: bedingte Formatierung je Zelle, z. B. {@code "value_month < 0: color=C00000"}
 *                   (siehe {@link StyleRule})
 * @param queryFile  statt {@code query}: Datei mit der Abfrage, relativ zur Konfiguration (z. B. {@code sql/kpi.sql})
 * @param seriesColors   nur für Charts: Farbe je Reihenname (Farbname aus {@code farben.json} oder RRGGBB); ergänzt
 *                       und übersteuert {@code series} aus {@code farben.json}
 * @param categoryColors nur für Charts: Farbe je Kategorie (Datenpunkte bei Charts mit einer Reihe)
 * @param mode           nur für Folien: {@code remove} (Standard), {@code hide}, {@code repeat} oder {@code move}
 * @param target         nur für Texte: {@code shape} (Standard) oder {@code notes} (Sprechernotizen der Folie)
 * @param rows           nur für Texte: {@code first} (Standard) oder {@code paragraphs} (Absatz je Zeile)
 * @param links          nur für Texte: Platzhalter → Spalte mit der Link-Adresse
 * @param link           nur für Formen: Spalte mit der Adresse für einen Klick auf die Form
 * @param size           nur für Formen: Breite oder Höhe nach einem Wert
 * @param altText        Alternativtext (Barrierefreiheit) mit Platzhaltern, für alle Shapes des Bindings
 * @param dynamicColumns nur für Tabellen: Spalten nach dem Ergebnis ergänzen bzw. entfernen
 * @param mergeColumns   nur für Tabellen: gleiche Werte untereinander verbinden (Spaltennamen)
 * @param footerRows     nur für Tabellen: letzte Zeilen der Vorlage bleiben als Fußzeilen (z. B. Summe)
 * @param axis           nur für Charts: Skalierung und Format der Werteachse
 * @param dataLabels     nur für Charts: Datenbeschriftungen ({@code value}, {@code percent}, {@code category},
 *                       {@code none}); leer = wie in der Vorlage
 * @param numberFormat   nur für Charts: Zahlenformat der Werte im Excel-Format, z. B. {@code 0.0 %}
 * @param rowsPerSlide   nur für Tabellen: höchstens so viele Zeilen je Folie; weitere Zeilen kommen auf Kopien der
 *                       Folie direkt dahinter (Folgefolien, Platzhalter {@code {seite}} und {@code {seiten}})
 * @param libraryQuery   statt {@code query}/{@code queryFile}: Abfrage aus der Abfrage-Bibliothek, z. B.
 *                       {@code wertentwicklung/fonds-kurse} oder {@code firma:wertentwicklung/fonds-kurse}
 * @param arguments      nur mit {@code libraryQuery}: Parameter der Bibliotheks-Abfrage → {@code ":parameter"} der
 *                       Präsentation oder fester Wert; ohne Eintrag gilt der gleichnamige Parameter
 */
public record BindingConfig(
        String shape,
        BindingType type,
        String source,
        String query,
        ChartMapping mapping,
        List<String> columns,
        Integer headerRows,
        @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean manual,
        List<String> rules,
        String queryFile,
        java.util.Map<String, String> seriesColors,
        java.util.Map<String, String> categoryColors,
        SlideMode mode,
        TextTarget target,
        TextRows rows,
        java.util.Map<String, String> links,
        String link,
        SizeConfig size,
        String altText,
        @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean dynamicColumns,
        List<String> mergeColumns,
        Integer footerRows,
        AxisConfig axis,
        DataLabels dataLabels,
        String numberFormat,
        Integer rowsPerSlide,
        String libraryQuery,
        java.util.Map<String, String> arguments) {

    public BindingConfig {
        arguments = arguments == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(arguments));
        columns = columns == null ? List.of() : List.copyOf(columns);
        rules = rules == null ? List.of() : List.copyOf(rules);
        seriesColors = seriesColors == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(seriesColors));
        categoryColors = categoryColors == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(categoryColors));
        links = links == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(links));
        mergeColumns = mergeColumns == null ? List.of() : List.copyOf(mergeColumns);
    }

    /** Ohne Abfrage-Bibliothek. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile, java.util.Map<String, String> seriesColors,
                         java.util.Map<String, String> categoryColors, SlideMode mode, TextTarget target,
                         TextRows rows, java.util.Map<String, String> links, String link, SizeConfig size,
                         String altText, boolean dynamicColumns, List<String> mergeColumns, Integer footerRows,
                         AxisConfig axis, DataLabels dataLabels, String numberFormat, Integer rowsPerSlide) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, seriesColors,
                categoryColors, mode, target, rows, links, link, size, altText, dynamicColumns, mergeColumns,
                footerRows, axis, dataLabels, numberFormat, rowsPerSlide, null, null);
    }

    /** Ohne Folgefolien. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile, java.util.Map<String, String> seriesColors,
                         java.util.Map<String, String> categoryColors, SlideMode mode, TextTarget target,
                         TextRows rows, java.util.Map<String, String> links, String link, SizeConfig size,
                         String altText, boolean dynamicColumns, List<String> mergeColumns, Integer footerRows,
                         AxisConfig axis, DataLabels dataLabels, String numberFormat) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, seriesColors,
                categoryColors, mode, target, rows, links, link, size, altText, dynamicColumns, mergeColumns,
                footerRows, axis, dataLabels, numberFormat, null);
    }

    /** Ohne die Angaben für Text-Zeilen, Links, Formen und erweiterte Tabellen. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile, java.util.Map<String, String> seriesColors,
                         java.util.Map<String, String> categoryColors, SlideMode mode, TextTarget target) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, seriesColors,
                categoryColors, mode, target, null, null, null, null, null, false, null, null, null, null, null);
    }

    /** Ohne Achse, Datenbeschriftungen und Zahlenformat. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile, java.util.Map<String, String> seriesColors,
                         java.util.Map<String, String> categoryColors, SlideMode mode, TextTarget target,
                         TextRows rows, java.util.Map<String, String> links, String link, SizeConfig size,
                         String altText, boolean dynamicColumns, List<String> mergeColumns, Integer footerRows) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, seriesColors,
                categoryColors, mode, target, rows, links, link, size, altText, dynamicColumns, mergeColumns,
                footerRows, null, null, null);
    }

    /** Ohne Farben je Reihe und Kategorie. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, null, null, null,
                null);
    }

    /** Ohne Folienmodus und Textziel. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules,
                         String queryFile, java.util.Map<String, String> seriesColors,
                         java.util.Map<String, String> categoryColors) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile, seriesColors,
                categoryColors, null, null);
    }

    /** Ohne Formatregeln. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, null, null, null, null, null, null);
    }

    /** Ohne Abfrage-Datei. */
    public BindingConfig(String shape, BindingType type, String source, String query, ChartMapping mapping,
                         List<String> columns, Integer headerRows, boolean manual, List<String> rules) {
        this(shape, type, source, query, mapping, columns, headerRows, manual, rules, null, null, null, null, null);
    }

    /** Kopie mit anderer Datenquelle; alle übrigen Angaben bleiben. */
    public BindingConfig withSource(String newSource) {
        return new BindingConfig(shape, type, newSource, query, mapping, columns, headerRows, manual, rules, queryFile,
                seriesColors, categoryColors, mode, target, rows, links, link, size, altText, dynamicColumns,
                mergeColumns, footerRows, axis, dataLabels, numberFormat, rowsPerSlide, libraryQuery, arguments);
    }

    /** Kopie mit anderem Shape-Namen (umbenanntes Shape); alle übrigen Angaben bleiben. */
    public BindingConfig withShape(String newShape) {
        return new BindingConfig(newShape, type, source, query, mapping, columns, headerRows, manual, rules, queryFile,
                seriesColors, categoryColors, mode, target, rows, links, link, size, altText, dynamicColumns,
                mergeColumns, footerRows, axis, dataLabels, numberFormat, rowsPerSlide, libraryQuery, arguments);
    }

    /** Kopie mit anderer Abfrage: genau eine von {@code query}, {@code queryFile}, {@code libraryQuery} ist belegt. */
    public BindingConfig withQuery(String newQuery, String newQueryFile, String newLibraryQuery,
                                   java.util.Map<String, String> newArguments) {
        return new BindingConfig(shape, type, source, newQuery, mapping, columns, headerRows, manual, rules,
                newQueryFile, seriesColors, categoryColors, mode, target, rows, links, link, size, altText,
                dynamicColumns, mergeColumns, footerRows, axis, dataLabels, numberFormat, rowsPerSlide,
                newLibraryQuery, newArguments);
    }

    /** Folienmodus; Standard {@link SlideMode#REMOVE}. */
    public SlideMode effectiveMode() {
        return mode == null ? SlideMode.REMOVE : mode;
    }

    /** Ziel eines Text-Bindings; Standard {@link TextTarget#SHAPE}. */
    public TextTarget effectiveTarget() {
        return target == null ? TextTarget.SHAPE : target;
    }

    /** Zeilen eines Text-Bindings; Standard {@link TextRows#FIRST}. */
    public TextRows effectiveRows() {
        return rows == null ? TextRows.FIRST : rows;
    }

    /** Fußzeilen einer Tabelle; Standard 0. */
    public int effectiveFooterRows() {
        return footerRows == null ? 0 : footerRows;
    }

    /** true, wenn die Abfrage in einer eigenen Datei steht. */
    public boolean hasQueryFile() {
        return queryFile != null && !queryFile.isBlank();
    }

    /** Kopfzeilen der Tabelle; Standard ist 1. */
    public int effectiveHeaderRows() {
        return headerRows == null ? 1 : headerRows;
    }

    /** true, wenn die Abfrage aus der Abfrage-Bibliothek kommt. */
    public boolean hasLibraryQuery() {
        return libraryQuery != null && !libraryQuery.isBlank();
    }

    /** true, wenn das Binding eine Abfrage ausführt. */
    public boolean hasQuery() {
        return query != null && !query.isBlank() || hasQueryFile() || hasLibraryQuery();
    }
}
