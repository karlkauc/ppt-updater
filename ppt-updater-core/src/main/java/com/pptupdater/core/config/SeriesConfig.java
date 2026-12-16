package com.pptupdater.core.config;

import java.util.List;

/**
 * Series run (F20): creates one presentation from a template per value of a run parameter,
 * e.g. one deck per fund.
 *
 * @param parameter run parameter that is iterated (must occur in the output pattern)
 * @param values    fixed list of values; alternative to {@code source}/{@code query}
 * @param source    data source for the values query
 * @param query     query whose first column returns the values, e.g. {@code SELECT fund_id FROM fund}
 * @param queryFile instead of {@code query}: file with the query, relative to the configuration
 * @param libraryQuery instead of {@code query}/{@code queryFile}: query from the query library
 * @param arguments    with {@code libraryQuery} only: mapping of the parameters (as for bindings)
 */
public record SeriesConfig(String parameter, List<String> values, String source, String query, String queryFile,
                           String libraryQuery, java.util.Map<String, String> arguments) {

    public SeriesConfig {
        values = values == null ? List.of() : List.copyOf(values);
        arguments = arguments == null ? java.util.Map.of()
                : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(arguments));
    }

    /** Series without query library. */
    public SeriesConfig(String parameter, List<String> values, String source, String query, String queryFile) {
        this(parameter, values, source, query, queryFile, null, null);
    }

    /** Series without query file. */
    public SeriesConfig(String parameter, List<String> values, String source, String query) {
        this(parameter, values, source, query, null);
    }

    /** Values come from a query (inline or from a file). */
    public boolean hasQuery() {
        return query != null && !query.isBlank() || hasQueryFile() || hasLibraryQuery();
    }

    public boolean hasLibraryQuery() {
        return libraryQuery != null && !libraryQuery.isBlank();
    }

    /** Expressed as a binding, so that the query is resolved as for bindings. */
    public BindingConfig asBinding() {
        return new BindingConfig("series", BindingType.TEXT, source, query, null, null, null, false, null, queryFile)
                .withQuery(query, queryFile, libraryQuery, arguments);
    }

    public boolean hasQueryFile() {
        return queryFile != null && !queryFile.isBlank();
    }

    /** The same series with another data source. */
    public SeriesConfig withSource(String newSource) {
        return new SeriesConfig(parameter, values, newSource, query, queryFile, libraryQuery, arguments);
    }
}
