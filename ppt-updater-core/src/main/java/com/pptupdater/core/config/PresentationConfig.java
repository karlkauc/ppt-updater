package com.pptupdater.core.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Description of a presentation, one JSON file per presentation.
 *
 * @param name       display name
 * @param template   path to the template, relative to the configuration file or absolute
 * @param output     pattern for the output file, e.g. {@code MonthlyReport_{asOfDate}.pptx}
 * @param parameters run parameters in a defined order
 * @param bindings   shape bindings
 * @param series     optional series run (F20), otherwise {@code null}
 * @param locale     language and country for number and date formats as a language tag, e.g. {@code de-AT}
 *                   or {@code en-GB}; default {@code de-DE}
 * @param checks     check rules that run before the bindings
 * @param append     slides from other files that are appended at the end
 * @param properties document properties of the output (title, author, custom properties)
 * @param markFinal  {@code true}: mark the output as final (PowerPoint opens it read-only)
 * @param protection password protection of the output
 * @param colors     own corporate colors of the presentation; add to or override the central {@code colors.json}
 * @param defaults   default values of the run parameters (name → value as on the command line, also relative such as
 *                   {@code endOfMonth(-1)}); apply when no value is given for the run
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

    /** Without default values. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series, String locale,
                              List<CheckConfig> checks, List<AppendConfig> append, DocumentProperties properties,
                              boolean markFinal, ProtectionConfig protection, ColorConfig colors) {
        this(name, template, output, parameters, bindings, series, locale, checks, append, properties, markFinal,
                protection, colors, null);
    }

    /** Without document properties and protection. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series, String locale,
                              List<CheckConfig> checks, List<AppendConfig> append) {
        this(name, template, output, parameters, bindings, series, locale, checks, append, null, false, null, null);
    }

    /** Without own colors. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series, String locale,
                              List<CheckConfig> checks, List<AppendConfig> append, DocumentProperties properties,
                              boolean markFinal, ProtectionConfig protection) {
        this(name, template, output, parameters, bindings, series, locale, checks, append, properties, markFinal,
                protection, null);
    }

    /** Effective colors: the central {@code colors.json}, supplemented or overridden by those of the presentation. */
    public ColorConfig effectiveColors(DataSourcesConfig dataSources) {
        return dataSources.colors().merge(colors);
    }

    /** Copy with another password protection (e.g. {@code --password-env}); everything else stays. */
    public PresentationConfig withProtection(ProtectionConfig newProtection) {
        return new PresentationConfig(name, template, output, parameters, bindings, series, locale, checks, append,
                properties, markFinal, newProtection, colors, defaults);
    }

    /** Copy with other check rules and appendices; everything else stays. */
    public PresentationConfig withChecksAndAppend(List<CheckConfig> newChecks, List<AppendConfig> newAppend) {
        return new PresentationConfig(name, template, output, parameters, bindings, series, locale, newChecks,
                newAppend, properties, markFinal, protection, colors, defaults);
    }

    /** Without appended slides. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series, String locale,
                              List<CheckConfig> checks) {
        this(name, template, output, parameters, bindings, series, locale, checks, null);
    }

    /** Without check rules. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series, String locale) {
        this(name, template, output, parameters, bindings, series, locale, null);
    }

    /** With German format. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings, SeriesConfig series) {
        this(name, template, output, parameters, bindings, series, null);
    }

    /** Without series run. */
    public PresentationConfig(String name, String template, String output, Map<String, ParameterType> parameters,
                              List<BindingConfig> bindings) {
        this(name, template, output, parameters, bindings, null);
    }

    /** Copy with another series run; everything else stays. */
    public PresentationConfig withSeries(SeriesConfig newSeries) {
        return new PresentationConfig(name, template, output, parameters, bindings, newSeries, locale, checks, append,
                properties, markFinal, protection, colors, defaults);
    }

    /** Copy with other bindings; everything else stays. */
    public PresentationConfig withBindings(List<BindingConfig> newBindings) {
        return new PresentationConfig(name, template, output, parameters, newBindings, series, locale, checks, append,
                properties, markFinal, protection, colors, defaults);
    }

    /** Format of the template by its extension; PowerPoint if the extension belongs to no format. */
    public com.pptupdater.core.document.DocumentFormat format() {
        return com.pptupdater.core.document.DocumentFormat.of(template)
                .orElse(com.pptupdater.core.document.DocumentFormat.PPTX);
    }

    /** Locale for formats; German (Germany) if not given. */
    public java.util.Locale effectiveLocale() {
        return locale == null || locale.isBlank() ? java.util.Locale.GERMANY
                : java.util.Locale.forLanguageTag(locale.strip());
    }

    public PresentationConfig {
        // the order of the parameters is kept (important for the user interface and file names)
        parameters = parameters == null
                ? Map.of()
                : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(parameters));
        bindings = bindings == null ? List.of() : List.copyOf(bindings);
        checks = checks == null ? List.of() : List.copyOf(checks);
        append = append == null ? List.of() : List.copyOf(append);
        defaults = defaults == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(defaults));
    }
}
