package com.pptupdater.core.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Table with fixed values of a data source of type {@code inline}.
 *
 * @param columns column names
 * @param rows    rows with one value per column each: number, text, {@code true}/{@code false} or {@code null};
 *                texts in the format {@code YYYY-MM-DD} become dates if the whole column looks like that
 */
public record InlineTable(List<String> columns, List<List<Object>> rows) {

    public InlineTable {
        columns = columns == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(columns));
        List<List<Object>> copy = new ArrayList<>();
        if (rows != null) {
            for (List<Object> row : rows) {
                // null values are allowed, hence no List.copyOf
                copy.add(row == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(row)));
            }
        }
        rows = Collections.unmodifiableList(copy);
    }
}
