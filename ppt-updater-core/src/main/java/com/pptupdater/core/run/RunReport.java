package com.pptupdater.core.run;

import static com.pptupdater.core.i18n.I18n.tr;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Report of a run: parameters, template (with checksum), output and result per binding.
 *
 * @param presentation   name of the presentation
 * @param configFile     path of the presentation configuration
 * @param template       path of the template
 * @param templateSha256 checksum of the template; documents which template was used
 * @param output         path of the generated presentation
 * @param parameters     run parameters as used
 * @param startedAt      start time
 * @param durationMs     total duration
 * @param status         worst status of all bindings
 * @param bindings       result per binding in configuration order
 * @param appVersion     version of the app
 * @param user           user who started the run (on Windows with domain); {@code null} = unknown
 * @param host           computer the run ran on; {@code null} = unknown
 * @param checks         result per check
 * @param formatVersion  format version of the report; older reports without the field count as version 1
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

    /** Current format version of the report. */
    public static final int FORMAT_VERSION = 1;

    /** Without checks. */
    public RunReport(String presentation, String configFile, String template, String templateSha256, String output,
                     Map<String, String> parameters, Instant startedAt, long durationMs, BindingStatus status,
                     List<BindingResult> bindings, String appVersion) {
        this(presentation, configFile, template, templateSha256, output, parameters, startedAt, durationMs, status,
                bindings, appVersion, null, null, null);
    }

    /** Without details of user and computer. */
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

    /** User and computer, readable, e.g. {@code MUSTER\mmuster @ PC-4711}; empty if unknown. */
    @JsonIgnore
    public String startedBy() {
        return RunEnvironment.describe(user, host);
    }

    public RunReport {
        formatVersion = formatVersion < 1 ? 1 : formatVersion;
        checks = checks == null ? List.of() : List.copyOf(checks);
        // order as passed in (definition in the configuration), so that reports are reproducible
        parameters = java.util.Collections.unmodifiableMap(parameters == null ? new java.util.LinkedHashMap<>()
                : new java.util.LinkedHashMap<>(parameters));
        bindings = bindings == null ? List.of() : List.copyOf(bindings);
    }

    public long count(BindingStatus s) {
        return bindings.stream().filter(b -> b.status() == s).count();
    }

    /** Readable summary, e.g. for the command line. */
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
