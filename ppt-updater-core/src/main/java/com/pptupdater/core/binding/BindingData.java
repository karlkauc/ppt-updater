package com.pptupdater.core.binding;

import com.pptupdater.core.config.ColorConfig;
import com.pptupdater.core.data.QueryResult;
import java.util.Map;
import java.util.Optional;

/**
 * Data for a binding.
 *
 * @param parameters run parameters (e.g. asOfDate as LocalDate)
 * @param result     query result; {@code null} if the binding has no query
 * @param baseDir    folder of the configuration, for relative file paths (images); may be {@code null}
 * @param colors     CI colors from {@code colors.json} (empty if none are defined)
 */
public record BindingData(Map<String, Object> parameters, QueryResult result, java.nio.file.Path baseDir,
                          ColorConfig colors) {

    public BindingData {
        parameters = Map.copyOf(parameters);
        colors = colors == null ? ColorConfig.EMPTY : colors;
    }

    public BindingData(Map<String, Object> parameters, QueryResult result, java.nio.file.Path baseDir) {
        this(parameters, result, baseDir, ColorConfig.EMPTY);
    }

    public BindingData(Map<String, Object> parameters, QueryResult result) {
        this(parameters, result, null);
    }

    public Optional<QueryResult> optionalResult() {
        return Optional.ofNullable(result);
    }
}
