package com.pptupdater.core.config;

import java.util.List;

/**
 * Mapping of result columns to a chart.
 *
 * <p>Two forms:
 * <ul>
 *   <li><strong>Wide:</strong> {@code series} names one column per series. If the chart has fewer series,
 *       series are added and named after the column.</li>
 *   <li><strong>Long:</strong> {@code seriesColumn} returns the name of the series, {@code valueColumn} the value
 *       (one row per category and series). The series result from the data, in the order of their
 *       first appearance; their names come from the data.</li>
 * </ul>
 *
 * @param category     column that returns the categories (X axis, pie slices)
 * @param series       wide form: columns that return one data series each, in the order of the chart
 * @param seriesColumn long form: column with the name of the series
 * @param valueColumn  long form: column with the value
 * @param size         bubble charts only: column with the bubble size (for all series)
 * @param categoryGroup outer category level (e.g. year above months); the template needs multi-level
 *                     categories
 */
public record ChartMapping(String category, List<String> series, String seriesColumn, String valueColumn,
                           String size, String categoryGroup) {

    public ChartMapping {
        series = series == null ? List.of() : List.copyOf(series);
    }

    /** Without bubble size and category group. */
    public ChartMapping(String category, List<String> series, String seriesColumn, String valueColumn) {
        this(category, series, seriesColumn, valueColumn, null, null);
    }

    /** Wide form. */
    public ChartMapping(String category, List<String> series) {
        this(category, series, null, null);
    }

    /** true for the long form ({@code seriesColumn} and {@code valueColumn}). */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isLong() {
        return seriesColumn != null && !seriesColumn.isBlank() || valueColumn != null && !valueColumn.isBlank();
    }
}
