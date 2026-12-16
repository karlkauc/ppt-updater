package com.pptupdater.core.run;

import java.util.List;

/**
 * Result of a check.
 *
 * @param name       name of the check
 * @param status     OK (passed), warning (findings, not blocking) or error (blocking or query
 *                   failed)
 * @param blocking   whether findings prevent the run
 * @param source     data source
 * @param query      executed query
 * @param rows       number of findings (result rows), if the query ran
 * @param durationMs duration
 * @param messages   findings or error message
 * @param libraryQuery library query ({@code library:id}) if the query came from the library
 * @param querySha256  checksum of the SQL text of the library query
 */
public record CheckResult(
        String name,
        BindingStatus status,
        boolean blocking,
        String source,
        String query,
        Integer rows,
        long durationMs,
        List<String> messages,
        String libraryQuery,
        String querySha256) {

    /** Without a library query. */
    public CheckResult(String name, BindingStatus status, boolean blocking, String source, String query, Integer rows,
                       long durationMs, List<String> messages) {
        this(name, status, blocking, source, query, rows, durationMs, messages, null, null);
    }

    /** Copy with details of the library query. */
    public CheckResult withLibrary(String ref, String sha256) {
        return new CheckResult(name, status, blocking, source, query, rows, durationMs, messages, ref, sha256);
    }

    public CheckResult {
        messages = messages == null ? List.of() : List.copyOf(messages);
    }
}
