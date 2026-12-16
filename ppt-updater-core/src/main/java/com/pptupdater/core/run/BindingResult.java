package com.pptupdater.core.run;

import com.pptupdater.core.config.BindingType;
import java.util.List;

/**
 * Report entry of a binding. Source and query trace every figure in the result
 * back to its origin.
 *
 * @param shape      name of the shape
 * @param type       binding type
 * @param status     result
 * @param slides     slides on which the shape appears
 * @param source     data source, if any
 * @param query      executed query, if any
 * @param rows       number of rows returned, if a query ran
 * @param durationMs duration of the binding including the query
 * @param messages   hints, warnings or error message
 * @param origins    origin of every inserted value (text bindings)
 * @param dataSha256 checksum of the query result; documents which data state was used
 * @param libraryQuery library query ({@code library:id}) if the query came from the library
 * @param querySha256  checksum of the SQL text of the library query; documents which version ran
 */
public record BindingResult(
        String shape,
        BindingType type,
        BindingStatus status,
        List<Integer> slides,
        String source,
        String query,
        Integer rows,
        long durationMs,
        List<String> messages,
        List<ValueOrigin> origins,
        String dataSha256,
        String libraryQuery,
        String querySha256) {

    /** Without a library query. */
    public BindingResult(String shape, BindingType type, BindingStatus status, List<Integer> slides, String source,
                         String query, Integer rows, long durationMs, List<String> messages, List<ValueOrigin> origins,
                         String dataSha256) {
        this(shape, type, status, slides, source, query, rows, durationMs, messages, origins, dataSha256, null, null);
    }

    /** Ohne Herkunftsangaben. */
    public BindingResult(String shape, BindingType type, BindingStatus status, List<Integer> slides, String source,
                         String query, Integer rows, long durationMs, List<String> messages) {
        this(shape, type, status, slides, source, query, rows, durationMs, messages, null, null);
    }

    /** Copy with details of the library query. */
    public BindingResult withLibrary(String ref, String sha256) {
        return new BindingResult(shape, type, status, slides, source, query, rows, durationMs, messages, origins,
                dataSha256, ref, sha256);
    }

    public BindingResult {
        origins = origins == null ? List.of() : List.copyOf(origins);
        // empty lists are left out of the saved JSON
        slides = slides == null ? List.of() : List.copyOf(slides);
        messages = messages == null ? List.of() : List.copyOf(messages);
    }
}
