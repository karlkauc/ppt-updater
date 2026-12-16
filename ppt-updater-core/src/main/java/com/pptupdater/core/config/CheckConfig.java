package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Check rule of a presentation: a query that returns anomalies. Every result row is
 * a finding; without rows the check has passed.
 *
 * <p>Example "risk allocation adds up to 100 %": {@code SELECT SUM(share) AS total FROM risk_allocation
 * WHERE … HAVING ABS(SUM(share) - 1) > 0.0001}.
 *
 * @param name      label for report and messages
 * @param source    ID of the data source
 * @param query     query with parameters as {@code :name}
 * @param queryFile instead of {@code query}: file with the query, relative to the configuration
 * @param blocking  {@code true}: findings prevent the run (nothing is written);
 *                  {@code false} (default): findings are warnings in the report
 * @param libraryQuery instead of {@code query}/{@code queryFile}: query from the query library
 * @param arguments    with {@code libraryQuery} only: mapping of the parameters (as for bindings)
 */
public record CheckConfig(
        String name,
        String source,
        String query,
        String queryFile,
        @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean blocking,
        String libraryQuery,
        java.util.Map<String, String> arguments) {

    public CheckConfig {
        arguments = arguments == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(arguments));
    }

    /** Without query library. */
    public CheckConfig(String name, String source, String query, String queryFile, boolean blocking) {
        this(name, source, query, queryFile, blocking, null, null);
    }

    /** Expressed as a binding, so that query files and the checks of bindings are reused. */
    public BindingConfig asBinding() {
        return new BindingConfig(name, BindingType.TEXT, source, query, null, null, null, false, null, queryFile)
                .withQuery(query, queryFile, libraryQuery, arguments);
    }

    /** The same check with another data source. */
    public CheckConfig withSource(String newSource) {
        return new CheckConfig(name, newSource, query, queryFile, blocking, libraryQuery, arguments);
    }
}
