package com.pptupdater.core.config;

/**
 * A table column from {@code columns}: {@code "column"} or with format
 * {@code "column:#,##0.0 %"} (same syntax as for placeholders).
 *
 * @param column column name in the query result
 * @param format optional format, otherwise {@code null}
 */
public record ColumnSpec(String column, String format) {

    public static ColumnSpec parse(String spec) {
        int colon = spec.indexOf(':');
        if (colon < 0) {
            return new ColumnSpec(spec.strip(), null);
        }
        String format = spec.substring(colon + 1);
        return new ColumnSpec(spec.substring(0, colon).strip(), format.isBlank() ? null : format);
    }
}
