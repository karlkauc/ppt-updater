package com.pptupdater.core.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Beschreibung einer Präsentation, eine JSON-Datei pro Präsentation.
 *
 * @param name       Anzeigename
 * @param template   Pfad zur Vorlage, relativ zur Konfigurationsdatei oder absolut
 * @param output     Muster für die Ausgabedatei, z. B. {@code MonthlyReport_{asOfDate}.pptx}
 * @param parameters Laufparameter in definierter Reihenfolge
 * @param bindings   Shape-Bindings
 * @param series     optionaler Serienlauf (F20), sonst {@code null}
 * @param locale     Sprache und Land für Zahlen- und Datumsformate als Sprachkennung, z. B. {@code de-AT}
 *                   oder {@code en-GB}; Standard {@code de-DE}
 * @param checks     Prüfregeln, die vor den Bindings laufen
 * @param append     Folien aus anderen Dateien, die am Ende angehängt werden
 * @param properties Dokumenteigenschaften der Ausgabe (Titel, Autor, benutzerdefinierte Eigenschaften)
 * @param markFinal  {@code true}: Ausgabe als abgeschlossen kennzeichnen (PowerPoint öffnet sie schreibgeschützt)
 * @param protection Kennwortschutz der Ausgabe
 * @param colors     eigene CI-Farben der Präsentation; ergänzen bzw. übersteuern die zentrale {@code colors.json}
 * @param defaults   Vorschlagswerte der Laufparameter (Name → Wert wie auf der Kommandozeile, auch relativ wie
 *                   {@code endOfMonth(-1)}); gelten, wenn beim Lauf kein Wert angegeben ist
 */
public record PresentationConfig(
        String name,
        String template,
        String output,
        Map<String, ParameterType> parameters,
        List<BindingConfig> bindings,
        SeriesConfig series,
        String locale,
        List<CheckConfig> checks,
        List<AppendConfig> append,
        DocumentProperties properties,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT)
        boolean markFinal,
        ProtectionConfig protection,
        ColorConfig colors,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY)
        Map<String, String> defaults) {

    /** Ohne Vorschlagswerte. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series, String locale,
                              List<CheckConfig> checks, List<AppendConfig> append, DocumentProperties properties,
                              boolean markFinal, ProtectionConfig protection, ColorConfig colors) {
        this(name, template, output, parameters, bindings, series, locale, checks, append, properties, markFinal,
                protection, colors, null);
    }

    /** Ohne Dokumenteigenschaften und Schutz. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series, String locale,
                              List<CheckConfig> checks, List<AppendConfig> append) {
        this(name, template, output, parameters, bindings, series, locale, checks, append, null, false, null, null);
    }

    /** Ohne eigene Farben. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series, String locale,
                              List<CheckConfig> checks, List<AppendConfig> append, DocumentProperties properties,
                              boolean markFinal, ProtectionConfig protection) {
        this(name, template, output, parameters, bindings, series, locale, checks, append, properties, markFinal,
                protection, null);
    }

    /** Wirksame Farben: zentrale {@code colors.json}, ergänzt bzw. übersteuert durch die der Präsentation. */
    public ColorConfig effectiveColors(DataSourcesConfig dataSources) {
        return dataSources.colors().merge(colors);
    }

    /** Kopie mit anderem Kennwortschutz (z. B. {@code --password-env}); übrige Angaben bleiben. */
    public PresentationConfig withProtection(ProtectionConfig newProtection) {
        return new PresentationConfig(name, template, output, parameters, bindings, series, locale, checks, append,
                properties, markFinal, newProtection, colors, defaults);
    }

    /** Kopie mit anderen Prüfregeln und Anhängen; übrige Angaben bleiben. */
    public PresentationConfig withChecksAndAppend(List<CheckConfig> newChecks, List<AppendConfig> newAppend) {
        return new PresentationConfig(name, template, output, parameters, bindings, series, locale, newChecks,
                newAppend, properties, markFinal, protection, colors, defaults);
    }

    /** Ohne angehängte Folien. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series, String locale,
                              List<CheckConfig> checks) {
        this(name, template, output, parameters, bindings, series, locale, checks, null);
    }

    /** Ohne Prüfregeln. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series, String locale) {
        this(name, template, output, parameters, bindings, series, locale, null);
    }

    /** Mit deutschem Format. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series) {
        this(name, template, output, parameters, bindings, series, null);
    }

    /** Ohne Serienlauf. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings) {
        this(name, template, output, parameters, bindings, null);
    }

    /** Kopie mit anderem Serienlauf; übrige Angaben bleiben. */
    public PresentationConfig withSeries(SeriesConfig newSeries) {
        return new PresentationConfig(name, template, output, parameters, bindings, newSeries, locale, checks, append,
                properties, markFinal, protection, colors, defaults);
    }

    /** Kopie mit anderen Bindings; übrige Angaben bleiben. */
    public PresentationConfig withBindings(List<BindingConfig> newBindings) {
        return new PresentationConfig(name, template, output, parameters, newBindings, series, locale, checks, append,
                properties, markFinal, protection, colors, defaults);
    }

    /** Format der Vorlage nach ihrer Endung; PowerPoint, wenn die Endung keinem Format gehört. */
    public com.pptupdater.core.document.DocumentFormat format() {
        return com.pptupdater.core.document.DocumentFormat.of(template)
                .orElse(com.pptupdater.core.document.DocumentFormat.PPTX);
    }

    /** Ländereinstellung für Formate; ohne Angabe Deutsch (Deutschland). */
    public java.util.Locale effectiveLocale() {
        return locale == null || locale.isBlank() ? java.util.Locale.GERMANY
                : java.util.Locale.forLanguageTag(locale.strip());
    }

    public PresentationConfig {
        // Reihenfolge der Parameter bleibt erhalten (wichtig für Oberfläche und Dateinamen)
        parameters = parameters == null
                ? Map.of()
                : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(parameters));
        bindings = bindings == null ? List.of() : List.copyOf(bindings);
        checks = checks == null ? List.of() : List.copyOf(checks);
        append = append == null ? List.of() : List.copyOf(append);
        defaults = defaults == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(defaults));
    }
}
