package com.pptupdater.core.run;

import static com.pptupdater.core.i18n.I18n.tr;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Protokoll eines Laufs: Parameter, Vorlage (mit Prüfsumme), Ausgabe und Ergebnis je Binding.
 *
 * @param presentation   Name der Präsentation
 * @param configFile     Pfad der Präsentationskonfiguration
 * @param template       Pfad der Vorlage
 * @param templateSha256 Prüfsumme der Vorlage; belegt, welche Vorlage verwendet wurde
 * @param output         Pfad der erzeugten Präsentation
 * @param parameters     Laufparameter wie verwendet
 * @param startedAt      Startzeitpunkt
 * @param durationMs     Gesamtdauer
 * @param status         schlechtester Status aller Bindings
 * @param bindings       Ergebnis je Binding in Konfigurationsreihenfolge
 * @param appVersion     Version der App
 * @param user           Benutzer, der den Lauf gestartet hat (unter Windows mit Domäne); {@code null} = unbekannt
 * @param host           Rechner, auf dem der Lauf lief; {@code null} = unbekannt
 * @param checks         Ergebnis je Prüfregel
 * @param formatVersion  Formatversion des Protokolls; ältere Protokolle ohne Feld gelten als Version 1
 */
@JsonPropertyOrder({"formatVersion"})
public record RunReport(
        String presentation,
        String configFile,
        String template,
        String templateSha256,
        String output,
        Map<String, String> parameters,
        Instant startedAt,
        long durationMs,
        BindingStatus status,
        List<BindingResult> bindings,
        String appVersion,
        String user,
        String host,
        List<CheckResult> checks,
        int formatVersion) {

    /** Aktuelle Formatversion des Protokolls. */
    public static final int FORMAT_VERSION = 1;

    /** Ohne Prüfregeln. */
    public RunReport(String presentation, String configFile, String template, String templateSha256, String output,
                     Map<String, String> parameters, Instant startedAt, long durationMs, BindingStatus status,
                     List<BindingResult> bindings, String appVersion) {
        this(presentation, configFile, template, templateSha256, output, parameters, startedAt, durationMs, status,
                bindings, appVersion, null, null, null);
    }

    /** Ohne Angaben zu Benutzer und Rechner. */
    public RunReport(String presentation, String configFile, String template, String templateSha256, String output,
                     Map<String, String> parameters, Instant startedAt, long durationMs, BindingStatus status,
                     List<BindingResult> bindings, String appVersion, List<CheckResult> checks) {
        this(presentation, configFile, template, templateSha256, output, parameters, startedAt, durationMs, status,
                bindings, appVersion, null, null, checks, FORMAT_VERSION);
    }

    /** Mit aktueller Formatversion. */
    public RunReport(String presentation, String configFile, String template, String templateSha256, String output,
                     Map<String, String> parameters, Instant startedAt, long durationMs, BindingStatus status,
                     List<BindingResult> bindings, String appVersion, String user, String host,
                     List<CheckResult> checks) {
        this(presentation, configFile, template, templateSha256, output, parameters, startedAt, durationMs, status,
                bindings, appVersion, user, host, checks, FORMAT_VERSION);
    }

    /** Benutzer und Rechner lesbar, z. B. {@code MUSTER\mmuster @ PC-4711}; leer, wenn unbekannt. */
    @JsonIgnore
    public String startedBy() {
        return RunEnvironment.describe(user, host);
    }

    public RunReport {
        formatVersion = formatVersion < 1 ? 1 : formatVersion;
        checks = checks == null ? List.of() : List.copyOf(checks);
        // Reihenfolge wie übergeben (Definition in der Konfiguration), damit Protokolle reproduzierbar sind
        parameters = java.util.Collections.unmodifiableMap(parameters == null ? new java.util.LinkedHashMap<>()
                : new java.util.LinkedHashMap<>(parameters));
        bindings = bindings == null ? List.of() : List.copyOf(bindings);
    }

    public long count(BindingStatus s) {
        return bindings.stream().filter(b -> b.status() == s).count();
    }

    /** Lesbare Zusammenfassung, z. B. für die Kommandozeile. */
    public String toText() {
        StringBuilder sb = new StringBuilder();
        sb.append(presentation).append(" – ").append(status.label()).append('\n');
        sb.append(tr("Ausgabe:   ")).append(output).append('\n');
        sb.append(tr("Vorlage:   ")).append(template).append('\n');
        sb.append(tr("Parameter: ")).append(new java.util.TreeMap<>(parameters)).append('\n');
        if (!startedBy().isEmpty()) {
            sb.append(tr("Gestartet: ")).append(startedBy()).append('\n');
        }
        sb.append(tr("Bindings:  %d OK, %d Warnung, %d Fehler, %d übersprungen (%d ms)%n",
                count(BindingStatus.OK), count(BindingStatus.WARNING), count(BindingStatus.ERROR),
                count(BindingStatus.SKIPPED), durationMs));
        boolean excel = template != null && com.pptupdater.core.document.DocumentFormat.of(template)
                .orElse(null) == com.pptupdater.core.document.DocumentFormat.XLSX;
        for (BindingResult b : bindings) {
            String where = b.slides().stream().map(String::valueOf)
                    .collect(java.util.stream.Collectors.joining(", "));
            sb.append(String.format("  %-15s %-24s %s%n", "[" + b.status().label() + "]", b.shape(),
                    b.slides().isEmpty() ? "" : excel ? tr("Blatt %s", where) : tr("Folie %s", where)));
            for (String m : b.messages()) {
                sb.append("                  - ").append(m).append('\n');
            }
        }
        if (!checks.isEmpty()) {
            sb.append(tr("Prüfungen:")).append('\n');
            for (CheckResult k : checks) {
                sb.append(String.format("  %-15s %s%n", "[" + k.status().label() + "]", k.name()));
                for (String m : k.messages()) {
                    sb.append("                  - ").append(m).append('\n');
                }
            }
        }
        return sb.toString();
    }
}
